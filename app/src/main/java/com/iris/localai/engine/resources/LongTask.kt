package com.iris.localai.engine.resources

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 4.0.0 Beta2 性能 ›「长任务模式」（V4 计划第 11 条）：对话回复写到一半电池到 [PAUSE_C]°C，
 * 暂停这条回复并卸载模型；降到 [RESUME_C]°C（开了终止温度时再低于它 [ThermalCutoff.REARM_C]）
 * 自动重新加载，从断开的地方接着写进同一条消息。只管文字对话回复，智能体 / 语音 / 画图不管。
 */
object LongTask {
    const val PAUSE_C = 42.5f   // 4.0.0 Beta4 第3包：原 43°C
    const val RESUME_C = 39.5f  // 4.0.0 Beta4 第3包：原 40°C

    enum class Phase { IDLE, COOLING }
    sealed interface Event {
        data class Pause(val tempC: Float) : Event
        data class Resume(val tempC: Float) : Event
    }

    @Volatile var enabled: Boolean = false
    /** 一条文字对话回复正在写（ChatViewModel 设）。 */
    @Volatile var replyRunning: Boolean = false

    private val _phase = MutableStateFlow(Phase.IDLE)
    val phase: StateFlow<Phase> = _phase.asStateFlow()
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    val cooling: Boolean get() = _phase.value == Phase.COOLING

    /** 纯判断（单测）：开着、正在写、电池到点。 */
    fun shouldPause(tempC: Float, enabled: Boolean, running: Boolean): Boolean =
        enabled && running && !tempC.isNaN() && tempC >= PAUSE_C

    /** 恢复温度：39.5°C；终止温度开着且更低时，再低于它 2°C（否则一加载就被拒）。 */
    fun resumeAt(cutoffC: Int): Float =
        if (cutoffC > 0) minOf(RESUME_C, cutoffC - ThermalCutoff.REARM_C) else RESUME_C

    fun canResume(tempC: Float, cutoffC: Int): Boolean = !tempC.isNaN() && tempC <= resumeAt(cutoffC)

    /** 喂一次读数，返回这次要做的事（同时发到 [events]）。 */
    fun check(tempC: Float, cutoffC: Int = ThermalCutoff.cutoffC): Event? {
        if (!enabled) { _phase.value = Phase.IDLE; return null }
        val ev: Event? = when (_phase.value) {
            Phase.IDLE -> if (shouldPause(tempC, true, replyRunning)) { _phase.value = Phase.COOLING; Event.Pause(tempC) } else null
            Phase.COOLING -> if (canResume(tempC, cutoffC)) { _phase.value = Phase.IDLE; Event.Resume(tempC) } else null
        }
        ev?.let { _events.tryEmit(it) }
        return ev
    }

    /** 用户自己发了新消息 / 停了 / 关了模式：不再自动接着写。 */
    fun cancel() { _phase.value = Phase.IDLE }

    /** 接着写时附在末尾的用户指令（不显示、不保存）。 */
    const val CONTINUE_PROMPT = "【接着写】上一条回答因手机降温中断了。从中断处直接接着往下写，不要重复已经写过的内容，不要解释，不要重新开头。"

    /** 中断时还没闭合的推理块补上结尾，接着写的只是正文。 */
    fun closeThinking(raw: String): String {
        val open = Regex("<think>").findAll(raw).count()
        val close = Regex("</think>").findAll(raw).count()
        return if (open > close) raw.trimEnd() + "\n</think>\n\n" else raw
    }
}
