package com.iris.localai.ui.chat

/**
 * vc339 语音按钮：单击立即进入对话条式语音聊天（不等待、不延迟）；对话条打开后 [DOUBLE_TAP_MS] 内
 * 在按钮原位置再点一下 → 切到全屏语音聊天。长按说话、发送、停止不变。设置里的「全屏 / 对话条」
 * （AppSettings.voiceCallBar）不再决定单击样式；桌面快捷方式 / 小组件进入仍是全屏。Pure (V339Test).
 */
object VoiceTapStyle {
    /** Second-tap window after the first tap opened the bar (Android's double-tap timeout is 300 ms). */
    const val DOUBLE_TAP_MS = 300L

    enum class Entry { CAPSULE_TAP, CAPSULE_DOUBLE_TAP, SHORTCUT }

    /** true = 对话条, false = 全屏. */
    fun bar(entry: Entry): Boolean = entry == Entry.CAPSULE_TAP

    /** A press at [downMs] (same clock as [openedMs], when the first tap opened the bar) is the second tap. */
    fun isSecondTap(openedMs: Long, downMs: Long, windowMs: Long = DOUBLE_TAP_MS): Boolean =
        openedMs > 0 && downMs >= openedMs && downMs - openedMs <= windowMs

    /** Whether the second-tap catcher should still be armed at [nowMs]. */
    fun armed(openedMs: Long, nowMs: Long, windowMs: Long = DOUBLE_TAP_MS): Boolean = isSecondTap(openedMs, nowMs, windowMs)
}
