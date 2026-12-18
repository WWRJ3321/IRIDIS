package com.iris.localai.ui.chat

import com.iris.localai.data.AppSettings
import com.iris.localai.data.ModelOverrides

/**
 * 3.3.6b「即时参数」（对话页模型菜单）：只放每次回复时才读取的采样参数。
 * 它们由 EngineManager.samplingFor 在每次生成时从设置里重新取，随 SamplingConfig 交给引擎的 generate()，
 * 不属于 [ModelOverrides.loadSignature]，所以改了下一条消息就生效、不需要重新加载。纯逻辑，便于单测。
 */
object LiveParams {
    enum class Param { TEMPERATURE, TOP_P, TOP_K, MIN_P, REPEAT_PENALTY, MAX_NEW }

    /** 外部（API）模型真正发出去的只有 temperature / top_p。 */
    val REMOTE: List<Param> = listOf(Param.TEMPERATURE, Param.TOP_P)

    /**
     * 当前模型能用的项。[remote] = 外部模型；[minP] / [repeatPenalty] 取自 EngineFeatures（LiteRT / Edge0 不支持）。
     * 没加载模型时全部显示（改的是全局设置）。
     */
    fun shown(remote: Boolean, minP: Boolean = true, repeatPenalty: Boolean = true): List<Param> =
        if (remote) REMOTE
        // 3.7.3：Min-P 不再可调（固定 0.05），[minP] 参数保留只为调用方不变。
        else Param.values().filter { it != Param.MIN_P && (it != Param.REPEAT_PENALTY || repeatPenalty) }

    /** 「恢复默认」：只把这几项放回出厂值，其它设置不动。 */
    fun reset(s: AppSettings, d: AppSettings = AppSettings()): AppSettings = s.copy(
        temperature = d.temperature, topP = d.topP, topK = d.topK, minP = d.minP,
        repeatPenalty = d.repeatPenalty, maxNewTokens = d.maxNewTokens,
    )

    fun isDefault(s: AppSettings, d: AppSettings = AppSettings()): Boolean = reset(s, d) == s

    /** 当前模型对这些项有单独设置（那时全局值被它盖住）。 */
    fun overridden(o: ModelOverrides?, shown: List<Param>): Boolean {
        if (o == null) return false
        return shown.any { p ->
            when (p) {
                Param.TEMPERATURE -> o.temperature != null
                Param.TOP_P -> o.topP != null
                Param.TOP_K -> o.topK != null
                Param.MIN_P -> o.minP != null
                Param.REPEAT_PENALTY -> o.repeatPenalty != null
                Param.MAX_NEW -> o.maxNewTokens != null
            }
        }
    }

    /** 需要重载才生效的项（上下文长度、线程、后端、批大小、KV 类型、GPU 等）一律不放进来。 */
    val EXCLUDED_RELOAD_KEYS = listOf("contextLength", "threads", "backend", "batchSize", "kvCacheType", "flashAttention", "useMmap", "llamaGpu")
}
