package com.iris.localai.ui.chat

import com.iris.localai.R
import com.iris.localai.data.Role
import com.iris.localai.engine.Requester
import com.iris.localai.engine.resources.LongTask
import com.iris.localai.I18n
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** 4.0.0 Beta2 长任务模式：到 42.5°C 暂停这条回复并卸载模型，降到 39.5°C 重新加载接着写。 */
internal fun ChatViewModel.onLongTask(ev: LongTask.Event) {
    when (ev) {
        is LongTask.Event.Pause -> {
            val id = streamingId.value
            if (id == null || agentRunning) { LongTask.cancel(); return }
            longTaskResumeId = id
            val job = genJob
            stop()
            notice.value = I18n.s(R.string.b402_lt_paused, ev.tempC, LongTask.resumeAt(com.iris.localai.engine.resources.ThermalCutoff.cutoffC))
            viewModelScope.launch {
                runCatching { job?.join() }
                runCatching { c.engine.unload(I18n.s(R.string.b402_lt_unload)) }
            }
        }
        is LongTask.Event.Resume -> {
            val id = longTaskResumeId ?: return
            longTaskResumeId = null
            if (!continueReply(id)) return
            notice.value = I18n.s(R.string.b402_lt_resumed, ev.tempC)
        }
    }
}

/** 用户自己发消息 / 重新生成：不再自动接着写。 */
internal fun ChatViewModel.dropLongTaskResume() {
    if (longTaskResumeId != null) { longTaskResumeId = null; LongTask.cancel() }
}

/** 把最后一条（被打断的）助手回复接着写下去；不是最后一条或正忙就不接。 */
internal fun ChatViewModel.continueReply(id: String): Boolean {
    if (busy() || viewingOther()) return false
    val last = conversation.value.messages.lastOrNull() ?: return false
    if (last.id != id || last.role != Role.ASSISTANT) return false
    continueBubble = last
    continuingId = id
    startReply(Requester.CHAT)
    return true
}
