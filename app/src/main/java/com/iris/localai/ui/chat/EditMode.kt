package com.iris.localai.ui.chat

/**
 * 4000046（RJ 12-27）：改自己发的消息时，「编辑消息」右边的两段切换「编辑｜重发」。
 *  - [EDIT] 编辑：只把这条的文字改掉并保存，后面的回复和消息都不动，不生成（发送键是对勾，读作「保存修改」）；
 *  - [RESEND] 重发：原来的「编辑后重新发送」（从这条起后面的换成新回复，旧的留作版本）。
 * 每次进编辑都回到 [DEFAULT]（重发），不记上次选的。改 AI 回复时不显示切换（那本来就是原地改）。
 */
enum class EditMode { EDIT, RESEND;
    companion object {
        val DEFAULT = RESEND
        /** 只有改用户消息时才有切换；没在编辑 / 改回复 → null（不显示）。 */
        fun shown(editing: Boolean, editingReply: Boolean, mode: EditMode): EditMode? =
            if (editing && !editingReply) mode else null
        /** 发送键：编辑 = 对勾，其余照旧上箭头。 */
        fun checkIcon(mode: EditMode?): Boolean = mode == EDIT
    }
}
