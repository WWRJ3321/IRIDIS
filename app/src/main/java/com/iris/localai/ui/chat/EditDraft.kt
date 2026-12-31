package com.iris.localai.ui.chat

/**
 * 4000045（#43，仿 DeepSeek）：单击自己发的消息直接进「编辑后重新发送」，
 * 进编辑前输入框里没发的草稿先收起来，点 ✕ 退出（或改完发出）后放回去。
 */
object EditDraft {
    /** 单击用户气泡要不要进编辑：生成中不进；已经在改这条就不再覆盖正在改的字。 */
    fun tapEdits(generating: Boolean, editingId: String?, messageId: String): Boolean =
        !generating && editingId != messageId

    /**
     * 进编辑时要收起的草稿：还没在编辑 → 收起当前输入框里的字（空白就不收）；
     * 已经在编辑别的消息 → 沿用最早收起的那份，不把正在改的字当草稿。
     */
    fun stash(input: String, editingId: String?, saved: String?): String? =
        if (editingId == null) input.takeIf { it.isNotBlank() } else saved

    /** 退出编辑（点 ✕ 或改完发出）后输入框里放回的字。 */
    fun restore(saved: String?): String = saved ?: ""
}
