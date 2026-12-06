package com.iris.localai.engine

import com.iris.localai.engine.load.*
import com.iris.localai.engine.resources.*

/**
 * MoE 专家按需加载（专家张量留 CPU / mmap 按需读盘）与激活专家数的决策，纯函数便于测试。
 *  - 设置 null = 自动：模型是 MoE 且整模型放不下内存时开启；true/false = 用户指定（非 MoE 一律不开）。
 *    2.5.2：原先只在 SHORT 开，TIGHT 时会直接 OOM → 改为「不是 OK 就开」。
 *    3.2.5：「放得下」改由 [MemoryPreflight.fitsResident] 判定（KV 按 GGUF 头真实算、权重只算一份、参考总内存）。
 *    原先 KV 按文件大小估（MiniCPM5-15B-A2.5B 8k 估 1.9 GB，实际 0.23 GB）、GPU 再加一份权重，
 *    16 GB 手机上 9.1 GB 的模型也被判 TIGHT → 专家整文件 MADV_RANDOM 按 4 KB 从闪存读，1 tok/s。
 *  - 激活专家数 0 = 模型默认；>0 时 clamp 到 [1, min(32, expert_count)]，非 MoE 返回 0。
 */
object MoeLoad {
    const val MAX_EXPERTS_UI = 32
    /** 3.3.3（RJ 12-06）：专家按需加载默认开；激活专家数默认 8（模型自带少于 8 时用模型的）。 */
    const val DEFAULT_ON = true
    const val DEFAULT_EXPERTS = 8
    /** 设置为 0（默认）时实际用的激活专家数；0 = 用模型自带值。 */
    fun defaultExperts(info: GgufQuant.Info): Int = if (info.expertUsed > DEFAULT_EXPERTS) DEFAULT_EXPERTS else 0

    fun active(setting: Boolean?, info: GgufQuant.Info?, plainLevel: MemoryPreflight.Level): Boolean =
        active(setting, info, fits = plainLevel == MemoryPreflight.Level.OK)

    /** [fits] = 整模型能常驻（[MemoryPreflight.fitsResident]）。 */
    fun active(setting: Boolean?, info: GgufQuant.Info?, fits: Boolean): Boolean =
        info?.moe == true && (setting ?: !fits)

    fun expertUsed(setting: Int, info: GgufQuant.Info?): Int {
        if (info?.moe != true) return 0
        if (setting <= 0) return defaultExperts(info).coerceAtMost(maxExperts(info))
        return setting.coerceIn(1, maxExperts(info))
    }

    /**
     * 激活专家数上限。普通 MoE：min(32, 专家数)；vc341 LCO：模型自带的 top-k（文件布局按它校验，
     * 原生在上下文上用 llama_set_n_expert_used 调小，只能 1..模型值）。
     */
    fun maxExperts(info: GgufQuant.Info): Int =
        (if (lco(info) && info.expertUsed > 0) minOf(MAX_EXPERTS_UI, info.expertUsed) else minOf(MAX_EXPERTS_UI, info.expertCount)).coerceAtLeast(1)

    /** LES 原地 manifest 路径：qwen35moe（MiniCPM-V 4.7 / Qwen3.5 MoE 架构）。 */
    const val LES_ARCH = "qwen35moe"
    /** 3.2.5 vc340：MiniCPM5 MoE；只有 LCO 文件（GGUF 头有 `les.moe.layout`）才走专家流式。 */
    const val LCO_ARCH = "minicpm5_moe"

    /**
     * LES 能力：NONE = 不适用；MANIFEST = qwen35moe 普通 GGUF（原地 manifest）；
     * LCO = MiniCPM5 LCO 单文件（专家 packed，CPU / llama.cpp 专用）。按 GGUF 头判断，不看文件名。
     */
    enum class LesKind { NONE, MANIFEST, LCO }

    fun lesKind(info: GgufQuant.Info?): LesKind = when {
        info == null || !info.moe -> LesKind.NONE
        info.arch == LES_ARCH -> LesKind.MANIFEST
        info.arch == LCO_ARCH && info.lesPacked -> LesKind.LCO
        else -> LesKind.NONE
    }

    /** MiniCPM5 LCO：只走 CPU / llama.cpp（不试 NPU / GPU）、不开 MTP、不用系统提示 KV 落盘。 */
    fun lco(info: GgufQuant.Info?): Boolean = lesKind(info) == LesKind.LCO

    fun lesSupported(info: GgufQuant.Info?): Boolean = lesKind(info) != LesKind.NONE

    /**
     * LES 设置 null = 自动：专家按需加载生效时开；true/false = 用户指定（架构不符一律不开）。
     * 自动时后端是 GPU 就不开（LES 只走 CPU，会让 GPU 失效）；用户手动打开仍照开。
     * vc341 LCO 自动 = [moeActive]（= 整模型放不下，按总内存 60% 规则）才流式；放得下时整文件映射 + 专家 WILLNEED / 预读，
     * 与普通 GGUF 的中间模式一致（vc340 自动 = 一直开，K90 上比普通 Q4 中间模式慢）。
     */
    fun lesActive(setting: Boolean?, info: GgufQuant.Info?, moeActive: Boolean, gpu: Boolean = false): Boolean = when (lesKind(info)) {
        LesKind.NONE -> false
        LesKind.LCO -> setting ?: moeActive
        LesKind.MANIFEST -> setting ?: (moeActive && !gpu)
    }

    /** LCO 的专家 carrier 层数（读不到时按 1 层算，偏保守）。 */
    private fun lcoLayers(info: GgufQuant.Info): Int = info.lesLayers.takeIf { it > 0 } ?: 1

    /**
     * LCO + LES 的内存需求：常驻权重（非专家）+ 一层全部专家的预取槽位 + top-k 解码槽位（每槽含所有层）
     * + KV + [extraBytes]（投影等）+ 运行开销 700 MB（与原生 lco_window_slots 同口径；跨 token 缓存窗口按剩余内存另算，不计入）。
     * 不是文件大小，也不是固定 3 GB。
     */
    fun lcoNeed(info: GgufQuant.Info, fileBytes: Long, extraBytes: Long, contextLength: Int, topK: Int = info.expertUsed): Long {
        val resident = nonExpertBytes(info, fileBytes)
        val exps = info.expsBytes.coerceAtLeast(0)
        val perExpert = if (info.expertCount > 0) exps / info.expertCount else 0L          // 一个专家，所有层
        val bank = if (info.expertCount > 0) exps / lcoLayers(info) else 0L                 // 一层的全部专家
        val slots = perExpert * topK.coerceAtLeast(1)
        val kv = (if (info.kvBytesPerToken > 0) info.kvBytesPerToken else 30L * 1024) * contextLength.coerceAtLeast(512)
        return resident + bank + slots + kv + extraBytes + 700L * 1024 * 1024
    }

    /** 非专家张量字节（总张量未知时用文件大小近似）。 */
    fun nonExpertBytes(info: GgufQuant.Info, fileBytes: Long): Long =
        ((if (info.tensorBytes > 0) info.tensorBytes else fileBytes) - info.expsBytes).coerceAtLeast(0)
}
