package com.iris.localai.data

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.edge0.Edge0Assets
import com.iris.localai.knowledge.KbEmbedModels
import com.iris.localai.translate.TranslatePack
import com.iris.localai.voice.VoiceKind
import com.iris.localai.voice.VoicePack

/**
 * C: the 「推荐」 tab of 下载模型 — one list, grouped into 对话 / 特色模型 / 生图 / 语音, each
 * entry a plain-Chinese card (name, one-line purpose, size, engine) with the details (files, quant,
 * licence, repo) behind its detail sheet. Replaces the 2.2.12 grouped list in MnnHub. Pure (unit-tested).
 * Chat repo ids checked on the HF API 2026-11-01; ccore/Qwen3.5-4B-3D-Coder files/sizes/licence on 2026-11-03.
 */
object RecommendedCatalog {
    enum class Section(val title: String) { CHAT(I18n.s(R.string.chat_859362)), FEATURED(I18n.s(R.string.data_6284d9)), IMAGE(I18n.s(R.string.chat_19a9bc)), SPEECH(I18n.s(R.string.settings_48df35)), TRANSLATE(I18n.s(R.string.chat_8b3607)), EMBED(I18n.s(R.string.kb251_embed_section)) }
    enum class Engine(val label: String) { GGUF("GGUF"), MNN("MNN"), LITERT("LiteRT"), NPU("NPU"), ONNX("ONNX"), BERGAMOT("Bergamot"), EDGE0("Edge0") }

    sealed interface Kind {
        /** Whole-repo download through MnnHub.start (MNN folder / LiteRT file / Q4 GGUF picked automatically); 2.4.4: [file] = that one file instead. */
        data class Hub(val repoId: String, val file: String? = null) : Kind
        /** One known GGUF file (+ optional vision projector) through MnnHub.startGguf. */
        data class Gguf(
            val repoId: String, val file: String, val size: Long, val mmproj: String? = null, val mmprojSize: Long = 0, val localName: String? = null,
            /** 投影文件所在的另一个 HF 仓库（null = 与模型同仓库）。 */
            val mmprojRepo: String? = null,
            /** 3.2.5 vc340：主文件的 sha256（小写 hex）；给出时下载完校验，不符不入模型列表。 */
            val sha256: String? = null,
        ) : Kind {
            /** name on disk ([localName] renames a file like "Qwen3.5-4B.Q4_K_M.gguf" that would read as the base model). */
            val localFile: String get() = localName ?: file
            /** 下载用的投影路径（跨仓库时带 [GgufSearch.crossRepoPath] 前缀）。 */
            val mmprojPath: String? get() = mmproj?.let { f -> mmprojRepo?.let { GgufSearch.crossRepoPath(it, f) } ?: f }
        }
        /** A 生图 model (ImageGenDownloader). */
        data class Image(val modelId: String) : Kind
        /** A voice pack (VoiceModelStore); size comes from its bundled manifest. */
        data class Voice(val packId: String) : Kind
        /** an offline translation pack (TranslatePackStore). */
        data class Translate(val packId: String) : Kind
    }

    data class Item(
        val id: String,
        val section: Section,
        val name: String,
        /** One line, plain Chinese. */
        val purpose: String,
        /** Approximate download size (0 = read at runtime, voice packs). */
        val sizeBytes: Long,
        val engine: Engine,
        val kind: Kind,
        /** Shown in the first, folded view of its section. */
        val top: Boolean = false,
        val quant: String? = null,
        val licence: String? = null,
        /** Tap to try after loading (特色模型). */
        val demoPrompt: String? = null,
        /** listed only on this chip (base id like "mt6991"); an NPU build runs nowhere else. */
        val onlySoc: String? = null,
        /** 3.3.3：同一张卡里的切换标签（null = 用引擎名）。 */
        val variant: String? = null,
    ) {
        /** Repo the MnnHub state names while this downloads (null for 生图 / 语音). */
        val repoId: String? get() = when (kind) { is Kind.Hub -> kind.repoId; is Kind.Gguf -> kind.repoId; else -> null }
    }

    private const val GB = 1_000_000_000L
    private fun gb(v: Double) = (v * GB).toLong()
    private const val OPUS = "-Claude-4.6-Opus-Reasoning-Distilled-MNN"
    private const val APACHE = "Apache-2.0"

    private fun mnn(name: String, repo: String, purpose: String, size: Double, top: Boolean = false, licence: String? = APACHE) =
        Item("taobao-mnn/$repo", Section.CHAT, name, purpose, gb(size), Engine.MNN, Kind.Hub("taobao-mnn/$repo"), top, licence = licence)
    private fun litert(name: String, repo: String, purpose: String, size: Double, top: Boolean = false) =
        Item("litert-community/$repo", Section.CHAT, name, purpose, gb(size), Engine.LITERT, Kind.Hub("litert-community/$repo"), top)
    private fun spark(name: String, repo: String, purpose: String, size: Double, top: Boolean = false) =
        Item("XHToken/$repo", Section.CHAT, name, purpose, gb(size), Engine.GGUF, Kind.Hub("XHToken/$repo"), top, quant = "Q4_K_M")

    /**
     * GGUF twin of an MNN entry (llama.cpp: CPU / GPU / Hexagon), one Q4_K_M file + optional vision projector.
     * Files and sizes from the HF tree API 2026-11-06 (lmstudio-community = Qwen's official weights; Jackrong = author of the Opus distills).
     */
    private fun gguf(
        name: String, repo: String, file: String, size: Long, purpose: String,
        mmproj: String? = null, mmprojSize: Long = 0, localName: String? = null, licence: String? = APACHE,
    ) = Item(repo, Section.CHAT, name, purpose, size, Engine.GGUF, Kind.Gguf(repo, file, size, mmproj, mmprojSize, localName), quant = "Q4_K_M", licence = licence)
    private fun lms35(size: String, bytes: Long, proj: Long, purpose: String) = gguf(
        "Qwen3.5 $size", "lmstudio-community/Qwen3.5-$size-GGUF", "Qwen3.5-$size-Q4_K_M.gguf", bytes, purpose,
        "mmproj-Qwen3.5-$size-BF16.gguf", proj,
    )
    private fun lms3(size: String, bytes: Long, purpose: String) =
        gguf("Qwen3 $size", "lmstudio-community/Qwen3-$size-GGUF", "Qwen3-$size-Q4_K_M.gguf", bytes, purpose)
    private const val OPUS_GGUF = "-Claude-4.6-Opus-Reasoning-Distilled-GGUF"
    private fun opus(name: String, size: String, bytes: Long, proj: String, projBytes: Long, purpose: String) = gguf(
        name, "Jackrong/Qwen3.5-$size$OPUS_GGUF", "Qwen3.5-$size.Q4_K_M.gguf", bytes, purpose, proj, projBytes,
        localName = "Qwen3.5-$size-Claude-4.6-Opus-Reasoning-Distilled-Q4_K_M.gguf",
    )

    /** 3.3.3：卡片上的切换标签（Q4_0 / Q4_K_M / MNN / LiteRT / APEX / LCO）。 */
    private fun Item.v(label: String) = copy(variant = label)

    /** 3.3.3：同一模型的 Q4_0 + Q4_K_M 两个 GGUF（同仓库，id 带 #量化）。 */
    private fun pair(
        name: String, repo: String, stem: String, q40: Long, q4km: Long, purpose: String,
        mmproj: String? = null, mmprojSize: Long = 0, licence: String? = APACHE, top: Boolean = false,
    ): Array<Item> = arrayOf("Q4_0" to q40, "Q4_K_M" to q4km).map { (q, b) ->
        Item("$repo#$q", Section.CHAT, name, purpose, b, Engine.GGUF, Kind.Gguf(repo, "$stem-$q.gguf", b, mmproj, mmprojSize), top, quant = q, licence = licence, variant = q)
    }.toTypedArray()
    private fun qwen35(size: String, q40: Long, q4km: Long, proj: Long, purpose: String) =
        pair("Qwen3.5 $size", "unsloth/Qwen3.5-$size-GGUF", "Qwen3.5-$size", q40, q4km, purpose, "mmproj-BF16.gguf", proj, top = size != "9B")
    private fun qwen3(size: String, q40: Long, q4km: Long, purpose: String) =
        pair("Qwen3 $size", "unsloth/Qwen3-$size-GGUF", "Qwen3-$size", q40, q4km, purpose)
    private fun qwenVl(size: String, q40: Long, q4km: Long, proj: Long) =
        pair("Qwen3-VL $size Thinking", "unsloth/Qwen3-VL-$size-Thinking-GGUF", "Qwen3-VL-$size-Thinking", q40, q4km, I18n.s(R.string.v333_vl_purpose), "mmproj-BF16.gguf", proj)
    private fun gemma4(size: String, q40: Long, q4km: Long, proj: Long, purpose: String): Array<Item> {
        val low = if (size == "12B") "12b" else size
        return pair("Gemma 4 $size", "unsloth/gemma-4-$low-it-GGUF", "gemma-4-$low-it", q40, q4km, purpose, "mmproj-BF16.gguf", proj, licence = null, top = size != "12B")
    }

    /** 3.3.3：卡片排序（切换标签的顺序）。 */
    private val VARIANT_ORDER = listOf("Q4_0", "Q4_K_M", "APEX", "LCO", "MNN", "LiteRT")
    fun variantRank(i: Item): Int = VARIANT_ORDER.indexOf(i.variant).let { if (it < 0) VARIANT_ORDER.size else it }

    /** 3.3.3：下载页显示的分区（特色模型栏关闭；条目仍在 [ITEMS] 里，按 id 打开详情不受影响）。 */
    val SHOWN: List<Section> = Section.entries.filter { it != Section.FEATURED }

    /**
     * 3.3.3：同仓库两个量化（Q4_0 / Q4_K_M）共用一个下载状态（MnnHub 按仓库记）。[lastStarted] = 最近一次从推荐卡开始下载的条目 id；
     * 它属于同仓库另一条时，这一条不算在下载。
     */
    @Volatile var lastStarted: String? = null
    fun ownsHub(item: Item): Boolean {
        val last = lastStarted ?: return true
        if (last == item.id) return true
        // 3.3.4：在线下载（"online:" 前缀）查不到条目：仓库只有这一张卡才认领，同仓库多卡都不认领（由「其他下载」卡显示）。
        val li = ITEMS.firstOrNull { it.id == last } ?: return ITEMS.none { it.repoId == item.repoId && it.id != item.id }
        return li.repoId != item.repoId
    }

    /**
     * Gemma 4 19B-A4B REAP（第三方专家剪枝 MoE，中文未测），mradermacher i1 量化；投影来自非 i1 仓库。
     * 文件名与大小来自 HF tree API 2026-11-12。建议开「专家按需加载」。
     */
    const val REAP_REPO = "mradermacher/gemma-4-19b-a4b-it-REAP-i1-GGUF"
    const val REAP_MMPROJ_REPO = "mradermacher/gemma-4-19b-a4b-it-REAP-GGUF"
    const val REAP_IQ3 = "$REAP_REPO#IQ3_XXS"
    const val REAP_Q4 = "$REAP_REPO#Q4_0"
    private fun reap(id: String, quant: String, bytes: Long) = Item(
        id, Section.CHAT, "Gemma 4 19B REAP（$quant）", I18n.s(R.string.v251_reap_purpose), bytes, Engine.GGUF,
        Kind.Gguf(REAP_REPO, "gemma-4-19b-a4b-it-REAP.i1-$quant.gguf", bytes, "gemma-4-19b-a4b-it-REAP.mmproj-Q8_0.gguf", 806_408_480L, mmprojRepo = REAP_MMPROJ_REPO),
        quant = "i1-$quant", licence = "Gemma",
    )

    /** Edge0-35B 资产目录总大小（转换产物 assets.tsv 合计）。 */
    const val EDGE0_BYTES = 22_000_000_000L
    const val LFM_REPO = "abenzerps/LFM2.5-24B-A2B-Uncensored-GSQ-RCO-GGUF"
    const val NANBEIGE_REPO = "bartowski/Nanbeige_Nanbeige4.2-3B-GGUF"
    const val CODER_REPO = "ccore/Qwen3.5-4B-3D-Coder"
    const val CODER_DEMO = "用 Three.js 写一个单文件 HTML：星空中漂浮着一颗缓慢自转的彩色立方体，周围环绕几个发光小球，" +
        "有柔和灯光和阴影，可以用鼠标或手指拖动旋转视角。直接输出完整代码。"

    /**
     * 3.2.5 vc340：MiniCPM5-15B-A2.5B 只推荐官方 Q3_gud LCO（OpenBMB，minicpm5_moe，160 专家激活 16 + 1 共享，会思考，Apache-2.0）。
     * LCO = 专家按 expert-major 重排进 blk.N.moe_exps_packed.weight 并带训练好的专家预测器（les.moe.*），标准 llama.cpp 读不了，
     * 靠 native-patches/llama-les-lco.patch（omni c4ae744）在 CPU 上按需读专家。HF 与魔搭 OpenBMB 同名仓库同一文件，
     * 6,819,610,624 B，sha256 eaf2ebe8…0e17（魔搭 API 2026-12-05）。
     * vc341：用户 K90 实测普通 Q4 比 LCO 快 → 普通版 Q4_K_M（openbmb，HF 修订 9f0e57b2…，sha256 658e7b69…）与
     * Q3_K_M（bartowski，HF 修订 8af4eab0…，sha256 3ae35f53…，魔搭无副本）恢复；LCO 改名「MiniCPM5 LCO …（实验）」自成系列，排在普通版后面。
     */
    const val MINICPM5_REPO = "openbmb/MiniCPM5-15B-A2.5B-GGUF"
    const val MINICPM5_Q4_BYTES = 9_115_883_936L
    /** vc344：APEX-I-Compact（mudler，imatrix，HF 修订 b958ebf5…，2026-12-06 tree API），RJ 实测体积小速度快，替掉 bartowski Q3_K_M。 */
    const val MINICPM5_APEX_REPO = "mudler/MiniCPM5-15B-A2.5B-APEX-GGUF"
    const val MINICPM5_APEX_FILE = "MiniCPM5-15B-A2.5B-APEX-I-Compact.gguf"
    const val MINICPM5_APEX_BYTES = 7_375_484_160L
    const val MINICPM5_APEX_SHA256 = "ce9b7b52bdbc232a71cc9b58b72d6d05cc70a879d584d624d331bb5162c75b21"
    /** 3.3.3：MiniCPM5 一张卡（Q4_0 / APEX / LCO 切换）。Q4_0 取 bartowski（官方仓库无 Q4_0），魔搭同名同 sha256（2026-12-06）。 */
    const val MINICPM5_NAME = "MiniCPM5 15B-A2.5B"
    const val MINICPM5_Q40_REPO = "bartowski/MiniCPM5-15B-A2.5B-GGUF"
    const val MINICPM5_Q40_BYTES = 8_647_267_616L
    const val MINICPM5_LCO_REPO = "openbmb/MiniCPM5-15B-A2.5B-Q3_gud-LCO-GGUF"
    const val MINICPM5_LCO_NAME = "MiniCPM5 LCO 15B-A2.5B（实验）"
    const val MINICPM5_LCO_FILE = "MiniCPM5-15B-A2_5B-Q3_gud-LCO.gguf"
    const val MINICPM5_LCO_BYTES = 6_819_610_624L
    const val MINICPM5_LCO_SHA256 = "eaf2ebe86871055a18785b2dc2ab57879db6da36bf6d01bf0a5742aef5870e17"

    const val HYMT3_REPO = "Ahmadmardini/Hy-MT3-1.8B-Q4_0-GGUF"
    const val HYMT3_FILE = "Hy-MT3-1.8B-Q4_0.gguf"
    const val HYMT3_BYTES = 1_079_996_704L
    /** 模型卡「中外互译」模板（没有 system prompt）。 */
    const val HYMT3_DEMO = "将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n今天天气真好，我们去公园散步吧。"

    /** base SoC id of this phone ("mt6991"), set once at app start; null in unit tests. */
    @Volatile var deviceSoc: String? = null

    const val GEMMA3_1B = "litert-community/Gemma3-1B-IT"
    /** Issue #6: Google's official MediaTek NPU builds — Dimensity 9300 / 9400 / 9500 only. */
    private fun mtkGemma(soc: String, bytes: Long) = Item(
        "$GEMMA3_1B#$soc", Section.CHAT, "Gemma 3 1B（NPU）", I18n.s(R.string.mtk244_gemma_purpose), bytes, Engine.LITERT,
        Kind.Hub(GEMMA3_1B, "Gemma3-1B-IT_q4_ekv1280_$soc.litertlm"), top = true, licence = "Gemma", onlySoc = soc,
    )

    const val QWEN3_06B = "litert-community/Qwen3-0.6B"
    /**
     * Qwen3-0.6B compiled for the Dimensity 9500 NPU (MT6993; a16w8, 4096-token context, Apache-2.0).
     * Size from the HF tree API 2026-11-07 (1,202,913,280 B; the model card's table says 992 MB) — ModelScope
     * mirror lists the same size. The file carries no Jinja template: LiteRT-LM builds the prompt from the
     * file's own turn markers, so the NPU path needs no template of ours.
     */
    private val mtkQwen3 = Item(
        "$QWEN3_06B#mt6993", Section.CHAT, "Qwen3 0.6B（NPU）", I18n.s(R.string.mtk245_qwen_purpose), 1_202_913_280L, Engine.LITERT,
        Kind.Hub(QWEN3_06B, "Qwen3-0.6B.mediatek.mt6993.litertlm"), top = true, licence = APACHE, onlySoc = "mt6993",
    )

    val ITEMS: List<Item> = listOf(
        // shown first on a matching Dimensity phone, hidden everywhere else (sizes: HF + ModelScope, 2026-11-07).
        mtkGemma("mt6989", 1_032_830_976L),
        mtkGemma("mt6991", 1_033_814_016L),
        mtkGemma("mt6993", 1_020_411_904L),
        mtkQwen3,
        // ---- 对话（3.3.3 RJ 12-06 清单）：每张卡可切 Q4_0 / Q4_K_M / MNN / LiteRT；文件大小 HF tree API + 魔搭同名同 sha256 已核 2026-12-06 ----
        *gemma4("E2B", 3_041_378_400L, 3_106_738_272L, 986_833_728L, I18n.s(R.string.data_73508c)),
        litert("Gemma 4 E2B", "gemma-4-E2B-it-litert-lm", I18n.s(R.string.data_73508c), 2.6, top = true).v("LiteRT"),
        *gemma4("E4B", 4_836_002_944L, 4_977_171_584L, 991_552_320L, I18n.s(R.string.data_5fd1a5)),
        litert("Gemma 4 E4B", "gemma-4-E4B-it-litert-lm", I18n.s(R.string.data_5fd1a5), 3.7, top = true).v("LiteRT"),
        *gemma4("12B", 6_738_475_840L, 7_121_861_440L, 175_115_840L, I18n.s(R.string.data_e0fccf)),
        litert("Gemma 4 12B", "gemma-4-12B-it-litert-lm", I18n.s(R.string.data_e0fccf), 6.9).v("LiteRT"),
        *qwen35("0.8B", 507_154_688L, 532_517_120L, 207_346_528L, I18n.s(R.string.data_2b93b4)),
        mnn("Qwen3.5 0.8B", "Qwen3.5-0.8B-MNN", I18n.s(R.string.data_2b93b4), 0.55, top = true).v("MNN"),
        *qwen35("2B", 1_214_873_856L, 1_280_835_840L, 671_372_992L, I18n.s(R.string.data_63239b)),
        mnn("Qwen3.5 2B", "Qwen3.5-2B-MNN", I18n.s(R.string.data_63239b), 1.4, top = true).v("MNN"),
        *qwen35("4B", 2_583_221_408L, 2_740_937_888L, 675_569_344L, I18n.s(R.string.data_8b23d8)),
        mnn("Qwen3.5 4B", "Qwen3.5-4B-MNN", I18n.s(R.string.data_8b23d8), 2.9, top = true).v("MNN"),
        *qwen35("9B", 5_379_417_312L, 5_680_522_464L, 921_705_024L, I18n.s(R.string.data_7d4f8f)),
        mnn("Qwen3.5 9B", "Qwen3.5-9B-MNN", I18n.s(R.string.data_7d4f8f), 7.274875830).v("MNN"),
        *qwen3("0.6B", 382_156_480L, 396_705_472L, I18n.s(R.string.data_eec245)),
        mnn("Qwen3 0.6B", "Qwen3-0.6B-MNN", I18n.s(R.string.data_eec245), 0.45).v("MNN"),
        *qwen3("1.7B", 1_056_782_912L, 1_107_409_472L, I18n.s(R.string.data_9b89f0)),
        mnn("Qwen3 1.7B", "Qwen3-1.7B-MNN", I18n.s(R.string.data_9b89f0), 1.2).v("MNN"),
        *qwenVl("2B", 1_056_784_544L, 1_107_411_104L, 822_540_960L),
        mnn("Qwen3-VL 2B Thinking", "Qwen3-VL-2B-Thinking-MNN", I18n.s(R.string.v333_vl_purpose), 1.475).v("MNN"),
        *qwenVl("4B", 2_375_774_976L, 2_497_282_816L, 839_326_368L),
        mnn("Qwen3-VL 4B Thinking", "Qwen3-VL-4B-Thinking-MNN", I18n.s(R.string.v333_vl_purpose), 2.958).v("MNN"),
        *qwenVl("8B", 4_787_334_432L, 5_027_786_016L, 1_162_569_280L),
        mnn("Qwen3-VL 8B Thinking", "Qwen3-VL-8B-Thinking-MNN", I18n.s(R.string.v333_vl_purpose), 5.454).v("MNN"),
        *pair("Spark X2.6 1.7B", "bartowski/Spark-X2.6-1.7B-GGUF", "Spark-X2.6-1.7B", 1_038_105_504L, 1_088_465_824L, I18n.s(R.string.data_7c8f8e)),
        *pair("Spark X2.6 4B", "bartowski/Spark-X2.6-4B-GGUF", "Spark-X2.6-4B", 2_412_137_088L, 2_621_104_768L, I18n.s(R.string.data_aca2d5), top = true),
        // 南北阁 Nanbeige4.2 3B（循环 Transformer：22 层跑两遍，比同尺寸慢）；bartowski imatrix。
        *pair("Nanbeige 4.2 3B", NANBEIGE_REPO, "Nanbeige_Nanbeige4.2-3B", 2_540_524_704L, 2_684_023_968L, I18n.s(R.string.v255_nanbeige_purpose)),
        // MoE：MiniCPM5 一张卡（Q4_0 bartowski / APEX-I-Compact / 官方 LCO），Edge0-35B 一张卡。
        Item(
            "$MINICPM5_Q40_REPO#Q4_0", Section.CHAT, MINICPM5_NAME, I18n.s(R.string.b325_minicpm5_purpose),
            MINICPM5_Q40_BYTES, Engine.GGUF, Kind.Gguf(MINICPM5_Q40_REPO, "MiniCPM5-15B-A2.5B-Q4_0.gguf", MINICPM5_Q40_BYTES),
            quant = "Q4_0", licence = APACHE, variant = "Q4_0",
        ),
        Item(
            MINICPM5_APEX_REPO, Section.CHAT, MINICPM5_NAME, I18n.s(R.string.b325_minicpm5_purpose),
            MINICPM5_APEX_BYTES, Engine.GGUF, Kind.Gguf(MINICPM5_APEX_REPO, MINICPM5_APEX_FILE, MINICPM5_APEX_BYTES, sha256 = MINICPM5_APEX_SHA256),
            quant = "APEX-I-Compact", licence = APACHE, variant = "APEX",
        ),
        Item(
            MINICPM5_LCO_REPO, Section.CHAT, MINICPM5_NAME, I18n.s(R.string.b325_minicpm5_purpose),
            MINICPM5_LCO_BYTES, Engine.GGUF, Kind.Gguf(MINICPM5_LCO_REPO, MINICPM5_LCO_FILE, MINICPM5_LCO_BYTES, sha256 = MINICPM5_LCO_SHA256),
            quant = "Q3_gud LCO", licence = APACHE, variant = "LCO",
        ),
        // 实验: Edge0-35B（Qwen3.6-35B-A3B 底座 + LoRA + prerouter，SSD 流式专家，仅 CPU / i8mm）。
        Item(
            Edge0Assets.REPO, Section.CHAT, "Edge0-35B（实验）", I18n.s(R.string.e265_purpose),
            EDGE0_BYTES, Engine.EDGE0, Kind.Hub(Edge0Assets.REPO), quant = "int4", licence = APACHE,
        ),
        // ---- 特色模型 ----
        Item(
            CODER_REPO, Section.FEATURED, "Qwen3.5 4B 3D Coder", I18n.s(R.string.data_c2d28e),
            2_708_804_096L, Engine.GGUF,
            Kind.Gguf(CODER_REPO, "Qwen3.5-4B-3D-Coder-Q4_K_M.gguf", 2_708_804_096L, "mmproj-Qwen3.5-4B-BF16.gguf", 675_568_768L),
            top = true, quant = "Q4_K_M", licence = APACHE, demoPrompt = CODER_DEMO,
        ),
        // 3.1.3：腾讯混元翻译 Hy-MT3-1.8B（2026-11-24 开源，hunyuan-dense）。许可：Apache-2.0（tencent/Hy-MT3-1.8B-GGUF 的
        // LICENSE.txt：「licensed under Apache-2.0 … does not impose any additional restrictions」，不是混元社区许可，无地区限制）。
        // 官方 GGUF 只有 Q4_K_M / Q8_0；Q4_0 取 Ahmadmardini/Hy-MT3-1.8B-Q4_0-GGUF（非官方：由官方 Q8_0 + imatrix 重量化，
        // EOS = 官方 120020）。mradermacher 的转换 EOS 被写成「$」，不用。文件名 / 大小来自 HF tree API 2026-11-29，
        // sha256 dbb41f6e60c5577bfb0989494bf303e095d95050b7d0027d0f90dbde4c823e5e。翻译提示词 / 采样走 translate/HyMt（与模型卡一致）。
        Item(
            HYMT3_REPO, Section.FEATURED, "Hy-MT3 1.8B", I18n.s(R.string.v313_hymt_purpose),
            HYMT3_BYTES, Engine.GGUF, Kind.Gguf(HYMT3_REPO, HYMT3_FILE, HYMT3_BYTES),
            quant = "Q4_0", licence = APACHE, demoPrompt = HYMT3_DEMO,
        ),
        // Bonsai 2 (PrismML, Qwen3.5 ternary): only the upstream Q2_0 files (PQ2_0 / PTQ1_0 need PrismML's fork).
        // HF prism-ml/Ternary-Bonsai-2-{2B,4B}-gguf checked 2026-11-04 (sizes from the tree API). 测试: CPU / OpenCL only, text only.
        Item(
            "prism-ml/Ternary-Bonsai-2-2B-gguf", Section.FEATURED, I18n.s(R.string.data232_bonsai, "2B"), I18n.s(R.string.data232_bonsai_purpose),
            546_689_504L, Engine.GGUF, Kind.Gguf("prism-ml/Ternary-Bonsai-2-2B-gguf", "Ternary-Bonsai-2-2B-Q2_0.gguf", 546_689_504L),
            quant = "Q2_0", licence = APACHE,
        ),
        Item(
            "prism-ml/Ternary-Bonsai-2-4B-gguf", Section.FEATURED, I18n.s(R.string.data232_bonsai, "4B"), I18n.s(R.string.data232_bonsai_purpose),
            1_212_103_520L, Engine.GGUF, Kind.Gguf("prism-ml/Ternary-Bonsai-2-4B-gguf", "Ternary-Bonsai-2-4B-Q2_0.gguf", 1_212_103_520L),
            quant = "Q2_0", licence = APACHE,
        ),
        // 9B, upstream Q2_0 only (2,556,640,128 B, HF tree 2026-11-06); PQ2_0 / PTQ1_0 / MTP / DFlash need PrismML's fork.
        Item(
            "prism-ml/Ternary-Bonsai-2-9B-gguf", Section.FEATURED, I18n.s(R.string.data232_bonsai, "9B"), I18n.s(R.string.data232_bonsai_purpose),
            2_556_640_128L, Engine.GGUF, Kind.Gguf("prism-ml/Ternary-Bonsai-2-9B-gguf", "Ternary-Bonsai-2-9B-Q2_0.gguf", 2_556_640_128L),
            quant = "Q2_0", licence = APACHE,
        ),
        // ---- 生图 ----
        Item("sd15-qnn", Section.IMAGE, "Stable Diffusion 1.5", I18n.s(R.string.data_9026cb), 709_785_222L, Engine.NPU, Kind.Image("sd15-qnn"), top = true),
    ) + voiceItems() + translateItems() + KbEmbedModels.catalogItems() // 知识库嵌入模型

    /** 语音: every downloadable voice pack (识别 / 朗读), same order as the 语音 page. */
    private fun voiceItems(): List<Item> = VoicePack.entries.map { p ->
        val kind = when (p.kind) {
            VoiceKind.ASR -> I18n.s(R.string.data_7c306e)
            VoiceKind.TTS -> I18n.s(R.string.chat_f9ab1f)
        }
        Item(
            "voice:" + p.id, Section.SPEECH, p.title, "$kind · ${p.blurb}", 0L, Engine.ONNX, Kind.Voice(p.id),
            top = p == VoicePack.ASR_SENSEVOICE || p == VoicePack.TTS_KOKORO,
        )
    }

    /** 翻译: the offline Bergamot packs (one per direction), same as 设置 › 语音与翻译. */
    private fun translateItems(): List<Item> = TranslatePack.entries.map { p ->
        Item("translate:" + p.id, Section.TRANSLATE, I18n.s(R.string.data_8df05e, p.title), I18n.s(R.string.data_4b65d4, p.blurb), p.totalBytes, Engine.BERGAMOT, Kind.Translate(p.id), top = true, licence = "MPL-2.0")
    }

    /**
     * model sections (对话 / 特色 / 生图) sort by series name → download size ([ModelSort]); 语音 / 翻译 /
     * 嵌入 keep their own order (grouped by kind, same as their settings pages).
     */
    fun section(s: Section): List<Item> {
        val list = ITEMS.filter { it.section == s && (it.onlySoc == null || it.onlySoc == deviceSoc) }
        return if (s in SORTED) ModelSort.sort(list, { it.name }, { it.sizeBytes }) else list
    }
    private val SORTED = setOf(Section.CHAT, Section.FEATURED, Section.IMAGE)
    val SERIES_TITLED = SORTED

    /**
     * memory the model needs while running, for the 「内存可能不够」 hint. Equals the download size,
     * except Edge0-35B: its experts stream from storage per token (only the dense trunk + router + a small
     * expert cache stay resident), so the author's figure is ~3 GB of RAM for the 21.95 GB asset folder
     * (Edge0 README, not measured on our devices). Only Edge0 is special-cased.
     */
    fun runBytes(item: Item): Long = if (item.engine == Engine.EDGE0) EDGE0_RUN_BYTES else item.sizeBytes
    const val EDGE0_RUN_BYTES = 3_000_000_000L
    fun byId(id: String): Item? = ITEMS.firstOrNull { it.id == id }
    fun byRepo(repoId: String): Item? = ITEMS.firstOrNull { it.repoId == repoId }

    /** Items shown for [s]: the top ones unless [expanded] (a section with ≤ 1 hidden item shows all). */
    fun visible(s: Section, expanded: Boolean): List<Item> {
        val all = section(s)
        val top = all.filter { it.top }
        return if (expanded || all.size - top.size <= 1) all else top
    }

    /**
     * Whether a local model file / folder [localName] is this repo's download. MNN folders are named
     * after the repo; single files (GGUF / LiteRT) start with the repo's stem followed by a quant tag
     * or end there. "Qwen3.5-4B" never matches "Qwen3.5-4B-Claude-…".
     */
    fun matchesLocal(repoId: String, localName: String): Boolean {
        fun norm(s: String) = s.lowercase().removeSuffix(".gguf").removeSuffix(".litertlm")
        val local = norm(localName)
        val repo = repoId.substringAfter('/').lowercase()
        if (local == repo) return true
        val stem = repo.removeSuffix("-gguf").removeSuffix("-mnn").removeSuffix("-litert-lm")
        if (local == stem) return true
        // an MNN download is a folder named after the repo — never its GGUF twin "Qwen3.5-4B-Q4_K_M.gguf"
        if (repo.endsWith("-mnn")) return false
        return Regex("^" + Regex.escape(stem) + "[-._](i?q\\d|f16|bf16|f32)").containsMatchIn(local)
    }

    /** One short Chinese reason out of a (possibly multi-source, multi-line) download error. */
    fun shortReason(error: String?): String {
        val e = error?.trim().orEmpty()
        if (e.isEmpty()) return I18n.s(R.string.data_65e200)
        if (e == MnnHub.GATED || I18n.s(R.string.data_10091e) in e) return I18n.s(R.string.data_0834a0)
        var line = e.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return I18n.s(R.string.data_65e200)
        val head = line.substringBefore('：', "")
        val labels = DownloadSource.CONCRETE.map { it.label } + listOf(I18n.s(R.string.data_662005), "hf-mirror", "HuggingFace", "Hugging Face")
        if (head.isNotEmpty() && head.length <= 24 && labels.any { head.contains(it, ignoreCase = true) }) line = line.substringAfter('：').trim()
        if (line.isEmpty()) return I18n.s(R.string.data_65e200)
        return if (line.length > 120) line.take(119) + "…" else line
    }
}

/** C: what one recommended card shows (computed from the download states; pure). */
sealed interface RecStatus {
    data object Idle : RecStatus
    /** Another model is downloading (one at a time). */
    data object Blocked : RecStatus
    data class Downloading(val done: Long, val total: Long, val source: String = "", val notice: String? = null, val pausable: Boolean = true) : RecStatus {
        val fraction: Float? get() = if (total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
    }
    data class Paused(val done: Long, val total: Long) : RecStatus
    data class Failed(val reason: String) : RecStatus
    /** On disk; [loaded] = the chat model in use (or the active voice pack). */
    data class Installed(val loaded: Boolean = false) : RecStatus

    companion object {
        /** Status of a Hub / GGUF entry from the MnnHub state and whether it is already on disk. */
        fun forHub(repoId: String, hub: MnnHub.State, installed: Boolean, loaded: Boolean): RecStatus = when {
            hub.repoId == repoId && hub.active -> Downloading(hub.doneBytes, hub.totalBytes, hub.source, hub.notice)
            hub.repoId == repoId && hub.paused -> Paused(hub.doneBytes, hub.totalBytes)
            hub.repoId == repoId && hub.error != null -> Failed(RecommendedCatalog.shortReason(hub.error))
            installed -> Installed(loaded)
            hub.active || hub.paused -> Blocked // 3.3.4：别的下载暂停中也占着 MnnHub，不能再开新的。
            else -> Idle
        }

        /** 「下载」 / 「42%」 / 「继续」 / 「换源重试」 / 「加载」 / 「使用中」. */
        fun primaryLabel(s: RecStatus, section: RecommendedCatalog.Section): String = when (s) {
            Idle, Blocked -> I18n.s(R.string.settings_f26ef9)
            is Downloading -> s.fraction?.let { "${(it * 100).toInt()}%" } ?: I18n.s(R.string.settings_2d455c)
            is Paused -> I18n.s(R.string.models_27ca56)
            is Failed -> I18n.s(R.string.models_3b7da7)
            is Installed -> when (section) {
                RecommendedCatalog.Section.CHAT, RecommendedCatalog.Section.FEATURED -> if (s.loaded) I18n.s(R.string.data_4d419c) else I18n.s(R.string.models_4793ea)
                RecommendedCatalog.Section.SPEECH -> if (s.loaded) I18n.s(R.string.data_4d419c) else I18n.s(R.string.data_ecff77)
                RecommendedCatalog.Section.IMAGE, RecommendedCatalog.Section.TRANSLATE, RecommendedCatalog.Section.EMBED -> I18n.s(R.string.imagegen_9719fe)
            }
        }
    }
}
