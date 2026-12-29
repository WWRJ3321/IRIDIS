package com.iris.localai.agent.tools

import com.iris.localai.engine.PromptMessage
import com.iris.localai.agent.core.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*
import kotlinx.serialization.json.JsonObject

/** why the GUI agent cannot run now (each one has its own guide in the chat). */
enum class GuiBlocker { A11Y_OFF, NO_MODEL, NO_VISION, BUSY }

/** how a `screen` run ended, as told to the model and shown on the step card. */
enum class GuiTaskStatus(val label: String) { DONE("完成"), FAILED("失败"), TAKEN_OVER("用户接管"), STOPPED("已停止") }

data class GuiTaskResult(val status: GuiTaskStatus, val message: String, val steps: Int = 0)

/** the backing of `screen` (Android: GuiAgentRunner). Null in [ToolEnv] = not available. */
interface GuiTaskBackend {
    /** Why a run cannot start now, or null. Showing the matching guide in the chat is the backend's job. */
    fun blocker(): GuiBlocker?
    /** Runs the GUI loop on the phone's screen; [progress] gets one line per step. */
    suspend fun run(task: String, progress: (String) -> Unit): GuiTaskResult
}

/**
 * 2.1.9 `screen`: 在聊天里直接说「打开设置把亮度调最高」 → the GUI agent operates the phone with the
 * loaded vision model (看屏幕 → 思考 → 点击/输入). The GUI loop asks before 支付/发送/删除 and hands
 * password screens to the user itself, so the call is not asked again (默认允许).
 */
object ScreenTool : SuspendTool {
    override val name = "screen"
    override val label = "操控手机"
    override val description = "用识图模型看屏幕、代你点击输入完成任务（需开启无障碍）"
    override val promptLine = "screen(task): tap through apps"
    override val risk = ToolRisk.WRITE
    override val defaultPermission: Permission get() = Permission.ALLOW
    override val group = ToolGroup.OTHER

    /** Chinese guide for the chat and the model (the model repeats it to the user). */
    fun blockerText(b: GuiBlocker): String = when (b) {
        GuiBlocker.A11Y_OFF -> "无障碍服务未开启：请在 系统设置 › 无障碍 里开启「IRIDIS GUI」（已弹出开启引导），开好后再说一次"
        GuiBlocker.NO_MODEL -> "还没有加载模型：请先加载一个能识图的模型（如 Qwen3-VL MNN），再说一次"
        GuiBlocker.NO_VISION -> "当前模型不能读图：操控手机需要识图模型（如 Qwen3-VL MNN），请在顶部切换后再说一次"
        GuiBlocker.BUSY -> "已有一个手机操控任务在运行，等它结束或点悬浮条「停止」"
    }

    /** What the model reads after a run. */
    fun output(r: GuiTaskResult): String = when (r.status) {
        GuiTaskStatus.DONE -> "Done on screen: ${r.message}"
        GuiTaskStatus.FAILED -> "Not finished: ${r.message}"
        GuiTaskStatus.TAKEN_OVER -> "Handed to the user: ${r.message}"
        GuiTaskStatus.STOPPED -> "Stopped by the user: ${r.message}"
    }

    private fun openApp(q: String, p: PhoneActions): ToolResult {
        val apps = p.apps()
        val hit = AppMatcher.match(q, apps) ?: return AppMatcher.notFound(q, apps).let { ToolResult(false, "Error: $it", it.substringBefore('。')) }
        p.openApp(hit.second)
        return ToolResult(true, "Opened ${hit.first}", "已打开 ${hit.first}")
    }

    override suspend fun runSuspend(args: JsonObject, env: ToolEnv, progress: (String) -> Unit): ToolResult {
        val task = Args.str(args, "task", "goal", "instruction", "text", "query")?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("缺少参数 task")
        // 「打开微信」 only → launch it directly (no screen loop, no vision model needed).
        LaunchIntent.appName(task)?.let { app -> env.phone?.let { p -> return openApp(app, p) } }
        // Beta3：手电筒 / 亮度 / 音量 / 静音 用系统接口，不开无障碍、不看屏幕。
        PhoneQuick.parse(task)?.let { act -> env.phone?.let { p -> val r = PhoneQuick.run(act, p); return ToolResult(PhoneQuick.ok(r), r, r.take(40)) } }
        val gui = env.gui ?: return ToolResult(false, "Error: screen control is not available", "不可用")
        gui.blocker()?.let { b -> val t = blockerText(b); return ToolResult(false, "Error: $t", t.substringBefore('：')) }
        val r = gui.run(task, progress)
        val summary = "${r.status.label}：${r.message}".take(80)
        return ToolResult(r.status == GuiTaskStatus.DONE, output(r), summary)
    }
}

/**
 * whether a message in 对话 mode (智能体 off) asks to operate the phone; such a turn goes through
 * the 智能体 with `screen` once (智能体 mode stays off). Narrow on purpose: false positives cost a turn.
 */
object GuiIntent {
    private const val APPS = "系统设置|设置|微信|支付宝|淘宝|京东|抖音|快手|小红书|美团|饿了么|QQ|微博|B站|哔哩哔哩|高德|百度地图|相册|相机|浏览器|应用商店|网易云|日历|时钟"
    private val PHONE_UI = Regex(
        // 「能在手机上打开」「在手机上找不到/发热」「用手机上发的」不算
        "(?<![能会可要])(在|用)手机上(?>帮我|给我|替我|给|把|打开|点开?|发|搜|找|设置|关闭|关掉|开启)(?![不热了的过])|" +
            "手机上(帮我|给我|替我)|" +
            "(?<![过回失出])(打开|进入|去)($APPS).{0,24}(把|调|点|发|搜|找|开启|关闭|关掉|设置|设成|切换|改成|播放)|" +
            "(在|用|通过)微信(上|里)?(给|跟|向|和).{1,12}(发|说)|给.{1,12}发(一条|个|条)?(微信|QQ)|" +
            "(在|用|通过)?($APPS)(的|上|里)?.{0,16}(群|聊天|好友)(里|中|上)?.{0,8}(发|说)|" +
            "(在|用|通过)($APPS)(里|上|中)?.{0,20}(发|搜|点|买|下单|播放|关注|评论|点赞|收藏|转账|付款)",
    )

    /** 问句（以 吗/么/？ 结尾）且不是「帮我/给我/替我/请」开头的，当普通提问 */
    private val QUESTION_END = Regex("[吗么？?]$")
    private val ASK_HEAD = Regex("^(帮我|给我|替我|请)")

    fun looksLikePhoneTask(text: String): Boolean {
        val t = text.trim()
        if (t.length > 200) return false
        if (QUESTION_END.containsMatchIn(t) && !ASK_HEAD.containsMatchIn(t)) return false
        return PHONE_UI.containsMatchIn(t)
    }

    /** prompt-only hint on the newest request when it is a phone-UI task (small models picked `phone` and lost the task). */
    const val HINT = "（这是手机界面操作：调用 screen，task 用用户原话。）"

    fun withHint(messages: List<PromptMessage>, screenOn: Boolean): List<PromptMessage> {
        if (!screenOn) return messages
        val i = messages.indexOfLast { it.role == PromptMessage.USER && !it.content.startsWith("<tool_response>") }
        if (i < 0 || !looksLikePhoneTask(messages[i].content) || messages[i].content.contains(HINT)) return messages
        return messages.mapIndexed { idx, m -> if (idx == i) m.copy(content = m.content.trimEnd() + "\n\n" + HINT) else m }
    }

    const val CHAT_NOTICE = "已交给智能体操控手机"
}
