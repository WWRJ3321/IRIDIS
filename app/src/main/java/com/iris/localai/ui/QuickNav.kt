package com.iris.localai.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 3.0：桌面快捷方式、小组件、悬浮窗、灵动岛要打开 App 里某一页时，经这里排队，
 * MainActivity 的导航取走（[consume]）。动作名也是 Intent 的 [EXTRA] 值。
 */
object QuickNav {
    const val EXTRA = "iris.quick"

    const val NEW_CHAT = "new_chat"
    const val VOICE = "voice"
    const val IMAGEGEN = "imagegen"
    const val TOOLBOX = "toolbox"

    /** 3.4.6：只留真有入口发出的动作（快捷方式 / 小组件 / 悬浮窗）；旧的 floating / guide / downloads 没人发，已删。 */
    val ALL = setOf(NEW_CHAT, VOICE, IMAGEGEN, TOOLBOX)

    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    /** 语音聊天由聊天页自己打开（它管麦克风权限），单独一路。 */
    private val _voice = MutableStateFlow(false)
    val voice: StateFlow<Boolean> = _voice.asStateFlow()

    fun open(action: String?) {
        if (action == null || action !in ALL) return
        if (action == VOICE) _voice.value = true
        _pending.value = action
    }

    /** 4.0.0 Beta4 第 2 包：同声翻译悬浮窗里的「去下载」直接打开对应页面（不算快捷动作，不进 [ALL]）。 */
    const val EXTRA_PAGE = "iris.page"
    const val VOICE_PAGE = "page_voice"
    const val TRANSLATE_PAGE = "page_translate"
    val PAGES = setOf(VOICE_PAGE, TRANSLATE_PAGE)
    fun openPage(page: String?) { if (page != null && page in PAGES) _pending.value = page }

    fun consume() { _pending.value = null }
    fun consumeVoice() { _voice.value = false }
}
