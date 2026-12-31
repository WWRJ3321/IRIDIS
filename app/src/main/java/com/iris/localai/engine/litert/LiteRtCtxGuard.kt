package com.iris.localai.engine.litert

/** 4000042：LiteRT 回复最多还能写多少（估算 token），留出余量，避免 KV 写满原生崩溃。纯函数。 */
object LiteRtCtxGuard {
    /** 4000049：每张图的视觉 token 保守估算。 */
    const val IMG_TOKENS = 300

    fun margin(maxTokens: Int): Int = maxOf(128, maxTokens / 16)

    fun budget(maxTokens: Int, promptTokens: Int): Int =
        (maxTokens - promptTokens - margin(maxTokens)).coerceAtLeast(64)

    fun imageTokens(count: Int): Int = count.coerceAtLeast(0) * IMG_TOKENS

    /** 复用会话时的已占用量：取估算和「运行时实际数 + 本条消息」中较大的；实际数拿不到时只用估算。 */
    fun promptTokens(estTokens: Int, usedTokens: Int?, lastTokens: Int): Int =
        if (usedTokens == null || usedTokens < 0) estTokens else maxOf(estTokens, usedTokens + lastTokens)

    /** 复用后留给回复的空间不足四分之一窗口，且按历史重建能省出空间时，改为重建。 */
    fun shouldRebuild(maxTokens: Int, reusePrompt: Int, estTokens: Int): Boolean =
        maxTokens - reusePrompt - margin(maxTokens) < maxTokens / 4 && estTokens < reusePrompt
}
