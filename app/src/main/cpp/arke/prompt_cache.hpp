#pragma once
#include <stdint.h>
namespace sx {
// Only for the app's bounded CPU context. Decoding never wraps the 576-slot
// local KV ring. Never include decoded answer tokens in the next prompt.
struct PromptCache {
    static constexpr int limit=128;
    int32_t ids[limit];
    int length=0;
    int match(const int32_t* input,int count) const {
        // attention4 and Q4_1 use different reductions across these boundaries.
        if (!length || count<1 || count>limit || (length>=64)!=(count>=64) || ((length^count)&1)) return 0;
        int i=0;
        while(i<length && i<count-1 && ids[i]==input[i]) ++i;
        // Preserve 4-column panel alignment and recompute at least the final
        // position. An even prompt always has at least two remaining tokens.
        return i & ~3;
    }
    void save(const int32_t* input,int count) {
        length=count>0 && count<=limit ? count : 0;
        for(int i=0;i<length;++i) ids[i]=input[i];
    }
};
}
