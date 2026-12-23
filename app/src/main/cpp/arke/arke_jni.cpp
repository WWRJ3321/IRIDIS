// IRIDIS 4.0.0 Beta5：ARKE Spark 实验性引擎的 JNI 层（com.iris.localai.engine.arke.ArkeNative）。
// 本文件按基础 ARMv8-A 编译：能力检查之前不碰引擎（spark.cpp 用 armv8.6-a + i8mm 编译）。
// 和 ARKE 自带的 libarke.so 相比：上下文可到 8192、多轮复用（spark_continue）、
// 温度 / Top-K / Top-P / Min-P / 重复惩罚采样（要 logits 时才让引擎写 131072 个分数）。
#include <jni.h>
#include <stdint.h>
#include <algorithm>
#include <cmath>
#include <mutex>
#include <random>
#include <vector>
#if defined(__aarch64__) && defined(__ANDROID__)
#include <asm/hwcap.h>
#include <sys/auxv.h>
#elif defined(__aarch64__) && defined(__linux__)
#include <sys/auxv.h>
#ifndef HWCAP2_I8MM
#define HWCAP2_I8MM (1 << 13)
#endif
#ifndef HWCAP_ASIMDDP
#define HWCAP_ASIMDDP (1 << 20)
#endif
#ifndef HWCAP_ASIMDFHM
#define HWCAP_ASIMDFHM (1 << 23)
#endif
#ifndef HWCAP_FPHP
#define HWCAP_FPHP (1 << 9)
#endif
#ifndef HWCAP_ASIMDHP
#define HWCAP_ASIMDHP (1 << 10)
#endif
#ifndef HWCAP_ASIMD
#define HWCAP_ASIMD (1 << 1)
#endif
#endif
#include "spark.h"

extern "C" int spark_continue(const int32_t *ids, int count, int keep, float *logits);
extern "C" int spark_position();
extern "C" int spark_fused(int enabled);

namespace {
constexpr int V = 131072;

bool capable() {
#if defined(__aarch64__) && defined(__linux__)
    constexpr unsigned long need = HWCAP_ASIMD | HWCAP_FPHP | HWCAP_ASIMDHP | HWCAP_ASIMDDP | HWCAP_ASIMDFHM;
    return (getauxval(AT_HWCAP) & need) == need && (getauxval(AT_HWCAP2) & HWCAP2_I8MM);
#else
    return false;
#endif
}

struct Sampler {
    float temp = 0.f, topP = 1.f, minP = 0.f, repeat = 1.f, presence = 0.f, frequency = 0.f;
    int topK = 0, lastN = 64;
    std::mt19937 rng{std::random_device{}()};
    std::vector<int> recent;     // prompt tail + generated tokens, for penalties
    std::vector<float> logits;
    std::vector<int> idx;
    bool needsLogits() const {
        return temp > 0.f || (repeat != 1.f && lastN != 0) || presence != 0.f || frequency != 0.f;
    }
    void remember(int id) {
        recent.push_back(id);
        int keep = lastN < 0 ? 4096 : lastN;
        if ((int)recent.size() > keep + 256) recent.erase(recent.begin(), recent.end() - keep);
    }
    int pick(int greedy) {
        if (!needsLogits()) return greedy;
        float *l = logits.data();
        // penalties over the last N tokens (llama.cpp semantics)
        int window = lastN < 0 ? (int)recent.size() : std::min<int>(lastN, recent.size());
        if (window > 0 && (repeat != 1.f || presence != 0.f || frequency != 0.f)) {
            std::vector<std::pair<int, int>> counts;
            counts.reserve(window);
            for (int i = (int)recent.size() - window; i < (int)recent.size(); i++) {
                int id = recent[i];
                auto it = std::find_if(counts.begin(), counts.end(), [&](auto &p) { return p.first == id; });
                if (it == counts.end()) counts.push_back({id, 1}); else it->second++;
            }
            for (auto &[id, n] : counts) {
                float &x = l[id];
                if (repeat != 1.f) x = x > 0 ? x / repeat : x * repeat;
                x -= frequency * n + presence;
            }
        }
        if (temp <= 0.f) return int(std::max_element(l, l + V) - l);
        // candidates: top K (or 256 when K is off) by score, O(V)
        int k = topK > 0 ? std::min(topK, 256) : 256;
        idx.resize(V);
        for (int i = 0; i < V; i++) idx[i] = i;
        std::nth_element(idx.begin(), idx.begin() + k, idx.end(), [&](int a, int b) { return l[a] > l[b]; });
        idx.resize(k);
        std::sort(idx.begin(), idx.end(), [&](int a, int b) { return l[a] > l[b]; });
        std::vector<double> p(k);
        double top = l[idx[0]] / temp, sum = 0;
        for (int i = 0; i < k; i++) { p[i] = std::exp(l[idx[i]] / temp - top); sum += p[i]; }
        // min-p relative to the best candidate, then top-p
        int n = k;
        if (minP > 0.f) { while (n > 1 && p[n - 1] < minP * p[0]) n--; }
        if (topP < 1.f) {
            double acc = 0, limit = topP * sum;
            for (int i = 0; i < n; i++) { acc += p[i]; if (acc >= limit) { n = i + 1; break; } }
        }
        double total = 0;
        for (int i = 0; i < n; i++) total += p[i];
        double r = std::uniform_real_distribution<double>(0.0, total)(rng);
        for (int i = 0; i < n; i++) { r -= p[i]; if (r <= 0) return idx[i]; }
        return idx[n - 1];
    }
};

std::mutex lock;
Sampler sampler;
}

#define JNI(ret, fn) extern "C" JNIEXPORT ret JNICALL Java_com_iris_localai_engine_arke_ArkeNative_##fn

JNI(jint, supported)(JNIEnv *, jclass) { return capable() ? 1 : 0; }

JNI(jint, open)(JNIEnv *env, jclass, jstring model, jint capacity, jint threads) {
    if (!capable()) return -10;
    if (!model || capacity < 64 || capacity > 32768 || threads < 1 || threads > 8) return -12;
    const char *path = env->GetStringUTFChars(model, nullptr);
    if (!path) return -11;
    int code = load(path, capacity, threads);
    env->ReleaseStringUTFChars(model, path);
    return code;
}

JNI(jint, close)(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> g(lock);
    sampler.recent.clear();
    return capable() ? load(nullptr, 0, 0) : 0;
}

JNI(jint, fused)(JNIEnv *, jclass, jboolean on) { return capable() ? spark_fused(on ? 1 : 0) : -10; }

JNI(jint, position)(JNIEnv *, jclass) { return capable() ? spark_position() : -10; }

JNI(void, sampler)(JNIEnv *, jclass, jfloat temp, jfloat topP, jint topK, jfloat minP,
                   jfloat repeat, jint lastN, jfloat presence, jfloat frequency, jlong seed) {
    std::lock_guard<std::mutex> g(lock);
    sampler.temp = temp; sampler.topP = topP; sampler.topK = topK; sampler.minP = minP;
    sampler.repeat = repeat; sampler.lastN = lastN; sampler.presence = presence; sampler.frequency = frequency;
    if (seed >= 0) sampler.rng.seed((uint32_t)seed); else sampler.rng.seed(std::random_device{}());
}

/** whole prompt; the first [keep] tokens are already in the KV cache. Returns the first reply token or < 0. */
JNI(jint, prompt)(JNIEnv *env, jclass, jintArray tokens, jint keep) {
    if (!capable()) return -10;
    if (!tokens) return -2;
    jsize n = env->GetArrayLength(tokens);
    if (n <= 0) return -2;
    std::vector<int32_t> ids(n);
    env->GetIntArrayRegion(tokens, 0, n, reinterpret_cast<jint *>(ids.data()));
    if (env->ExceptionCheck()) return -3;
    std::lock_guard<std::mutex> g(lock);
    bool want = sampler.needsLogits();
    if (want) sampler.logits.resize(V);
    int greedy = spark_continue(ids.data(), n, keep, want ? sampler.logits.data() : nullptr);
    if (greedy < 0) return greedy;
    sampler.recent.assign(ids.end() - std::min<int>(n, 256), ids.end());
    int id = sampler.pick(greedy);
    sampler.remember(id);
    return id;
}

/** feed [token] (the one just produced) and return the next one or < 0. */
JNI(jint, next)(JNIEnv *, jclass, jint token) {
    if (!capable()) return -10;
    std::lock_guard<std::mutex> g(lock);
    bool want = sampler.needsLogits();
    if (want) sampler.logits.resize(V);
    int greedy = decode(token, want ? sampler.logits.data() : nullptr);
    if (greedy < 0) return greedy;
    int id = sampler.pick(greedy);
    sampler.remember(id);
    return id;
}
