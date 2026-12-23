#include "spark.h"
#ifdef SX_APP_CACHE
#include "prompt_cache.hpp"
#include "fused_ffn.hpp"
#endif
#include "kernels.hpp"
#include "rms.hpp"
#ifdef SX_HTP_SHADOW
#include "shadow_htp.hpp"
#endif
#include <atomic>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <vector>
#include <cstdio>
#ifdef SX_PROFILE
#include <chrono>
#endif
#ifdef SX_VULKAN
#include "vulkan.hpp"
#endif

namespace sx {
// One producer. A successful CAS reserves a chunk and pins the current job
// until the worker reports it complete. Late workers can skip entire jobs.
class Pool {
    std::vector<std::thread> workers;
    std::mutex lock;
    std::condition_variable cv;
    // Upper bits are a generation. Low 16 bits count unclaimed chunks.
    static constexpr uint64_t stop=~uint64_t(0), mask=65535;
    alignas(128) std::atomic<uint64_t> tickets{0};
    alignas(128) std::atomic<unsigned> left{0};
    alignas(128) void (*fn)(void*,int,int)=nullptr;
    void *ctx=nullptr;
    int count=0,grain=0;
    unsigned chunks=0;
    uint64_t generation=0;
    bool parked=true;
    void consume(uint64_t state) {
        unsigned done=0;
        while(state&mask) {
            if(state==stop) break;
            if(!tickets.compare_exchange_weak(state,state-1,std::memory_order_acquire,std::memory_order_relaxed)) continue;
            int i=int(chunks-(state&mask))*grain;
            fn(ctx,i,std::min(count,i+grain));
            ++done;
            --state;
        }
        // Once this worker owns any chunk, the generation cannot change
        // until this release. No job fields may be accessed afterwards.
        if(done) left.fetch_sub(done,std::memory_order_acq_rel);
    }
    void worker() {
        for(;;) {
            uint64_t state=tickets.load(std::memory_order_acquire);
            if(state==stop) return;
            if(!state) {
                std::unique_lock<std::mutex> g(lock);
                cv.wait(g,[&]{return tickets.load(std::memory_order_acquire)!=0;});
            } else if(state&mask) consume(state);
            else asm volatile("yield");
        }
    }
    void wake(uint64_t state) {
        { std::lock_guard<std::mutex> g(lock); tickets.store(state,std::memory_order_release); }
        cv.notify_all();
    }
    void shutdown() { wake(stop); for(auto &t:workers) t.join(); }
public:
    explicit Pool(int n) {
        try { for(int i=1;i<n;i++) workers.emplace_back([this]{worker();}); }
        catch(...) { shutdown(); throw; }
    }
    ~Pool() { shutdown(); }
    void park() { if(!parked) {tickets.store(0,std::memory_order_release); parked=true;} }
    template<class Job> void run(int n,int chunk,Job job) {
        if(n<=chunk || workers.empty()) { job(0,n); return; }
        chunks=1+(n-1)/chunk;
        if(chunks>=mask) { job(0,n); return; }
        ctx=&job; fn=[](void *p,int i,int end){(*static_cast<Job*>(p))(i,end);};
        count=n; grain=chunk;
        left.store(chunks,std::memory_order_relaxed);
        generation+=mask+1;
        if(!generation) generation=mask+1;
        uint64_t state=generation|chunks;
        if(parked) { wake(state); parked=false; }
        else tickets.store(state,std::memory_order_release);
        consume(state);
        while(left.load(std::memory_order_acquire)) asm volatile("yield");
    }
};
constexpr int Batch=64, Window=512;
struct Phase {
    float c[128],s[128];
    void init(int pos,int width,float base) {
        float t=pos,step=powf(base,-2.f/width);
        for(int i=0;i<width/2;i++,t*=step) { c[i]=cosf(t); s[i]=sinf(t); }
    }
    void apply(float *x,int n) const {
        for(int j=0;j<n/2;j++) {
            float a=x[j],b=x[j+n/2];
            x[j]=fmaf(a,c[j],-b*s[j]); x[j+n/2]=fmaf(a,s[j],b*c[j]);
        }
    }
};
struct KV { Half key[2][D],value[2][D]; };
struct Layer {
    Mat qkv,gate,proj,up,ge,down;
    const float *an,*fn;
    bool local;
    std::unique_ptr<KV[]> cache;
    KV& at(int pos) { return cache[local?pos%(Window+Batch):pos]; }
};
// The reference widens K in groups of 64 before reducing each FP32 dot.
inline float dot_key(const float *q,const Half *k) {
    double sum=0;
    for(int b=0;b<D;b+=64) {
        F part[4]{};
        for(int j=b;j<b+64;j+=16) for(int i=0;i<4;i++) {
            int x=j+4*i;
            part[i]=vfmaq_f32(part[i],vld1q_f32(q+x),vcvt_f32_f16(vld1_f16(k+x)));
        }
        sum+=vaddvq_f32(vaddq_f32(vaddq_f32(part[0],part[2]),vaddq_f32(part[1],part[3])));
    }
    return float(sum)*(1.f/16);
}
// Each group of four query heads shares a KV head. Each lane follows
// one key in dimension order. Share the transpose across the four queries.
inline void key4(float (*scores)[64],int off,const float *q,const Half *a,const Half *b,const Half *c,const Half *d) {
    F sum[4]{};
    for(int j=0;j<D;j+=4) {
        auto ab=vzip_f16(vld1_f16(a+j),vld1_f16(b+j));
        auto cd=vzip_f16(vld1_f16(c+j),vld1_f16(d+j));
        for(int i=0;i<2;i++) {
            auto pair=vzip_s32(vreinterpret_s32_f16(ab.val[i]),vreinterpret_s32_f16(cd.val[i]));
            for(int r=0;r<2;r++) {
                F w=vcvt_f32_f16(vreinterpret_f16_s32(pair.val[r]));
                for(int h=0;h<4;h++) sum[h]=vfmaq_n_f32(sum[h],w,q[h*D+j+2*i+r]);
            }
        }
    }
    for(int h=0;h<4;h++) vst1q_f32(scores[h]+off,vmulq_n_f32(sum[h],1.f/16));
}
// Softmax inputs are nonpositive. Use the same base-2 reduction and
// polynomial coefficients as the b13171 ARM vector exp approximation.
inline F tile_exp(F x) {
    F zero{},one=vdupq_n_f32(1.f);
    auto valid=vcgeq_f32(x,vdupq_n_f32(-104.f));
    x=vbslq_f32(valid,x,zero);
    F shift=vdupq_n_f32(0x1.8p23f);
    F n=vsubq_f32(vfmaq_n_f32(shift,x,0x1.715476p0f),shift);
    F r=vfmsq_n_f32(vfmsq_n_f32(x,n,0x1.62e4p-1f),n,0x1.7f7d1cp-20f);
    F r2=vmulq_f32(r,r);
    F p=vfmaq_n_f32(vdupq_n_f32(0x1.573e2ep-5f),r,0x1.0e4020p-7f);
    F h=vfmaq_n_f32(vdupq_n_f32(0x1.fffdb6p-2f),r,0x1.555e66p-3f);
    F delta=vfmaq_f32(vmulq_n_f32(r,0x1.ffffecp-1f),r2,vfmaq_f32(h,r2,p));
    auto tiny=vcltq_f32(n,vdupq_n_f32(-126.f));
    F exponent=vbslq_f32(tiny,vaddq_f32(n,vdupq_n_f32(126.f)),n);
    I biased=vaddq_s32(vcvtq_s32_f32(exponent),vdupq_n_s32(127));
    F scale=vreinterpretq_f32_s32(vshlq_n_s32(biased,23));
    F result=vmulq_f32(vfmaq_f32(scale,scale,delta),vbslq_f32(tiny,vdupq_n_f32(0x1p-126f),one));
    return vbslq_f32(valid,result,zero);
}
inline void finish_head(float *out,float gate,float den) {
    float mul=1.f/(1.f+expf(-gate)),inv=1.f/den;
    for(int j=0;j<D;j++) out[j]=(out[j]*inv)*mul;
}
inline void attention(Layer& layer,int pos,int head,const float *query,float gate,float *out,bool single) {
    const int kv=head/4,start=layer.local?std::max(0,pos-Window+1):0;
    // b13171 uses a 256-aligned KV extent and eight logical splits for
    // a one-query batch above 256. Keep this independent of worker count.
    const int span=single && pos>=256 ? (pos/256+1)*32 : pos+1;
    float peak=-INFINITY,den=0;
    alignas(64) float tmp[D];
    for(int first=start;first<=pos;) {
        const int end=std::min(pos+1,(first/span+1)*span);
        float *acc=first==start?out:tmp;
        std::fill_n(acc,D,0.f);
        float m=-INFINITY,sum=0;
        for(int i=first;i<end;i++) {
            const auto &entry=layer.at(i);
            float score=dot_key(query,entry.key[kv]);
            float scale=1.f,p=1.f;
            if(score>m) {
                scale=expf(m-score); m=score;
                for(int j=0;j<D;j++) acc[j]*=scale;
            } else p=expf(score-m);
            for(int j=0;j<D;j+=4) vst1q_f32(acc+j,vfmaq_n_f32(vld1q_f32(acc+j),vcvt_f32_f16(vld1_f16(entry.value[kv]+j)),p));
            sum=fmaf(sum,scale,p);
        }
        if(first==start) {peak=m; den=sum;}
        else {
            float top=std::max(peak,m),a=expf(peak-top),b=expf(m-top);
            for(int j=0;j<D;j++) out[j]=fmaf(out[j],a,tmp[j]*b);
            den=fmaf(den,a,sum*b); peak=top;
        }
        first=end;
    }
    finish_head(out,gate,den);
}
inline void attention4(Layer& layer,int pos,int kv,const float *query,const float *gate,float *out) {
    std::fill_n(out,4*D,0.f);
    float peak[4]={-INFINITY,-INFINITY,-INFINITY,-INFINITY},den[4]{};
    const int start=layer.local?std::max(0,pos-Window+1):0;
    for(int first=start/64*64;first<=pos;first+=64) {
        alignas(64) float scores[4][64];
        int n=std::min(64,pos-first+1),lo=std::max(start-first,0);
        auto key=[&](int id){return layer.at(first+std::clamp(id,lo,n-1)).key[kv];};
        for(int i=lo/4*4;i<n;i+=4) key4(scores,i,query,key(i),key(i+1),key(i+2),key(i+3));
        for(int h=0;h<4;h++) {
            auto row=scores[h];
            float top=peak[h];
            for(int i=lo;i<n;i++) top=std::max(top,row[i]);
            std::fill_n(row,lo,-INFINITY);
            std::fill(row+n,row+64,-INFINITY);
            if(top>peak[h]) {
                float rescale=expf(peak[h]-top); den[h]*=rescale;
                for(int j=0;j<D;j++) out[h*D+j]*=rescale;
                peak[h]=top;
            }
            double subtotal=0;
            for(int i=lo/4*4;i<n;i+=4) {
                F p=tile_exp(vsubq_f32(vld1q_f32(row+i),vdupq_n_f32(peak[h])));
                vst1q_f32(row+i,p); subtotal+=vaddvq_f32(p);
            }
            den[h]=float(den[h]+subtotal);
        }
        weighted_values(out,scores,lo,n,[&](int i){ return layer.at(first+i).value[kv]; });
    }
    for(int h=0;h<4;h++) finish_head(out+h*D,gate[h],den[h]);
}
// Compile out all clocks and reports in the shipping library. Only the
// producer samples time, at barriers after the workers finish each stage.
#ifdef SX_PROFILE
struct StageProfile {
    using Clock=std::chrono::steady_clock;
    enum Stage { Qkv,Attention,Proj,Up,Down,Head,Other,Count };
    Clock::time_point last;
    double ms[Count]{};
    void mark(Stage s) {
        auto now=Clock::now();
        ms[s]+=std::chrono::duration<double,std::milli>(now-last).count();
        last=now;
    }
    void report(int n) const {
        printf("profile tokens=%d qkv_ms=%.3f attn_ms=%.3f proj_ms=%.3f up_gate_ms=%.3f down_ms=%.3f head_ms=%.3f other_ms=%.3f\n",
               n,ms[Qkv],ms[Attention],ms[Proj],ms[Up],ms[Down],ms[Head],ms[Other]);
    }
};
#define SX_MARK(stage) profile.mark(StageProfile::stage)
#else
#define SX_MARK(stage) ((void)0)
#endif
struct Engine {
#ifdef SX_PROFILE
    StageProfile profile;
#endif
    GGUF file;
    Pool pool;
#ifdef SX_HTP_SHADOW
    std::unique_ptr<ShadowHtp> shadow;
#endif
#ifdef SX_APP_CACHE
    PromptCache prompt;
    bool fused=false;
    alignas(64) Act hidden[Batch*H/32];
    void fused_up(const Layer& z,int n) {
        static_assert(Batch==64 && FF%32==0);
        pool.run(FF,32,[&](int i,int end){
            for(;i<end;i+=32) {
                int off=(i/8)*(H/32)*144;
                fused32(z.up.panel.get()+off,z.ge.panel.get()+off,hidden,packed,
                        acts+i/32,n,gelu,z.down.affine);
            }
        });
    }
#endif
    int capacity,pos=0;
    bool odd=false;
    Layer layers[L];
#ifdef SX_VULKAN
    std::unique_ptr<Gpu> gpu;
#endif
    const uint8_t *table;
    const float *norm;
    Phase phase[2][Batch];
    alignas(64) float x[Batch][H],tmp[Batch][H],qkv[Batch][QKV],g[Batch][8];
    alignas(64) float up[Batch][FF],ge[Batch][FF];
    alignas(64) Act acts[Batch*FF/32];
    Quad packed[Batch/4*(FF/32)];
    Half gelu[65536];
    struct alignas(64) Best { float v; int id; } best[V/256];
    Engine(const char *path,int cap,int threads):file(path),pool(threads),capacity(cap) {
        table=file.get("token_embd",H,V).p;
        norm=reinterpret_cast<const float*>(file.get("output_norm",H).p);
        for(int i=0;i<65536;i++) {
            Half h; uint16_t bits=i; memcpy(&h,&bits,2); float f=h;
            gelu[i]=0.5f*f*(1.f+tanhf(0.7978845608f*f*(1.f+0.044715f*f*f)));
        }
        for(int l=0;l<L;l++) {
            auto &z=layers[l]; z.local=l%4!=3;
            z.cache.reset(new KV[z.local?std::min(cap,Window+Batch):cap]);
            auto prefix="blk."+std::to_string(l)+".";
            z.an=reinterpret_cast<const float*>(file.get(prefix+"attn_norm",H).p);
            z.fn=reinterpret_cast<const float*>(file.get(prefix+"ffn_norm",H).p);
            auto pack=[&](Mat& m,const char *key,int cols,int rows){
                auto t=file.get(prefix+key,cols,rows); m.init(t);
                pool.run(rows,64,[&](int a,int b){ for(;a<b;a+=8) m.pack(t,a); });
            };
            pack(z.qkv,"attn_qkv",H,QKV); pack(z.gate,"attn_gate",H,8);
            pack(z.proj,"attn_output",H,H); pack(z.ge,"ffn_gate",H,FF);
            pack(z.up,"ffn_up",H,FF); pack(z.down,"ffn_down",FF,H);
        }
        pool.park();
#ifdef SX_HTP_SHADOW
        static_assert(Batch==64 && H==2048);
#ifdef SX_APP_NPU
        if(cap>=Batch) shadow=ShadowHtp::create(file.base,file.size);
#else
        if(cap>=Batch && !std::getenv("SX_CPU_ONLY")) shadow=ShadowHtp::create(file.base,file.size);
#endif
#endif
#ifdef SX_VULKAN
        const char *opt=std::getenv("SX_EXPERIMENTAL_GPU");
        if(cap>=32 && opt && !std::strcmp(opt,"1") && !std::getenv("SX_CPU_ONLY")) {
            try {
                gpu=std::make_unique<Gpu>();
                size_t bytes=0;
                for(auto &z:layers) for(auto m:{&z.qkv,&z.gate,&z.proj,&z.ge,&z.up,&z.down}) bytes+=Gpu::bytes(*m);
                gpu->init(bytes,Batch);
                for(auto &z:layers) for(auto m:{&z.qkv,&z.gate,&z.proj,&z.ge,&z.up,&z.down}) gpu->pack(*m,pool);
                if(std::getenv("SX_TRACE_GPU")) fprintf(stderr,"Vulkan ready, packed %zu bytes\n",gpu->used);
            } catch(const std::exception &e) {
                fprintf(stderr,"Vulkan initialization failed, using CPU: %s\n",e.what()); gpu.reset();
            }
            pool.park();
        }
#endif
    }
    void mm(const Mat& m,float *y,int n,const Mat *m2=nullptr,float *y2=nullptr) {
#ifdef SX_VULKAN
        if(gpu && n>=32 && n%4==0 && !m.affine && (!m2 || !m2->affine)) {
            pool.park();
            if(gpu->run(m,m2,acts,n,y,y2)) return;
            fprintf(stderr,"Vulkan dispatch failed, switching to CPU\n"); gpu.reset();
        }
#endif
        if(n>=4 && !(m.affine && odd && !m2)) pool.run((n/4)*m.k,64,[&](int i,int end){
            pack_range(packed,acts,m.k,i,end);
        });
        int nr=m.n+(m2?m2->n:0);
        pool.run(nr,n==1?64:16,[&](int a,int b){
            for(int r=a;r<b;r+=8) {
                bool second=r>=m.n;
                auto &p=second?*m2:m;
                float *dst=second?y2:y;
                int j=second?r-m.n:r;
                if(p.affine) rows<true>(p,j,acts,packed,dst,n,p.n,odd);
                else rows<false>(p,j,acts,packed,dst,n,p.n);
            }
        });
    }
    template<class Fn> void tokens(int n,Fn f) {
        pool.run(n,1,[&](int a,int b){for(;a<b;a++) f(a);});
    }
    void block(const int32_t *ids,int n,bool wide,bool final_block) {
        tokens(n,[&](int t){
            embed(table+ids[t]*1680,x[t]);
            phase[0][t].init(pos+t,64,5e6f); phase[1][t].init(pos+t,256,1e4f);
        });
        for(auto &z:layers) {
            tokens(n,[&](int t){
                rms(x[t],z.an,tmp[t]); quant(tmp[t],acts+t*(H/32),H,z.qkv.affine||z.gate.affine);
            });
            SX_MARK(Other);
            mm(z.qkv,qkv[0],n,&z.gate,g[0]);
            SX_MARK(Qkv);
            tokens(n,[&](int t){
                auto &kv=z.at(pos+t);
                for(int h=0;h<10;h++) phase[z.local][t].apply(qkv[t]+h*D,z.local?256:64);
                for(int h=0;h<2;h++) for(int j=0;j<D;j++) {
                    kv.key[h][j]=qkv[t][H+h*D+j]; kv.value[h][j]=qkv[t][H+(2+h)*D+j];
                }
            });
            // The final layer must populate every KV slot, but only the last
            // prompt token contributes to the requested logits.
            bool last=&z==&layers[L-1];
            if(last && !final_block) break;
            int skip=last?n-1:0, active=n-skip;
            SX_MARK(Other);
            if(wide) pool.run(active*2,1,[&](int i,int end){
                for(;i<end;i++) {
                    int t=i/2,kv=i%2,h=kv*4;
                    attention4(z,pos+t+skip,kv,qkv[t+skip]+h*D,g[t+skip]+h,tmp[t]+h*D);
                    quant(tmp[t]+h*D,acts+i*(4*D/32),4*D,z.proj.affine);
                }
            });
            else pool.run(active*8,1,[&](int i,int end){
                for(;i<end;i++) {
                    int t=i/8,h=i%8;
                    attention(z,pos+t+skip,h,qkv[t+skip]+h*D,g[t+skip][h],tmp[t]+h*D,n==1);
                    quant(tmp[t]+h*D,acts+i*(D/32),D,z.proj.affine);
                }
            });
            SX_MARK(Attention);
            mm(z.proj,tmp[0],active);
            SX_MARK(Proj);
            Act *ffInput=acts;
#ifdef SX_APP_CACHE
            const bool fuse=fused && !z.up.affine && !z.ge.affine;
            if(fuse) ffInput=hidden;
            if(fuse && active>=4) pool.run((active+3)/4,1,[&](int a,int end){
                for(int group=a;group<end;group++) {
                    const int first=group*4,count=std::min(4,skip+active-first);
                    for(int j=0;j<count;j++) {
                        const int t=first+j-skip;
                        fused_prepare_one(x[first+j],tmp[t],z.fn,hidden,first+j);
                    }
                    if(count==4) for(int b=0;b<H/32;b++)
                        packed[group*(H/32)+b].pack(hidden+3*group*(H/32)+b,H/32);
                }
            });
            else
#endif
            tokens(active,[&](int t){
                for(int j=0;j<H;j++) x[t+skip][j]+=tmp[t][j];
                rms(x[t+skip],z.fn,tmp[t]); quant(tmp[t],ffInput+t*(H/32),H,z.up.affine||z.ge.affine);
            });
            SX_MARK(Other);
#ifdef SX_HTP_SHADOW
            const int layer=int(&z-layers);
            const auto action=shadow?shadow->select(layer,active):Route::cpu;
            if(action!=Route::cpu) {
                pool.park();
                shadow->start(layer,tmp);
                if(action==Route::replace) {
                    if(shadow->commit(layer,tmp,pos)) {
                        tokens(active,[&](int t){for(int j=0;j<H;j++) x[t+skip][j]+=tmp[t][j];});
                        continue;
                    }
                    // QNN only sees dedicated buffers. CPU Q8 data remains available.
                    shadow.reset();
                }
            }
#endif
#ifdef SX_APP_CACHE
            if(fuse) {
                fused_up(z,active);
                SX_MARK(Up);
            } else
#endif
            {
                mm(z.up,up[0],active,&z.ge,ge[0]);
                SX_MARK(Up);
                pool.run(active*FF,512,[&](int a,int b){
                    for(;a<b;a+=512) {
                        float *u=up[a/FF]+a%FF,*v=ge[a/FF]+a%FF;
                        for(int j=0;j<512;j++) {
                            Half f=v[j]; uint16_t idx; memcpy(&idx,&f,2);
                            u[j]*=v[j]>=10?v[j]:v[j]<=-10?0.f:float(gelu[idx]);
                        }
                        quant(u,acts+a/32,512,z.down.affine);
                    }
                });
                SX_MARK(Other);
            }
            mm(z.down,tmp[0],active);
            SX_MARK(Down);
#ifdef SX_HTP_SHADOW
            if(action==Route::compare && !shadow->finish(layer,tmp,pos)) shadow.reset();
#endif
            tokens(active,[&](int t){for(int j=0;j<H;j++) x[t+skip][j]+=tmp[t][j];});
        }
        pos+=n;
    }
    int forward(const int32_t *ids,int count,float *logits,int reused=0) {
#ifdef SX_PROFILE
        const int inputCount=count;
        profile={};
        profile.last=StageProfile::Clock::now();
#endif
        int n=0;
        while(count>0) {
            int group=std::min(count,512);
            bool wide=group+reused>=64;
            reused=0;
            odd=(group&1)!=0;
            while(group>0) {
                n=std::min(Batch,group); block(ids,n,wide,count==n);
                ids+=n; count-=n; group-=n;
            }
        }
        SX_MARK(Other);
        rms(x[n-1],norm,tmp[0]); HeadAct ha[8]; head_quant(tmp[0],ha);
        pool.run(V,256,[&](int a,int b){
            for(int start=a;start<b;start+=256) {
                Best top{-INFINITY,-1};
                for(int i=start;i<start+256;i++) {
                    float score=head_dot(table+1680*i,ha);
                    if(logits) logits[i]=score;
                    if(score>top.v) top={score,i};
                }
                best[start/256]=top;
            }
        });
        pool.park();
        Best top{-INFINITY,-1}; for(auto &r:best) if(r.v>top.v) top=r;
#ifdef SX_PROFILE
        SX_MARK(Head);
        profile.report(inputCount);
#endif
        return top.id;
    }
};
#undef SX_MARK
static std::mutex api;
static std::unique_ptr<Engine> engine;
}
using namespace sx;
#ifdef SX_APP_NPU
extern "C" SPARK_API int spark_shadow_config(const char *graph,const char *library) {
    std::lock_guard<std::mutex> guard(api);
    if(engine) return -1;
    app_shadow_config.enabled=false;
    app_shadow_metrics={};
    if(!graph && !library) return 0;
    if(!graph || !library || graph[0]!='/' || library[0]!='/' ||
       std::strlen(graph)>4096 || std::strlen(library)>4096) return -2;
    try {
        app_shadow_config.graph=graph;
        app_shadow_config.library=library;
        app_shadow_config.enabled=true;
        app_shadow_metrics.state=AppShadowMetrics::configured;
        return 0;
    } catch(...) { return -3; }
}
extern "C" SPARK_API int spark_shadow_status(double *out,int count) {
    std::lock_guard<std::mutex> guard(api);
    if(!out || count!=6) return -2;
    const auto &m=app_shadow_metrics;
    out[0]=m.state; out[1]=m.checks; out[2]=m.relative;
    out[3]=m.peak; out[4]=m.exec_ms; out[5]=m.reason;
    return 0;
}
#endif
extern "C" int load(const char *gguf,int capacity,int threads) {
    std::lock_guard<std::mutex> guard(api);
    if(!gguf) { engine.reset(); return 0; }
    if(capacity<1 || capacity>1048576 || threads<0 || threads>8) return -2;
    try { engine=std::make_unique<Engine>(gguf,capacity,threads?threads:6); return 0; }
    catch(const std::exception& e) { std::fprintf(stderr,"Spark load failed: %s\n",e.what()); return -3; }
    catch(...) { return -3; }
}
extern "C" int prefill(const int32_t *ids,int count,float *logits) {
    std::lock_guard<std::mutex> guard(api);
    if(!engine) return -1;
    if(!ids || count<1 || count>engine->capacity) return -2;
    for(int j=0;j<count;j++) if(unsigned(ids[j])>=V) return -2;
#ifdef SX_APP_CACHE
    engine->prompt.length=0;
#endif
    engine->pos=0; return engine->forward(ids,count,logits);
}
extern "C" int decode(int32_t id,float *logits) {
    std::lock_guard<std::mutex> guard(api);
    if(!engine || !engine->pos) return -1;
    if(unsigned(id)>=V || engine->pos>=engine->capacity) return -2;
    return engine->forward(&id,1,logits);
}
#ifdef SX_APP_CACHE
extern "C" SPARK_API int spark_fused(int enabled) {
    std::lock_guard<std::mutex> guard(api);
    if(!engine) return -1;
    if(engine->fused!=bool(enabled)) {
        engine->fused=bool(enabled);
        engine->prompt.length=0;
        engine->pos=0;
    }
    return 0;
}
extern "C" SPARK_API int spark_prompt(const int32_t *ids,int count,int *reused) {
    std::lock_guard<std::mutex> guard(api);
    if(!engine) return -1;
    if(!ids || !reused || count<1 || count>PromptCache::limit || count>engine->capacity || engine->capacity>256) return -2;
    for(int i=0;i<count;i++) if(unsigned(ids[i])>=V) return -2;
    int skip=engine->prompt.match(ids,count);
    engine->prompt.length=0;
    engine->pos=skip;
    int token=engine->forward(ids+skip,count-skip,nullptr,skip);
    if(token>=0) engine->prompt.save(ids,count);
    *reused=skip;
    return token;
}
#endif

#ifdef SX_APP_CACHE
// IRIDIS（4.0.0 Beta5 实验性引擎）：多轮复用。前 keep 个 token 与上一次相同且仍在 KV 里，只算后面的部分。
// keep 由调用方保证 <= 当前 pos 且与 KV 内容一致；keep == count 时至少重算最后一个位置。
extern "C" SPARK_API int spark_continue(const int32_t *ids,int count,int keep,float *logits) {
    std::lock_guard<std::mutex> guard(api);
    if(!engine) return -1;
    if(!ids || count<1 || count>engine->capacity || keep<0 || keep>engine->pos) return -2;
    for(int j=0;j<count;j++) if(unsigned(ids[j])>=V) return -2;
    if(keep>=count) keep=count-1;
    engine->prompt.length=0;
    engine->pos=keep;
    return engine->forward(ids+keep,count-keep,logits,keep);
}
extern "C" SPARK_API int spark_position() {
    std::lock_guard<std::mutex> guard(api);
    return engine?engine->pos:-1;
}
#endif
