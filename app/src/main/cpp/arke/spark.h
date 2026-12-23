#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
#define SPARK_API __attribute__((visibility("default")))
/* Single sequence. load(NULL,0,0) releases the current model. threads=0 selects 6. */
SPARK_API int load(const char *gguf, int capacity, int threads);
/* Start a new sequence. Returns the next greedy token, or a negative error.
   logits is optional. When non-null, supply 131072 writable floats. */
SPARK_API int prefill(const int32_t *ids, int count, float *logits);
/* Append one supplied token. Same output contract as prefill. */
SPARK_API int decode(int32_t id, float *logits);
#ifdef __cplusplus
}
#endif
