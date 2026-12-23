#pragma once
#include "kernels.hpp"
namespace sx {
inline void rms(const float *x,const float *w,float *y) {
    float64x2_t sums[4]{};
    for(int j=0;j<H;j+=8) for(int i=0;i<2;i++) {
        F a=vld1q_f32(x+j+4*i), sq=vmulq_f32(a,a);
        sums[2*i]=vaddq_f64(sums[2*i],vcvt_f64_f32(vget_low_f32(sq)));
        sums[2*i+1]=vaddq_f64(sums[2*i+1],vcvt_high_f64_f32(sq));
    }
    float v=float(vaddvq_f64(vaddq_f64(vaddq_f64(sums[0],sums[1]),vaddq_f64(sums[2],sums[3]))));
    float d=1.f/sqrtf(v/H+1e-6f);
    for(int j=0;j<H;j++) y[j]=(x[j]*d)*w[j];
}
}
