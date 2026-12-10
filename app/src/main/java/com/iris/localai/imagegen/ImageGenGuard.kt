package com.iris.localai.imagegen

import com.iris.localai.I18n
import com.iris.localai.R

/** 3.4.5：生图与文本模型、风险提示开关之间的规则（C-01 / C-04）。Pure. */
object ImageGenGuard {
    /** 这些生图后端开始前会卸载文本模型（NPU 管线 / sd.cpp 要腾内存）。 */
    fun unloadsChat(backend: Backend): Boolean = backend == Backend.QNN || backend == Backend.SDCPP

    /** C-01：文本模型正在回复（聊天、智能体、本地 API）时，会卸载文本模型的生图不开始，免得把回复掐断。 */
    fun blockedByChat(backend: Backend, chatBusy: Boolean): Boolean = chatBusy && unloadsChat(backend)

    val CHAT_BUSY: String get() = I18n.s(R.string.b345_ig_chat_busy)

    /** C-04：智能体 / 本地 API 生图也按「风险提示弹窗」开关决定是否跳过内存预检（只有 sd.cpp 有这个预检）。 */
    fun skipMemoryCheck(backend: Backend, warnPopups: Boolean): Boolean = !warnPopups && backend == Backend.SDCPP

    /** C-04：智能体和 API 里没有「改用 CPU」「仍然生成」按钮，内存不够的报错换成不提按钮的说法。 */
    fun forAgent(e: Throwable): Throwable = if (e is SdRules.LowMemory) SdRules.LowMemory(I18n.s(R.string.b345_ig_lowmem_api)) else e
}
