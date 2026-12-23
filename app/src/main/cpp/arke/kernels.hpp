#pragma once
#include "gguf.hpp"
#include <arm_neon.h>
#include <algorithm>
#include <cmath>
#include <memory>

namespace sx {
using Half=float16_t;
using F=float32x4_t;
using I=int32x4_t;
using B=int8x16_t;
constexpr int H=2048, D=256, FF=6656, V=131072, L=28, QKV=3072;
inline float half(const uint8_t *p) { Half h; memcpy(&h,p,2); return h; }
inline B quant16(const float *x,float inv) {
    auto pair=[&](int i){
        I a=vcvtnq_s32_f32(vmulq_n_f32(vld1q_f32(x+i),inv));
        I b=vcvtnq_s32_f32(vmulq_n_f32(vld1q_f32(x+i+4),inv));
        return vcombine_s16(vmovn_s32(a),vmovn_s32(b));
    };
    return vcombine_s8(vmovn_s16(pair(0)),vmovn_s16(pair(8)));
}
struct Act { int8_t q[32]; float d,sum; };
inline void quant(const float *x,Act *a,int n,bool affine) {
    for(int i=0;i<n;i+=32,x+=32,++a) {
        F m=vabsq_f32(vld1q_f32(x));
        for(int j=4;j<32;j+=4) m=vmaxq_f32(m,vabsq_f32(vld1q_f32(x+j)));
        float d=vmaxvq_f32(m)/127.f, inv=d?1.f/d:0;
        B u=quant16(x,inv), v=quant16(x+16,inv);
        vst1q_s8(a->q,u); vst1q_s8(a->q+16,v);
        a->d=Half(d);
        a->sum=affine?float(Half(d*(vaddlvq_s8(u)+vaddlvq_s8(v)))):0;
    }
}
// A panel holds eight output rows. Adjacent rows occupy alternate 64-bit lanes.
// Encode signed Q4_0 as two's complement. Q4_1 retains its unsigned codes.
struct Mat {
#ifdef SX_VULKAN
    uint32_t gpuBase=0;
#endif
    int k=0,n=0,step=0;
    bool affine=false;
    std::unique_ptr<uint8_t[]> panel;
    void init(Tensor t) {
        k=t.cols/32; n=t.rows; affine=t.type==3; step=affine?160:144;
        panel.reset(new uint8_t[size_t(n/8)*k*step]);
    }
    void pack(Tensor t,int r) {
        int bytes=step/8;
        auto dst=panel.get()+size_t(r/8)*k*step;
        for(int b=0;b<k;b++,dst+=step) {
            for(int j=0;j<8;j++) {
                auto p=t.p+((r+j)*k+b)*bytes;
                memcpy(dst+128+j*2,p,2);
                if(affine) memcpy(dst+144+j*2,p+2,2);
                auto q=veorq_u8(vld1q_u8(p+bytes-16),vdupq_n_u8(affine?0:0x88));
                vst1_u8(dst+j*8,vget_low_u8(q)); vst1_u8(dst+64+j*8,vget_high_u8(q));
            }
        }
    }
};
template<bool A> inline B low(B q) {
    if constexpr(A) return vandq_s8(q,vdupq_n_s8(15));
    return vshlq_n_s8(q,4);
}
template<bool A> inline B high(B q) {
    if constexpr(A) return vreinterpretq_s8_u8(vshrq_n_u8(vreinterpretq_u8_s8(q),4));
    return vandq_s8(q,vdupq_n_s8(-16));
}
inline F scales(const uint8_t *p) { return vcvt_f32_f16(vld1_f16(reinterpret_cast<const Half*>(p))); }
inline B dup8(const int8_t *p) { auto x=vld1_s8(p); return vcombine_s8(x,x); }
inline B join8(const int8_t *p,const int8_t *q) { return vcombine_s8(vld1_s8(p),vld1_s8(q)); }
// Pair 8-byte operands once, then reuse across all output rows.
struct alignas(16) Quad {
    B q[4][2];
    float d[4],sum[4];
    void pack(const Act *a,int stride) {
        for(int t=0;t<4;t++) { d[t]=a[t*stride].d; sum[t]=a[t*stride].sum; }
        for(int j=0;j<2;j++) for(int i=0;i<4;i+=2) {
            auto x=vreinterpretq_s64_s8(vld1q_s8(a[2*j*stride].q+8*i));
            auto y=vreinterpretq_s64_s8(vld1q_s8(a[(2*j+1)*stride].q+8*i));
            q[i][j]=vreinterpretq_s8_s64(vzip1q_s64(x,y));
            q[i+1][j]=vreinterpretq_s8_s64(vzip2q_s64(x,y));
        }
    }
};
// Divide only at the start of a contiguous run, including when a worker's
// chunk straddles two groups of four tokens (e.g. FF/32 = 208 blocks).
inline void pack_range(Quad *dst,const Act *src,int k,int i,int end) {
    while(i<end) {
        int group=i/k, limit=std::min(end,(group+1)*k);
        const Act *a=src+3*group*k;
        for(;i<limit;i++) dst[i].pack(a+i,k);
    }
}
// SDOT computes two partial sums per row. SMMLA computes two tokens by two rows.
template<int T,bool A> inline void tile(const uint8_t *w,int k,const Act *a,const Quad *pack,float *out,int pitch) {
    static_assert(T==1 || T==2 || T==4);
    F acc[T][2]{},bias[T][2]{};
    for(int b=0;b<k;b++,w+=A?160:144,a++) {
        I dot[(T+1)/2][4]{};
        #pragma GCC unroll 2
        for(int u=0;u<2;u++) {
            auto p=reinterpret_cast<const int8_t*>(w+u*64);
            if constexpr(T==1) {
                B x=dup8(a->q+u*8), y=dup8(a->q+16+u*8);
                #pragma GCC unroll 4
                for(int j=0;j<4;j++) {
                    B z=vld1q_s8(p+16*j);
                    dot[0][j]=vdotq_s32(vdotq_s32(dot[0][j],low<A>(z),x),high<A>(z),y);
                }
            } else if constexpr(T==2) {
                // A two-token tail has no Quad. Directly pair the two real
                // columns so even a final pair never reads padding tokens.
                B x=join8(a->q+8*u,a[k].q+8*u);
                B y=join8(a->q+16+8*u,a[k].q+16+8*u);
                #pragma GCC unroll 4
                for(int j=0;j<4;j++) {
                    B z=vld1q_s8(p+16*j);
                    dot[0][j]=vmmlaq_s32(vmmlaq_s32(dot[0][j],x,low<A>(z)),y,high<A>(z));
                }
            } else {
                #pragma GCC unroll 4
                for(int j=0;j<4;j++) {
                    B z=vld1q_s8(p+16*j), l=low<A>(z), h=high<A>(z);
                    #pragma GCC unroll 2
                    for(int t=0;t<T/2;t++)
                        dot[t][j]=vmmlaq_s32(vmmlaq_s32(dot[t][j],pack[b].q[u][t],l),pack[b].q[u+2][t],h);
                }
            }
        }
        if constexpr(T==4 && !A) {
            F ds=vld1q_f32(pack[b].d);
            F pair[2]={vzip1q_f32(ds,ds),vzip2q_f32(ds,ds)};
            // SMMLA lanes are {t0r0,t0r1,t1r0,t1r1}. Accumulate in that
            // layout, moving the output transpose out of the K loop.
            for(int j=0;j<2;j++) {
                F d=scales(w+128+j*8);
                F left=vcombine_f32(vget_low_f32(d),vget_low_f32(d));
                F right=vcombine_f32(vget_high_f32(d),vget_high_f32(d));
                for(int t=0;t<2;t++) {
                    F a2=pair[t];
                    acc[2*t][j]=vfmaq_f32(acc[2*t][j],vcvtq_n_f32_s32(dot[t][2*j],4),vmulq_f32(left,a2));
                    acc[2*t+1][j]=vfmaq_f32(acc[2*t+1][j],vcvtq_n_f32_s32(dot[t][2*j+1],4),vmulq_f32(right,a2));
                }
            }
            continue;
        }
        #pragma GCC unroll 2
        for(int j=0;j<2;j++) {
            F d=scales(w+128+j*8);
            #pragma GCC unroll 4
            for(int t=0;t<T;t++) {
                I x=dot[t/2][2*j],y=dot[t/2][2*j+1];
                I v=T==1?vpaddq_s32(x,y):(t%2?vcombine_s32(vget_high_s32(x),vget_high_s32(y)):vcombine_s32(vget_low_s32(x),vget_low_s32(y)));
                // Signed nibbles are multiplied by 16, exactly undone by SCVTF.
                F f=A?vcvtq_f32_s32(v):vcvtq_n_f32_s32(v,4);
                F scale=vmulq_n_f32(d,T==4?pack[b].d[t]:a[t*k].d);
                if constexpr(A) {
                    F term=vmulq_f32(f,scale);
                    asm("" : "+w"(term));
                    acc[t][j]=vaddq_f32(acc[t][j],term);
                } else acc[t][j]=vfmaq_f32(acc[t][j],f,scale);
                if constexpr(A) bias[t][j]=vfmaq_n_f32(bias[t][j],scales(w+144+j*8),T==4?pack[b].sum[t]:a[t*k].sum);
            }
        }
    }
    if constexpr(T==4 && !A) {
        for(int t=0;t<4;t+=2) for(int j=0;j<2;j++) {
            F l=acc[t][j],r=acc[t+1][j];
            vst1q_f32(out+t*pitch+4*j,vcombine_f32(vget_low_f32(l),vget_low_f32(r)));
            vst1q_f32(out+(t+1)*pitch+4*j,vcombine_f32(vget_high_f32(l),vget_high_f32(r)));
        }
        return;
    }
    for(int t=0;t<T;t++) for(int j=0;j<2;j++) vst1q_f32(out+t*pitch+j*4,A?vaddq_f32(acc[t][j],bias[t][j]):acc[t][j]);
}
// Single-column Q4_1 uses four 4-byte partial sums and separate even/odd
// block accumulators. Rounding the products before adding matters here.
inline void affine_one(const uint8_t *w,int k,const Act *a,float *out) {
    // The same input feeds four rows. Keep each row's four SDOT partial
    // sums intact until the last block, then reduce exactly as before.
    for(int row=0;row<8;row+=4) {
        F sum[2][4]{},offset{};
        for(int b=0;b<k;b+=2) {
            F add{};
            #pragma GCC unroll 2
            for(int j=0;j<2;j++) {
                const auto p=w+(b+j)*160;
                const Act& v=a[b+j];
                B x=vld1q_s8(v.q), y=vld1q_s8(v.q+16);
                F d=vmulq_n_f32(scales(p+128+2*row),v.d);
                add=vfmaq_n_f32(add,scales(p+144+2*row),v.sum);
                #pragma GCC unroll 4
                for(int r=0;r<4;r++) {
                    auto bytes=reinterpret_cast<const int8_t*>(p+8*(row+r));
                    B q=join8(bytes,bytes+64);
                    I dot=vdotq_s32(vdupq_n_s32(0),low<true>(q),x);
                    dot=vdotq_s32(dot,high<true>(q),y);
                    F term=vmulq_n_f32(vcvtq_f32_s32(dot),d[r]);
                    asm("" : "+w"(term)); // Round before accumulation.
                    sum[j][r]=vaddq_f32(sum[j][r],term);
                }
            }
            offset=vaddq_f32(offset,add);
        }
        F total[2];
        for(int j=0;j<2;j++) {
            auto& s=sum[j];
            total[j]=vpaddq_f32(vpaddq_f32(s[0],s[1]),vpaddq_f32(s[2],s[3]));
        }
        vst1q_f32(out+row,vaddq_f32(vaddq_f32(total[0],total[1]),offset));
    }
}
template<bool A> inline void panel_rows(const uint8_t *w,int k,const Act *a,const Quad *pack,float *out,int batch,int pitch,bool odd) {
    if constexpr(A) if(odd || batch==1) {
        for(int t=0;t<batch;t++) affine_one(w,k,a+t*k,out+t*pitch);
        return;
    }
    int t=0;
    for(;t+4<=batch;t+=4) tile<4,A>(w,k,a+t*k,pack+(t/4)*k,out+t*pitch,pitch);
    if(t+2<=batch) {
        tile<2,A>(w,k,a+t*k,nullptr,out+t*pitch,pitch);
        t+=2;
    }
    if(t<batch) tile<1,A>(w,k,a+t*k,nullptr,out+t*pitch,pitch);
}
template<bool A> inline void rows(const Mat& m,int r,const Act *a,const Quad *pack,float *out,int batch,int pitch,bool odd=false) {
    auto w=m.panel.get()+(r/8)*m.k*m.step;
    panel_rows<A>(w,m.k,a,pack,out+r,batch,pitch,odd);
}
// Q6_K. Each 128-value half has two low-nibble vectors per 16-element lane
// and a shared vector containing four pairs of high bits.
template<int J> inline B q6code(uint8x16_t l,uint8x16_t h) {
    // Each pair in h already has its sign bit inverted. Move it into bits
    // 7:6 and sign-extend by two before inserting the low four bits.
    if constexpr(J<3) h=vshlq_n_u8(h,6-2*J);
    auto top=vreinterpretq_u8_s8(vshrq_n_s8(vreinterpretq_s8_u8(h),2));
    if constexpr(J>=2) return vreinterpretq_s8_u8(vsriq_n_u8(top,l,4));
    return vreinterpretq_s8_u8(vbslq_u8(vdupq_n_u8(15),l,top));
}
inline void embed(const uint8_t *p,float *out) {
    for(int b=0;b<8;b++,p+=210,out+=256) {
        float d=half(p+208);
        for(int j=0;j<256;j++) {
            int i=j%128, g=i/32;
            int l=p[j/128*64+i%64]>>(g/2*4), h=p[128+j/128*32+i%32]>>(g*2);
            out[j]=d*int8_t(p[192+j/16])*(((l&15)|((h&3)<<4))-32);
        }
    }
}
struct HeadAct { int8_t q[256]; float d; };
inline void head_quant(const float *x,HeadAct *a) {
    for(int b=0;b<8;b++,a++,x+=256) {
        float mx=0;
        for(int j=0;j<256;j++) if(fabsf(x[j])>fabsf(mx)) mx=x[j];
        float inv=mx?-127.f/mx:0;
        a->d=inv?1.f/inv:0;
        for(int j=0;j<256;j+=16) vst1q_s8(a->q+j,quant16(x+j,inv));
    }
}
inline float head_dot(const uint8_t *p,const HeadAct *a) {
    float sum=0;
    for(int b=0;b<8;b++,p+=210,a++) {
        I total=vdupq_n_s32(0);
        #pragma GCC unroll 2
        for(int h=0;h<2;h++) {
            I v[8];
            #pragma GCC unroll 2
            for(int j=0;j<2;j++) {
                auto l=vld1q_u8(p+h*64+j*16), m=vld1q_u8(p+h*64+j*16+32);
                // XOR flips bit 5 of all four codes, mapping 0..63 to -32..31.
                auto hi=veorq_u8(vld1q_u8(p+128+h*32+j*16),vdupq_n_u8(0xaa));
                auto x=a->q+h*128+j*16;
                v[j]=vdotq_s32(vdupq_n_s32(0),q6code<0>(l,hi),vld1q_s8(x));
                v[j+2]=vdotq_s32(vdupq_n_s32(0),q6code<1>(m,hi),vld1q_s8(x+32));
                v[j+4]=vdotq_s32(vdupq_n_s32(0),q6code<2>(l,hi),vld1q_s8(x+64));
                v[j+6]=vdotq_s32(vdupq_n_s32(0),q6code<3>(m,hi),vld1q_s8(x+96));
            }
            auto s=vmovl_s8(vld1_s8(reinterpret_cast<const int8_t*>(p+192+h*8)));
            I u=vpaddq_s32(vpaddq_s32(v[0],v[1]),vpaddq_s32(v[2],v[3]));
            I z=vpaddq_s32(vpaddq_s32(v[4],v[5]),vpaddq_s32(v[6],v[7]));
            total=vmlaq_s32(total,u,vmovl_s16(vget_low_s16(s)));
            total=vmlaq_s32(total,z,vmovl_s16(vget_high_s16(s)));
        }
        float term=float(vaddvq_s32(total))*(a->d*half(p+208));
        asm("" : "+w"(term));
        sum+=term;
    }
    return sum;
}

// Retain four heads x 16 dimensions in registers across consecutive keys.
// Limit the working set with a 16-key tile even at the full 2 KiB KV stride.
template<class Values>
inline void weighted_values(float *out,const float scores[4][64],int lo,int n,Values value) {
    for(int base=lo;base<n;base+=16) {
        int end=std::min(base+16,n);
        const Half *values[16];
        for(int i=base;i<end;i++) values[i-base]=value(i);
        for(int j=0;j<D;j+=16) {
            F acc[4][4];
            for(int h=0;h<4;h++) for(int r=0;r<4;r++)
                acc[h][r]=vld1q_f32(out+h*D+j+4*r);
            for(int i=base;i<end;i++) {
                const Half *v=values[i-base]+j;
                for(int r=0;r<4;r++) {
                    F x=vcvt_f32_f16(vld1_f16(v+4*r));
                    for(int h=0;h<4;h++) acc[h][r]=vfmaq_n_f32(acc[h][r],x,scores[h][i]);
                }
            }
            for(int h=0;h<4;h++) for(int r=0;r<4;r++)
                vst1q_f32(out+h*D+j+4*r,acc[h][r]);
        }
    }
}
}
