package com.iris.localai.data

/**
 * 3.1.2「聊天默认模型 / 智能体默认模型」：新建对话、打开智能体时自动选用的模型。
 * 纯函数，单测覆盖。没设置、或设置的模型已不在 → 返回 null，沿用原有逻辑（不切换）。
 */
object DefaultModels {
    /** 当前模式对应的默认模型文件名（"" = 不指定）。 */
    fun fileFor(agent: Boolean, s: AppSettings): String =
        if (agent) s.agentDefaultModelFile else s.chatDefaultModelFile

    /** 已安装列表里能用的默认模型；"" 或不在了 → null。 */
    fun resolve(file: String, installed: Collection<String>): String? =
        file.takeIf { it.isNotBlank() && it in installed }

    /**
     * 新建对话 / 进入智能体时要切换到的模型：已有模型加载着（或正在加载）且不是它时才切；
     * 什么都没加载时不主动加载（发消息时由 [com.iris.localai.engine.EngineManager.ensureLoaded] 选它）；
     * 正在生成时不切。
     */
    fun switchTarget(
        file: String,
        installed: Collection<String>,
        loaded: String?,
        loading: String?,
        generating: Boolean,
    ): String? {
        if (generating) return null
        val target = resolve(file, installed) ?: return null
        val current = loading ?: loaded ?: return null
        return target.takeIf { it != current }
    }
}
