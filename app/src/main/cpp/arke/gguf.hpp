#pragma once
#include <cstdint>
#include <cstring>
#include <string>
#include <unordered_map>
#include <stdexcept>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace sx {
inline void check(bool ok) { if (!ok) throw std::runtime_error("unsupported or damaged Spark GGUF"); }
struct File {
    size_t size;
    const uint8_t *base;
    explicit File(const char *path) {
        int fd = open(path, O_RDONLY|O_CLOEXEC);
        struct stat st{};
        if (fd < 0 || fstat(fd,&st) || st.st_size < 24 || st.st_size > (1LL<<32)) {
            if (fd >= 0) close(fd);
            throw std::runtime_error("cannot open model");
        }
        size = st.st_size;
        base = static_cast<const uint8_t*>(mmap(nullptr,size,PROT_READ,MAP_PRIVATE,fd,0));
        close(fd);
        check(base != MAP_FAILED);
    }
    ~File() { munmap(const_cast<uint8_t*>(base),size); }
    File(const File&)=delete;
};
struct Tensor {
    uint64_t cols, rows, offset;
    uint32_t type;
    const uint8_t *p;
};
struct GGUF : File {
    std::unordered_map<std::string,Tensor> tensors;
    size_t pos=0;
    const uint8_t *take(uint64_t n) {
        check(n<=size-pos);
        auto p=base+pos; pos+=n; return p;
    }
    template<class T> T read() { T x; memcpy(&x,take(sizeof x),sizeof x); return x; }
    uint32_t u32() { return read<uint32_t>(); }
    uint64_t u64() { return read<uint64_t>(); }
    std::string name() { auto n=u64(); check(n<=4096); return {reinterpret_cast<const char*>(take(n)),size_t(n)}; }
    void skip(unsigned type, uint64_t n=1) {
        constexpr int bytes[]={1,1,2,2,4,4,4,1,0,0,8,8,8};
        check(type<13 && n<=(1u<<26));
        if (type==8) { while(n--) take(u64()); }
        else if(type==9) { auto t=u32(); check(t!=9); skip(t,u64()); }
        else take(n*bytes[type]);
    }
    explicit GGUF(const char *path) : File(path) {
        check(u32()==0x46554747 && u32()==3);
        auto nt=u64(), nm=u64(); check(nt==226 && nm<65536);
        unsigned align=32;
        bool arch=false,pattern=false;
        std::unordered_map<std::string,unsigned> dims={
            {"block_count",28},{"embedding_length",2048},{"feed_forward_length",6656},
            {"attention.head_count",8},{"attention.head_count_kv",2},{"attention.sliding_window",512},
            {"rope.dimension_count",64},{"rope.dimension_count_swa",256},
            {"attention.key_length",256},{"attention.value_length",256}};
        std::unordered_map<std::string,float> fp={{"rope.freq_base",5e6f},{"rope.freq_base_swa",1e4f},{"attention.layer_norm_rms_epsilon",1e-6f}};
        while(nm--) {
            auto k=name(); auto t=u32();
            if(k=="general.architecture") { check(t==8 && name()=="spark2_5"); arch=true; }
            else if(k=="general.alignment") { check(t==4); align=u32(); check(align>=4 && align<=65536 && !(align&(align-1))); }
            else if(k=="spark2_5.attention.sliding_window_pattern") {
                check(t==9 && u32()==7 && u64()==28);
                for(int i=0;i<28;i++) check(read<uint8_t>()==(i%4!=3));
                pattern=true;
            } else if(k.compare(0,9,"spark2_5.")==0) {
                k.erase(0,9);
                if(dims.count(k)) { check(t==4 && u32()==dims.at(k)); dims.erase(k); }
                else if(fp.count(k)) { check(t==6 && read<float>()==fp.at(k)); fp.erase(k); }
                else skip(t);
            } else skip(t);
        }
        check(arch && pattern && dims.empty() && fp.empty());
        while(nt--) {
            auto k=name(); unsigned rank=u32(); check(rank==1 || rank==2);
            Tensor x{}; x.cols=u64(); x.rows=rank==1?1:u64(); x.type=u32(); x.offset=u64();
            check(tensors.emplace(k,x).second);
        }
        pos=(pos+align-1)&~size_t(align-1); check(pos<=size);
    }
    Tensor get(const std::string& key,int cols,int rows=1) const {
        auto x=tensors.at(key+".weight");
        check(x.cols==unsigned(cols) && x.rows==unsigned(rows));
        if(rows==1) check(x.type==0);
        else if(rows==131072) check(x.type==14);
        else check(x.type==2 || x.type==3);
        auto n=x.cols*x.rows;
        size_t bytes=x.type==0?n*4:x.type==14?n/256*210:n/32*(x.type==2?18:20);
        check(x.offset%4==0 && x.offset<=size-pos && bytes<=size-pos-x.offset);
        x.p=base+pos+x.offset;
        return x;
    }
};
}
