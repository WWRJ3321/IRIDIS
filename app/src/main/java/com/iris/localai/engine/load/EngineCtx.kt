package com.iris.localai.engine.load

import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.Backend

/**
 * 3.4.5（C-02 / C-03）：各引擎实际用的上下文。内存预检、MemoryGuard 缩短、对话页上下文面板都按它算，
 * 不按设置值（设置最大 512K，MNN 实际最多 32768；QAIRT / LiteRT NPU 的上下文是编译时固定的）。Pure.
 */
object EngineCtx {
    const val MNN_MIN = 512
    const val MNN_MAX = 32768
    /** GenieX llama_cpp（GGUF 走 NPU）的上限。 */
    const val GENIEX_GGUF_MAX = 131072
    const val GENIEX_GGUF_MIN = 512
    /** Edge0 预填块默认 4096，上下文低于它会加载失败（I-024）。 */
    const val EDGE0_MIN = 4096
    /** 上下文固定在包里的 NPU 模型（QAIRT、LiteRT NPU），加载前读不到，按这个估内存。 */
    const val NPU_FIXED_ESTIMATE = 4096

    /** 上下文是否编在模型包里（设置值不生效）。 */
    fun fixed(format: ModelFormat, backend: Backend): Boolean =
        format == ModelFormat.QAIRT || (format == ModelFormat.LITERT && backend == Backend.NPU)

    /** 引擎这次加载实际会用的上下文（固定的按 [NPU_FIXED_ESTIMATE] 估）。 */
    fun effective(format: ModelFormat, backend: Backend, requested: Int): Int = when {
        requested <= 0 -> requested
        fixed(format, backend) -> NPU_FIXED_ESTIMATE
        format == ModelFormat.MNN -> requested.coerceIn(MNN_MIN, MNN_MAX)
        format == ModelFormat.GGUF && backend == Backend.NPU -> requested.coerceIn(GENIEX_GGUF_MIN, GENIEX_GGUF_MAX)
        format == ModelFormat.EDGE0 -> maxOf(requested, EDGE0_MIN)
        else -> requested
    }

    /**
     * 内存不够时能不能缩短这次的上下文：只有 GGUF（llama.cpp / GenieX llama_cpp）和 MNN 真的会变小、又不用重编。
     * LiteRT GPU 改 maxNumTokens 要重编 GPU 程序（几分钟）；QAIRT、LiteRT NPU 固定；Edge0 下限 4096；外部模型不占内存。
     */
    fun canShrink(format: ModelFormat, backend: Backend): Boolean =
        format == ModelFormat.GGUF || format == ModelFormat.MNN

    /**
     * 3.4.5（C-06）：内存不够时这次加载要不要缩上下文。用户在「内存可能不足」里点了「仍要加载」= 按原设置加载，不缩；
     * MoE 按需加载另算内存，也不缩。
     */
    fun shrinkOnLoad(format: ModelFormat, backend: Backend, moe: Boolean, userConfirmed: Boolean): Boolean =
        !userConfirmed && !moe && canShrink(format, backend)

    /** 3.4.5（C-06）：加载时的「内存可能不够」提示；开关关着或用户刚确认过（点了「仍要加载」）都不再提示。 */
    fun warnOnLoad(short: Boolean, warnPopups: Boolean, userConfirmed: Boolean): Boolean =
        short && warnPopups && !userConfirmed

    /** 「上下文已缩短」只在这次真的比引擎原本会用的值小时才提示。 */
    fun cutNotice(format: ModelFormat, backend: Backend, requested: Int, loaded: Int): Boolean =
        canShrink(format, backend) && loaded in 1 until effective(format, backend, requested)
}
