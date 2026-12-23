package com.iris.localai.engine.arke

/** JNI of libiris_arke.so (app/src/main/cpp/arke/arke_jni.cpp). Every call checks the CPU first (i8mm etc.). */
object ArkeNative {
    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("iris_arke") }.isSuccess }

    /** library present and this CPU can run it (ARMv8.6 dotprod + fp16fml + i8mm). */
    val available: Boolean by lazy { loaded && runCatching { supported() == 1 }.getOrDefault(false) }

    @JvmStatic external fun supported(): Int
    /** 0 = ok; -2 bad args, -3 not a Spark Q4_0 GGUF the engine can read, -10 CPU, -12 args. */
    @JvmStatic external fun open(path: String, capacity: Int, threads: Int): Int
    @JvmStatic external fun close(): Int
    @JvmStatic external fun fused(on: Boolean): Int
    /** tokens in the KV cache, -1 = nothing loaded. */
    @JvmStatic external fun position(): Int
    /** temperature ≤ 0 with no penalties = greedy (the engine then skips writing logits). seed < 0 = random. */
    @JvmStatic external fun sampler(
        temperature: Float, topP: Float, topK: Int, minP: Float,
        repeatPenalty: Float, repeatLastN: Int, presence: Float, frequency: Float, seed: Long,
    )
    /** the whole prompt; the first [keep] tokens are already in the KV cache. First reply token or < 0. */
    @JvmStatic external fun prompt(ids: IntArray, keep: Int): Int
    /** feed the token just produced, get the next or < 0 (-2 = context full). */
    @JvmStatic external fun next(token: Int): Int
}
