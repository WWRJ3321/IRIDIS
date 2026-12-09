package com.iris.localai.engine

import com.iris.localai.data.ModelOverrides

/**
 * 3.4.0「测最快配置」：用户手动触发，对当前模型依次试后端（设备支持的 CPU / GPU / NPU）、线程数、批大小，
 * 用固定短提示测速度，列出结果并可一键应用最快组合。不做任何自动切档（RJ 12-03）。纯函数，单测覆盖。
 */
object SpeedTuneMath {
    /** 固定短提示（约 120 token）：内容无关紧要，只要每次一样。 */
    val PROMPT: String = buildString {
        append("下面是一段测试文字，请忽略它的内容。")
        repeat(4) { append("本地大模型在手机上运行时，预填充速度取决于矩阵乘法吞吐，解码速度取决于内存带宽。") }
        append("\n请从 1 开始用阿拉伯数字连续数下去，用逗号分隔，不要说别的。")
    }
    /** 每次生成的 token 数。 */
    const val GEN_TOKENS = 32
    /** 批大小候选（只有支持批大小的引擎才试）。 */
    val BATCHES = listOf(128, 256, 512)
    /** 综合分按「一次典型对话」折算：读 [REF_PROMPT] 个 token、写 [REF_GEN] 个 token。 */
    const val REF_PROMPT = 300f
    const val REF_GEN = 150f

    /** 测完怎么恢复原来加载的模型。 */
    enum class Restore { UNLOAD, RELOAD, LOAD_PREV }

    /**
     * 3.4.4（I-016）：原来没加载 → 卸载；原来就是被测的模型且它此刻仍处于加载好的状态（测试组合）→ reload 换回原设置；
     * 其他（被取消、最后一个组合加载失败、原来是别的模型）→ load(prev)。reload() 在 readyModel 为空时什么都不做。
     */
    fun restoreStep(prevPath: String?, tunedPath: String, readyPath: String?): Restore = when {
        prevPath == null -> Restore.UNLOAD
        prevPath == tunedPath && readyPath == tunedPath -> Restore.RELOAD
        else -> Restore.LOAD_PREV
    }

    data class Combo(val backend: Backend, val threads: Int = 0, val batch: Int = 0)
    enum class Skip { MEMORY, UNAVAILABLE, FAILED }
    data class Row(val combo: Combo, val prefillTps: Float = 0f, val decodeTps: Float = 0f, val skip: Skip? = null) {
        val score: Float get() = if (skip != null) 0f else score(prefillTps, decodeTps)
    }

    /** 线程数候选：2 / 4 / 6 / 8 和大核数，不超过总核数，去重升序。 */
    fun threadCandidates(performanceCores: Int, totalCores: Int): List<Int> {
        val max = totalCores.coerceAtLeast(1)
        return (listOf(2, 4, 6, 8) + performanceCores).filter { it in 1..max }.distinct().sorted()
    }

    /** 试的顺序：CPU → GPU → NPU，只留设备支持且没崩过的。 */
    fun backends(available: Collection<Backend>, crashed: Collection<Backend>): List<Backend> =
        listOf(Backend.CPU, Backend.GPU, Backend.NPU).filter { it in available && it !in crashed }

    /** 综合速度（token/s）：读 300 + 写 150 个 token 的总量 ÷ 总耗时。任一项为 0 → 0。 */
    fun score(prefillTps: Float, decodeTps: Float): Float {
        if (prefillTps <= 0f || decodeTps <= 0f) return 0f
        return (REF_PROMPT + REF_GEN) / (REF_PROMPT / prefillTps + REF_GEN / decodeTps)
    }

    fun best(rows: List<Row>): Row? = rows.filter { it.skip == null && it.score > 0f }.maxByOrNull { it.score }

    /** 同一后端里综合分最高的线程数（没有 → 0 = 跟随档位）。 */
    fun bestThreads(rows: List<Row>, backend: Backend): Int =
        rows.filter { it.combo.backend == backend && it.skip == null && it.score > 0f }.maxByOrNull { it.score }?.combo?.threads ?: 0

    /** 失败信息像内存不足。 */
    fun looksLikeMemory(message: String?): Boolean {
        val m = message?.lowercase() ?: return false
        return listOf("内存", "記憶體", "memory", "oom", "alloc", "mmap", "lowmemory").any { it in m }
    }

    /** 测量步数（进度条用）。 */
    fun steps(backends: List<Backend>, threadSweep: (Backend) -> Int, batchSweep: (Backend) -> Int): Int =
        backends.sumOf { b -> threadSweep(b).coerceAtLeast(1) + batchSweep(b) }

    /** 应用某个组合：后端必设；线程 / 批大小为 0 的保持原样。 */
    fun apply(o: ModelOverrides, c: Combo): ModelOverrides = o.copy(
        backend = c.backend.name,
        threads = if (c.threads > 0) c.threads else o.threads,
        batchSize = if (c.batch > 0) c.batch else o.batchSize,
    )
}
