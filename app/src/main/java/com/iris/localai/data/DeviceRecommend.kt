package com.iris.localai.data

import com.iris.localai.engine.NpuIds

/**
 * 按机型推荐模型 — one chat model for this phone, from its total RAM and chip class, shown at
 * the top of 下载模型 › 推荐 for a new user. Pure (unit-tested by source checks); the app passes
 * ActivityManager.MemoryInfo.totalMem and Build.SOC_MANUFACTURER / SOC_MODEL.
 */
object DeviceRecommend {
    enum class Chip { FLAGSHIP, MID, ENTRY, UNKNOWN }
    enum class Vendor { QUALCOMM, MEDIATEK, OTHER }

    private const val GIB = 1024L * 1024 * 1024

    fun vendor(manufacturer: String?, soc: String?): Vendor {
        val m = manufacturer.orEmpty().lowercase()
        val s = NpuIds.aliasOf(soc) ?: soc.orEmpty().lowercase()
        return when {
            "qualcomm" in m || "qti" in m || s.startsWith("sm") || s.startsWith("sdm") -> Vendor.QUALCOMM
            "mediatek" in m || s.startsWith("mt") -> Vendor.MEDIATEK
            else -> Vendor.OTHER
        }
    }

    /** Chip class from Build.SOC_MODEL ("SM8750", "MT6991"…); UNKNOWN when it says nothing useful. */
    fun chip(manufacturer: String?, soc: String?): Chip {
        // 平板版 / 变体型号（MT8799 = 天玑 9400+）先换成手机版型号再分级（3.1.3：带后缀的 MT8799Z 也认）
        val s = NpuIds.aliasOf(soc) ?: soc.orEmpty().lowercase().trim()
        val num = Regex("\\d{3,4}").find(s)?.value?.toIntOrNull()
        return when (vendor(manufacturer, soc)) {
            Vendor.QUALCOMM -> when {
                num == null -> Chip.UNKNOWN
                s.startsWith("sm8") && num >= 8450 -> Chip.FLAGSHIP   // 骁龙 8 Gen 1 及以后
                s.startsWith("sm8") || s.startsWith("sm7") -> Chip.MID
                else -> Chip.ENTRY
            }
            Vendor.MEDIATEK -> when {
                num == null -> Chip.UNKNOWN
                num in setOf(6983, 6985, 6989, 6991, 6993) -> Chip.FLAGSHIP // 天玑 9000 / 9200 / 9300 / 9400 / 9500
                num in 6877..6899 -> Chip.MID                            // 天玑 1080–8400
                else -> Chip.ENTRY
            }
            Vendor.OTHER -> when {
                s.startsWith("tensor") || s.startsWith("gs") || s.startsWith("zuma") || s.startsWith("s5e99") -> Chip.FLAGSHIP
                else -> Chip.UNKNOWN
            }
        }
    }

    /** Box size of the RAM (totalMem is a bit below it: a 12 GB phone reports ~11.2 GiB). */
    fun ramGb(totalBytes: Long): Int {
        if (totalBytes <= 0) return 0
        val gib = totalBytes.toDouble() / GIB
        return listOf(2, 3, 4, 6, 8, 12, 16, 24, 32).firstOrNull { it >= gib } ?: kotlin.math.ceil(gib).toInt()
    }

    /** 4.0.0 Beta2（RJ 12-21）：默认推荐 Spark X2.6 1.7B（Q4_0，约 1 GB，哪台都能跑）+ Gemma 4 E2B（官方 LiteRT）。 */
    const val SPARK_ID = "bartowski/Spark-X2.6-1.7B-GGUF#Q4_0"
    const val GEMMA_ID = "litert-community/gemma-4-E2B-it-litert-lm"
    /** Gemma 4 E2B LiteRT 运行约 3 GB，总内存不到这么多就只推荐 Spark。 */
    const val GEMMA_MIN_GIB = 5.0

    /** Catalog id of the recommended chat model; null when RAM is unknown. 「开始」按钮下的就是它。 */
    @Suppress("UNUSED_PARAMETER")
    fun pickId(totalBytes: Long, chip: Chip): String? = if (totalBytes <= 0) null else SPARK_ID

    /** 3.4.2：能流畅跑的运行内存上限（总内存的一部分，按芯片档位：旗舰 40%、中端 / 未知 30%、入门 20%）。 */
    fun budgetBytes(totalBytes: Long, chip: Chip): Long {
        val pct = when (chip) { Chip.FLAGSHIP -> 40; Chip.MID, Chip.UNKNOWN -> 30; Chip.ENTRY -> 20 }
        return totalBytes / 100 * pct
    }

    /** 3.4.2：「适合你的手机」——运行所需在 [budgetBytes] 内，且不小于它的 1/5（太小的模型不标）。 */
    fun suits(runBytes: Long, totalBytes: Long, chip: Chip): Boolean {
        if (runBytes <= 0 || totalBytes <= 0) return false
        val b = budgetBytes(totalBytes, chip)
        return runBytes <= b && runBytes >= b / 5
    }

    fun pick(totalBytes: Long, chip: Chip): RecommendedCatalog.Item? = pickId(totalBytes, chip)?.let(RecommendedCatalog::byId)

    /** 额外推荐（排在 [pickId] 后）：内存够就加 Gemma 4 E2B（官方 LiteRT）。入门芯片也推荐（E2B 很轻）。 */
    @Suppress("UNUSED_PARAMETER")
    fun extraIds(totalBytes: Long, chip: Chip): List<String> =
        if (totalBytes > 0 && totalBytes.toDouble() / GIB >= GEMMA_MIN_GIB) listOf(GEMMA_ID) else emptyList()

    fun extras(totalBytes: Long, chip: Chip): List<RecommendedCatalog.Item> = extraIds(totalBytes, chip).mapNotNull(RecommendedCatalog::byId)
}
