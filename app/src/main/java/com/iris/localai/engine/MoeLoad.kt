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

    fun active(setting: Boolean?, info: GgufQuant.Info?, plainLevel: MemoryPreflight.Level): Boolean =
        active(setting, info, fits = plainLevel == MemoryPreflight.Level.OK)

    /** [fits] = 整模型能常驻（[MemoryPreflight.fitsResident]）。 */
    fun active(setting: Boolean?, info: GgufQuant.Info?, fits: Boolean): Boolean =
        info?.moe == true && (setting ?: !fits)

    fun expertUsed(setting: Int, info: GgufQuant.Info?): Int {
        if (info?.moe != true || setting <= 0) return 0
        return setting.coerceIn(1, minOf(MAX_EXPERTS_UI, info.expertCount))
    }

    /** LES 只支持 qwen35moe（MiniCPM-V 4.7 / Qwen3.5 MoE 架构）。 */
    const val LES_ARCH = "qwen35moe"

    fun lesSupported(info: GgufQuant.Info?): Boolean = info?.moe == true && info.arch == LES_ARCH

    /**
     * LES 设置 null = 自动：专家按需加载生效时开；true/false = 用户指定（架构不符一律不开）。
     * 自动时后端是 GPU 就不开（LES 只走 CPU，会让 GPU 失效）；用户手动打开仍照开。
     */
    fun lesActive(setting: Boolean?, info: GgufQuant.Info?, moeActive: Boolean, gpu: Boolean = false): Boolean =
        lesSupported(info) && (setting ?: (moeActive && !gpu))

    /** 非专家张量字节（总张量未知时用文件大小近似）。 */
    fun nonExpertBytes(info: GgufQuant.Info, fileBytes: Long): Long =
        ((if (info.tensorBytes > 0) info.tensorBytes else fileBytes) - info.expsBytes).coerceAtLeast(0)
}
