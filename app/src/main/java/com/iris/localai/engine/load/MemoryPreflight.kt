package com.iris.localai.engine.load

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.*
import com.iris.localai.engine.resources.*

/**
 * before a load, compare free RAM with what the model needs (weights + KV cache + a
 * fixed overhead; a GPU load also copies the weights into GPU buffers). Never blocks: a tight
 * fit only produces a warning that suggests a smaller model / tier, a shorter context or CPU.
 * Works next to the 2.2.13 crash memory (safe mode), not instead of it.
 */
object MemoryPreflight {
    enum class Level { OK, TIGHT, SHORT }
    data class Verdict(val level: Level, val needBytes: Long, val availBytes: Long, val message: String?)

    private const val MB = 1024L * 1024
    private const val OVERHEAD = 300 * MB

    /** Rough KV bytes per token, scaled with model size (1B ≈ 16 KB, 7B ≈ 100 KB at f16). */
    fun kvPerToken(modelBytes: Long): Long = maxOf(16 * 1024L, modelBytes / 40_000)

    /** 3.2.5：GGUF 头算得的 KV 字节/token（[GgufQuant.Info.kvBytesPerToken]）优先，读不到才按文件大小估。 */
    fun kvPerToken(modelBytes: Long, knownKv: Long): Long = if (knownKv > 0) knownKv else kvPerToken(modelBytes)

    fun need(modelBytes: Long, contextLength: Int, gpu: Boolean, knownKv: Long = 0L): Long =
        modelBytes + modelBytes / 8 + kvPerToken(modelBytes, knownKv) * contextLength.coerceAtLeast(512) + OVERHEAD +
            (if (gpu) modelBytes else 0L)

    /**
     * 3.2.5：整模型常驻所需（MoE「专家按需加载」自动判定用）。权重只算一份：CPU 上是 mmap / repack，
     * GPU（Adreno 与 CPU 共用内存）上权重进 GPU 缓冲后 mmap 页即可回收，不是两份常驻。
     */
    fun residentNeed(modelBytes: Long, contextLength: Int, knownKv: Long): Long =
        modelBytes + modelBytes / 16 + kvPerToken(modelBytes, knownKv) * contextLength.coerceAtLeast(512) + OVERHEAD

    /** 总内存里留给一个模型的上限：其余是系统、界面与本 App；后台缓存进程由系统回收。 */
    const val RESIDENT_TOTAL_PCT = 70

    /**
     * 3.2.5：能否整模型常驻。availMem 只是此刻空闲（不含可杀的后台），所以「此刻放得下（宽 25%，同 [check]）」
     * 或「不超过总内存 [RESIDENT_TOTAL_PCT]%」都算放得下。16 GB 手机上 9 GB 的 MoE 由此常驻，12 GB 手机仍按需加载。
     */
    fun fitsResident(needBytes: Long, availBytes: Long, totalBytes: Long): Boolean =
        needBytes > 0 && ((availBytes > 0 && needBytes <= availBytes + availBytes / 4) ||
            (totalBytes > 0 && needBytes <= totalBytes / 100 * RESIDENT_TOTAL_PCT))

    /**
     * 专家按需加载（MoE）时的内存需求：非专家张量 + 专家张量的 25%（常驻热点页）+ KV；
     * GPU 只额外拷贝非专家部分。[extraBytes] 为 mmproj 等其它文件。
     */
    fun needMoe(nonExpertBytes: Long, expertBytes: Long, extraBytes: Long, contextLength: Int, gpu: Boolean, knownKv: Long = 0L): Long {
        val resident = nonExpertBytes + expertBytes / 4 + extraBytes
        val total = nonExpertBytes + expertBytes + extraBytes
        return resident + resident / 8 + kvPerToken(total, knownKv) * contextLength.coerceAtLeast(512) + OVERHEAD +
            (if (gpu) nonExpertBytes + extraBytes else 0L)
    }

    fun check(availBytes: Long, modelBytes: Long, contextLength: Int, gpu: Boolean, needOverride: Long = 0L): Verdict {
        if (modelBytes <= 0 || availBytes <= 0) return Verdict(Level.OK, 0, availBytes, null)
        val need = if (needOverride > 0) needOverride else need(modelBytes, contextLength, gpu)
        val level = when {
            // Beta2：availMem 不含可回收的缓存与后台，估算本身也偏保守——超出 25% 以内仍算够用
            need <= availBytes + availBytes / 4 -> Level.OK
            need <= availBytes * 2 -> Level.TIGHT
            else -> Level.SHORT
        }
        if (level == Level.OK) return Verdict(level, need, availBytes, null)
        val tip = buildList {
            if (gpu) add(I18n.s(R.string.engine_52746f))
            if (contextLength > 2048) add(I18n.s(R.string.engine_ea59f5, maxOf(2048, contextLength / 2)))
            add(I18n.s(R.string.engine_0e6914))
        }.joinToString(I18n.s(R.string.agent_b50566))
        val head = if (level == Level.SHORT) I18n.s(R.string.engine_8b435d) else I18n.s(R.string.engine_6c66e0)
        return Verdict(level, need, availBytes, I18n.s(R.string.engine_ece637, head, gb(need), gb(availBytes), tip))
    }

    fun gb(b: Long): String = String.format(java.util.Locale.US, "%.1f GB", b / (1024.0 * MB))
}
