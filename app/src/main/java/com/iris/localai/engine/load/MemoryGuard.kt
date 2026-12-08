package com.iris.localai.engine.load

/**
 * 3.4.1：内存保护（16 GB 手机 9B Q4 长输出闪退）。
 * 1) 加载前内存明显不够 → 按可用内存缩短这次的上下文（KV 跟着变小），最少 2048；
 * 2) 生成途中内存快不够 → 安全结束这次回复（保留已输出的），而不是被系统杀掉整个 App。Pure.
 */
object MemoryGuard {
    private const val MB = 1024L * 1024
    const val MIN_CTX = 2048
    const val CHECK_EVERY = 32
    /** 系统低内存线之外再留的余量。 */
    const val MARGIN = 256 * MB

    /** [need] 按 [requested] 估算；超出「可用 ×1.25」的部分按每 token [kvPerToken] 字节从上下文里扣掉，取 512 的倍数。 */
    fun fitContext(need: Long, avail: Long, requested: Int, kvPerToken: Long): Int {
        if (need <= 0 || avail <= 0 || kvPerToken <= 0 || requested <= MIN_CTX) return requested
        val budget = avail + avail / 4
        if (need <= budget) return requested
        val cut = (need - budget + kvPerToken - 1) / kvPerToken
        val fit = (requested.toLong() - cut).coerceAtLeast(MIN_CTX.toLong()).toInt()
        return (fit / 512 * 512).coerceIn(MIN_CTX, requested)
    }

    /** 系统已报低内存，或可用内存低于系统低内存线 + [MARGIN]（读不到时按 512 MB）。 */
    fun lowNow(avail: Long, threshold: Long, lowMemory: Boolean): Boolean {
        if (lowMemory) return true
        if (avail <= 0) return false
        val line = if (threshold > 0) threshold + MARGIN else 512 * MB
        return avail < line
    }
}

/** 3.4.1：NPU 上看不了图时改走 CPU 的判定。Pure. */
object VisionRoute {
    fun needCpu(hasImages: Boolean, supportsVision: Boolean, hasProjector: Boolean, active: com.iris.localai.engine.Backend): Boolean =
        hasImages && !supportsVision && hasProjector && active == com.iris.localai.engine.Backend.NPU
}
