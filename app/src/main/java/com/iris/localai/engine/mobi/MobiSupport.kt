package com.iris.localai.engine.mobi

import java.io.File

/**
 * MobiInfer（上海交通大学 IPADS-SAI，Apache-2.0 + 商用附加条款）：35B MoE 在骁龙 NPU 上跑，专家按层从存储调度。
 * 只在骁龙 8 Elite（Hexagon V79）及以后显示。纯函数部分有单测（V4000303Test）。
 */
object MobiSupport {
    /** 8 Elite = 79，8 Elite Gen 5 = 81。 */
    val ARCHS = setOf(79, 81)
    /** 官方说明：16 GB 内存起。 */
    const val MIN_RAM_BYTES = 14_500_000_000L

    fun archOk(arch: Int?): Boolean = arch != null && arch in ARCHS

    @Volatile private var cached: Boolean? = null

    fun deviceOk(): Boolean = cached ?: runCatching {
        val b = android.os.Build::class.java
        val man = runCatching { b.getField("SOC_MANUFACTURER").get(null) as? String }.getOrNull()
        val soc = runCatching { b.getField("SOC_MODEL").get(null) as? String }.getOrNull()
        archOk(com.iris.localai.engine.geniex.GenieXLibs.hexagonArch(man, soc))
    }.getOrDefault(false).also { cached = it }

    /** 官方默认内存预算 10200 MB；总内存减去 max(3 GB, 20%) 更小时用它，不低于 3800。纯函数。 */
    fun budgetMb(totalMemBytes: Long): Int {
        if (totalMemBytes <= 0L) return 3800
        val totalMb = (totalMemBytes / 1_000_000L).toInt()
        val usable = ((totalMb - maxOf(3072, totalMb / 5)) / 100) * 100
        return minOf(10_200, usable).coerceAtLeast(3800)
    }

    /** 上下文：官方默认 16384，范围 1024..16384；≤0 用默认。纯函数。 */
    fun context(requested: Int): Int = if (requested <= 0) 16_384 else requested.coerceIn(1024, 16_384)
}

/** MobiInfer 模型文件夹（魔搭整包）：models/qwen4-les-hexagon.gguf + experts-htp-tiled/manifest.json。纯函数，有单测。 */
object MobiAssets {
    /** 官方默认档（IQ2_NL_G16，纯 NPU）。只在魔搭上。 */
    const val REPO = "fengerhu1/Qwen4-35B-A3B-gguf-hexagon-iq2-nl-g16"

    /** 一档精度：魔搭仓库、档名、下载大小（要下的文件合计，2027-01-02 查魔搭 API）。 */
    data class Tier(val repo: String, val label: String, val quant: String, val bytes: Long)

    /** 官方 Qwen4-35B-A3B 纯 NPU 各档（与其 App 的 HQ2 / Mix23 / HQ3 / HQ4 / HQ5 一致），越往后越准、越大。 */
    val TIERS = listOf(
        Tier(REPO, "HQ2", "IQ2_NL_G16", 23_787_730_365L),
        Tier("fengerhu1/Qwen4-35B-A3B-gguf-hexagon-iq2-iq3-mix12", "Mix23", "IQ2+IQ3", 24_995_685_694L),
        Tier("fengerhu1/Qwen4-35B-A3B-gguf-hexagon-iq3-nl-g16", "HQ3", "IQ3_NL_G16", 27_814_261_962L),
        Tier("fengerhu1/Qwen4-35B-A3B-gguf-hexagon-iq4-nl", "HQ4", "IQ4_NL", 31_840_789_417L),
        Tier("fengerhu1/Qwen4-35B-A3B-gguf-hexagon-iq5-nl-g16", "HQ5", "IQ5_NL_G16", 38_428_023_745L),
    )
    const val GGUF = "models/qwen4-les-hexagon.gguf"
    const val EXPERTS = "experts-htp-tiled"
    const val MANIFEST = "$EXPERTS/manifest.json"
    /** 下载合计约 23.7 GB（主干 13.4 GB + 专家 10 GB + 草稿 0.35 GB）。 */
    const val BYTES = 23_750_000_000L
    /** 运行时常驻：专家按内存预算弹性缓存，16 GB 机默认约 10 GB，可缩到 3.8 GB；内存提示按 8 GB 算。 */
    const val RUN_BYTES = 8_000_000_000L

    /** 仓库根目录一层文件名（含子目录前缀的路径）是否是 MobiInfer 整包。 */
    fun isFileSet(paths: Collection<String>): Boolean = GGUF in paths && MANIFEST in paths

    /** 要下载的文件：主干、专家、DFlashSpine 草稿、SHA256SUMS；旧草稿、视觉投影、说明文件不要。 */
    fun shouldDownload(path: String): Boolean {
        val name = path.substringAfterLast('/')
        if (name.startsWith(".") || name.endsWith(".md", true)) return false
        if (path.startsWith("$EXPERTS/")) return true
        if (path == GGUF || path == "SHA256SUMS") return true
        return path.startsWith("models/") && name.contains("DFlashSpine", true) && name.endsWith(".gguf")
    }

    fun isAssetDir(dir: File): Boolean =
        dir.isDirectory && File(dir, GGUF).isFile && File(dir, MANIFEST).isFile
}
