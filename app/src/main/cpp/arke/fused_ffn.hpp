#pragma once
#include "kernels.hpp"
#include "rms.hpp"

namespace sx {
// Residual, RMSNorm, Q8 conversion, and four-column packing share one task.
inline void fused_prepare_one(float *state,float *delta,const float *norm,
                              Act *input,int token) {
    constexpr int k=H/32;
    for(int i=0;i<H;i++) state[i]+=delta[i];
    rms(state,norm,delta);
    quant(delta,input+token*k,H,false);
}
// A job owns one full Q8 block per token, so no other worker touches
// these outputs. Input activations MUST be separate from the destination.
inline void fused32(const uint8_t *up, const uint8_t *gate, const Act *input,
                    const Quad *pack, Act *dst, int n, const Half *gelu, bool affine) {
    constexpr int k=H/32;
    alignas(64) float u[64*32],v[64*32];
    for(int row=0;row<32;row+=8) {
        const int off=(row/8)*k*144;
        panel_rows<false>(up+off,k,input,pack,u+row,n,32,false);
        panel_rows<false>(gate+off,k,input,pack,v+row,n,32,false);
    }
    for(int t=0;t<n;t++) {
        for(int j=32*t;j<32*(t+1);j++) {
            Half f=v[j]; uint16_t idx; memcpy(&idx,&f,2);
            u[j]*=v[j]>=10?v[j]:v[j]<=-10?0.f:float(gelu[idx]);
        }
        quant(u+32*t,dst+t*(FF/32),32,affine);
    }
}
}
