package com.iris.localai.agent.core

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.context.ToolRollup
import com.iris.localai.agent.tools.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*
import com.iris.localai.engine.PromptMessage
import com.iris.localai.util.TokenEstimator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class StepStatus { RUNNING, ASKING, OK, ERROR, DENIED }

/** One tool step of an agent reply; stored on the assistant message and drawn as a card. */
@Serializable
data class AgentStep(
    val id: String = UUID.randomUUID().toString(),
    /** Tool name (or "格式错误" for a call that could not be read). */
    val tool: String,
    val args: String = "",
    val result: String = "",
    val status: StepStatus = StepStatus.RUNNING,
    /** Tool output as the model saw it (capped), for the expanded card. */
    val detail: String = "",
    /** what the model thought/wrote in the turn that made this call (shown above the card). */
    val lead: String = "",
    /** the card header for people (搜索「q」, 读取 a.txt); [args] stays the model-facing form. */
    val title: String = "",
    /** the plan after a `plan` step, drawn as a checklist (never from [detail]). */
    val plan: Plan? = null,
    /** workspace-relative pictures the step made (generate_image), drawn as thumbnails. */
    val images: List<String> = emptyList(),
    /** 4000043：send_file 发给用户的工作区文件（相对路径），画成文件卡（打开 / 分享 / 存进小游戏）。 */
    val files: List<String> = emptyList(),
)

/**
 * The system prompt for 智能体 mode: compact (2.3: ≤ 600 estimated tokens with every tool on),
 * and only the enabled tools are listed. English for token economy; the model answers in Chinese.
 */
/** 3.7.6：系统提示的统一骨架（对话 / 智能体 / 联网 / 角色卡共用的中文标题）。纯常量，单测 V3070601Test。 */
object PromptSkeleton {
    const val AGENT_IDENTITY = "你是 IRIS，运行在用户安卓手机上的 AI 智能体。"
    const val RULES = "# 规则"
    const val CALL = "# 调用工具"
    const val TOOLS = "# 工具"
    const val WEB = "# 联网"
    const val SKILLS = "# 技能"
    const val TODAY = "# 今天"
    const val PLAN = "# 计划模式"
    const val USER = "# 用户设定"
    const val MEMORY = "# 记忆（冲突时以用户当前说法为准）"
}

object AgentPrompt {
    /**
     * how the model is told to call tools. Qwen-family models (Qwen2.5/3, Agents-A1,
     * DeepSeek-R1-Distill-Qwen, Hermes) are trained on `<tool_call>{"name":…,"arguments":…}</tool_call>`;
     * everything else gets the neutral fenced block. The parser accepts both either way.
     */
    enum class CallStyle { QWEN, FENCE }

    fun styleFor(modelName: String?): CallStyle {
        val n = modelName.orEmpty().lowercase()
        return if (QWEN_HINTS.any { n.contains(it) }) CallStyle.QWEN else CallStyle.FENCE
    }

    private val QWEN_HINTS = listOf("qwen", "agents-a1", "agents_a1", "hermes", "qwq", "minicpm4", "internlm3")

    /**
     * system prompt laid out after Claude Code's: who you are → rules → how to call tools
     * (one concrete example) → tools → environment. Short imperative lines, one rule each.
     *
     * 预填充提速: ordered for KV-cache prefix reuse — everything that never changes within a
     * conversation comes first and is byte-identical between turns (persona, rules, call format,
     * the enabled tools in a fixed order), then the semi-stable parts (skills, plan-mode switch,
     * the user's own instructions, the frozen long-term memory). Nothing volatile lives here: the
     * conversation's plan rides on the newest user turn ([planNote]) and compaction summaries lead
     * the history (ContextAssembly / ContextPlanner), so a plan update or a compaction no longer
     * invalidates the cached system prompt. Wording trimmed (2.3: ~780 → ~570 estimated tokens with
     * every tool on). Every token here is prefilled on the phone.
     */
    fun build(
        tools: List<AgentTool>, userSystem: String = "", style: CallStyle = CallStyle.FENCE,
        /** skills found in the workspace (listed only while the skill tool is on). */
        skills: List<SkillInfo> = emptyList(),
        /** 按需载入: [ActivateTool.LAZY] groups are listed by name only. */
        lazy: Boolean = false,
        /** 计划模式: plan first, wait for the user's OK, then do it. */
        planFirst: Boolean = false,
        /** the frozen long-term-memory block (last: semi-stable, after the user's instructions). */
        memory: String = "",
        /** 先问清楚: vague task / image request → ask 1–2 short questions first. */
        askFirst: Boolean = false,
        /** 3.7.1 第二包：今天（日期、星期、时区；不含钟点，一天内逐字不变，不影响 KV 缓存）。null = 不写。 */
        today: java.time.ZonedDateTime? = java.time.ZonedDateTime.now(),
    ): String = buildString {
        // fixed tool order whatever the caller passes (byte-identical prefix for the KV cache).
        val tools = tools.distinct().sortedBy { t -> TOOL_ORDER.indexOf(t.name).let { if (it < 0) Int.MAX_VALUE else it } }
        // 3.7.6（RJ 12-19「提示词结构化到底整齐吗」）：三套提示词同一副骨架、中文标题——
        // 身份 → # 规则 → # 调用工具 / # 工具 → # 今天 → # 用户设定 → # 记忆；附在用户消息上的才用【】。见 PromptSkeleton。
        append(PromptSkeleton.AGENT_IDENTITY).append("\n\n")

        append(PromptSkeleton.RULES).append('\n')
        // 3.0：规则三行可在 设置 › 提示词 改写（默认逐字不变）
        append(com.iris.localai.prompts.Prompts.get(com.iris.localai.prompts.PromptKey.AGENT_RULES).trimEnd()).append('\n')
        // "then report their findings" was lost in the 2.1.6 trim ("When done, answer briefly
        // with what you did"): small models ended a news search with "已搜索" or nothing at all.
        if (askFirst) append(com.iris.localai.prompts.Prompts.get(com.iris.localai.prompts.PromptKey.AGENT_ASK_FIRST)).append('\n')
        append('\n')

        append(PromptSkeleton.CALL).append('\n')
        append("调工具时仅输出1个合法JSON块，停下等 <tool_response>（勿伪造）：\n")
        // 3.7.1：示例用真实工具名和真实参数（实测 2B 会照抄「工具名 / 参数」占位，照抄真实调用至少能跑）
        val ex = example(tools)
        append(callBlock(ex.first, ex.second, style)).append('\n')
        append("- 限下方工具；被问有哪些工具时文字答。\n")
        // 3.7.1 第二包（RJ 12-17 22:24：只说「你好」也去读工作区文件）：示例旁边放一条不调用的反例
        append("- 无需工具直答（例：你好 → 你好！有什么可以帮你？）\n\n")

        if (tools.isNotEmpty()) {
            // grouped, one shared hint per group. Group order and tool order are fixed
            // (enum order, then [AgentTools.all] order), so the text is identical turn after turn.
            // the time format once in the header (phone + schedule; also for activate'd groups).
            append(PromptSkeleton.TOOLS).append("（? = 可选")
            if (tools.any { it.promptLine.contains("time?") }) append("；time = ").append(TIME_FORMAT).append("，本地时间")
            append("）\n")
            val activatable = lazy && tools.any { it.name == ActivateTool.name }
            val folded = if (activatable) tools.filter { it.group in ActivateTool.LAZY } else emptyList()
            val shown = tools.filter { it !in folded && (it.name != ActivateTool.name || folded.isNotEmpty()) }
            // Groups with a shared hint get a header; 2.3: the rest are listed together under "Other",
            // one tool per line without bullets (fewer tokens, same information).
            val (hinted, plain) = shown.partition { it.group.hint.isNotEmpty() }
            hinted.groupBy { it.group }.toSortedMap(compareBy { it.ordinal }).forEach { (g, ts) ->
                append("## ").append(g.label).append(" — ").append(g.hint).append('\n')
                ts.forEach { append(it.promptLine).append('\n') }
            }
            if (plain.isNotEmpty()) {
                append("## ").append(ToolGroup.OTHER.label).append('\n')
                plain.sortedBy { it.group.ordinal }.forEach { append(it.promptLine).append('\n') }
            }
            if (folded.isNotEmpty()) {
                append("## 更多（先调用 activate(group)）\n")
                folded.groupBy { it.group }.toSortedMap(compareBy { it.ordinal }).forEach { (g, ts) ->
                    append("- ").append(ActivateTool.key(g)).append(": ").append(ts.joinToString(", ") { it.name }).append('\n')
                }
            }
            if (skills.isNotEmpty() && tools.any { it.name == SkillTool.name }) {
                append('\n').append(PromptSkeleton.SKILLS).append("（匹配时用 skill(name) 载入）\n")
                skills.take(MAX_SKILLS_LISTED).forEach { append("- ").append(it.name).append(": ").append(it.description.take(SKILL_DESC_MAX)).append('\n') }
            }
        } else {
            append(PromptSkeleton.TOOLS).append("\n没有开启的工具，直接用文字答。\n")
        }
        // 3.7.1 第二包（RJ 12-17：「今日新闻」把几个月前的旧闻当今天的）：一行当前日期
        today?.let { append('\n').append(PromptSkeleton.TODAY).append('\n').append(todayLine(it)).append('\n') }
        // 3.7.1 第二包：原 # Workspace 段与 Files 组说明重复，并进 ToolGroup.FILES.hint；文件名清单由 WorkspaceNotes 接在系统提示末尾
        if (planFirst && tools.any { it.name == PlanTool.name }) {
            append('\n').append(PromptSkeleton.PLAN).append("\n- 多步任务先调 plan(action:\"set\", steps:[...])，简述计划待用户确认后执行。\n")
        }
        if (userSystem.isNotBlank()) append('\n').append(PromptSkeleton.USER).append('\n').append(userSystem.trim()).append('\n')
        if (memory.isNotBlank()) append('\n').append(memory.trim()).append('\n')
    }.trimEnd()

    /**
     * the conversation's unfinished plan, added to the newest user turn of an agent run (it
     * used to sit in the system prompt, where every plan update forced a full re-prefill). It is
     * re-added on every run, so compaction can still never drop it.
     */
    fun planNote(plan: Plan?): String? =
        plan?.takeIf { it.steps.isNotEmpty() && !it.finished }?.promptBlock()

    /** [planNote] appended to the last user message of [messages] (prompt only). */
    fun withPlanNote(messages: List<PromptMessage>, plan: Plan?): List<PromptMessage> {
        val note = planNote(plan) ?: return messages
        val i = messages.indexOfLast { it.role == PromptMessage.USER }
        if (i < 0) return messages
        return messages.mapIndexed { idx, m -> if (idx == i) m.copy(content = m.content.trimEnd() + "\n\n" + note) else m }
    }

    /**
     * 3.7.1：调用示例——第一个开着的工具配一组真实参数（list 在前：照抄也只是列一下工作区）。
     * 没有对应的工具时用 list。纯函数。
     */
    fun example(tools: List<AgentTool>): Pair<String, String> {
        val names = tools.map { it.name }.toSet()
        return EXAMPLES.firstOrNull { it.first in names } ?: EXAMPLES.first()
    }

    /** (工具名, arguments 的 JSON)；按优先顺序。 */
    val EXAMPLES: List<Pair<String, String>> = listOf(
        "list" to "{\"path\": \".\"}",
        "read" to "{\"path\": \"report.md\"}",
        "web" to "{\"query\": \"今天的新闻\"}",
        "plan" to "{\"action\": \"show\"}",
        "skill" to "{\"name\": \"daily-news\"}",
        "screen" to "{\"task\": \"打开设置\"}",
        "memory" to "{\"action\": \"add\", \"target\": \"user\", \"content\": \"喜欢喝咖啡\"}",
        "generate_image" to "{\"prompt\": \"a cat on a sofa\"}",
        "calculator" to "{\"expression\": \"12*7\"}",
    )

    /** 一个调用块（Qwen 标签或 ```tool 围栏）。 */
    fun callBlock(name: String, args: String, style: CallStyle): String =
        if (style == CallStyle.QWEN) "<tool_call>\n{\"name\": \"$name\", \"arguments\": $args}\n</tool_call>"
        else "```tool\n{\"tool\": \"$name\", \"args\": $args}\n```"

    /** 「2026-12-17 星期四，Asia/Hong_Kong（UTC+08:00）」（3.7.6 起放在「# 今天」下面）。 */
    fun todayLine(now: java.time.ZonedDateTime): String {
        val off = now.offset.id.let { if (it == "Z") "+00:00" else it }
        val day = "星期" + "一二三四五六日"[now.dayOfWeek.value - 1]
        return "${now.toLocalDate()} $day，${now.zone.id}（UTC$off）"
    }

    /**
     * 3.7.6（RJ 12-19「就一个网络搜索怎么加这么一堆东西」）：对话模式只开「联网」时的系统提示——
     * 用户自己的系统提示 + 「# 联网」三行 + 「# 今天」+ 记忆；不带智能体的规则、文件、工作区那些。
     */
    fun buildWebOnly(
        userSystem: String, style: CallStyle = CallStyle.FENCE, memory: String = "",
        today: java.time.ZonedDateTime? = java.time.ZonedDateTime.now(),
    ): String = buildString {
        if (userSystem.isNotBlank()) append(userSystem.trim()).append("\n\n")
        append(PromptSkeleton.WEB).append('\n')
        append("需实时信息或不确定事实时，仅输出此块并等 <tool_response>（勿伪造）：\n")
        append(callBlock("web", "{\"query\": \"今天的新闻\"}", style)).append('\n')
        append("- 有网址则把 query 换 url 读页；引用结果注明来源；无需联网直答。\n")
        today?.let { append('\n').append(PromptSkeleton.TODAY).append('\n').append(todayLine(it)).append('\n') }
        if (memory.isNotBlank()) append('\n').append(memory.trim()).append('\n')
    }.trimEnd()

    const val MAX_SKILLS_LISTED = 12
    const val SKILL_DESC_MAX = 100
    /** how phone / schedule take a time (stated once in the tools header). */
    const val TIME_FORMAT = "\"[yyyy-MM-dd ]HH:mm\""
    private val TOOL_ORDER: List<String> by lazy { (AgentTools.all + AgentTools.onDemand).map { it.name } }


    fun toolResponse(name: String, r: ToolResult): String =
        "<tool_response>\n{\"tool\": \"$name\", \"ok\": ${r.ok}}\n${UntrustedText.wrap(name, r.output)}\n</tool_response>"

fun retryHint(error: String): String =
        "<tool_response>\n格式错误($error)。按系统格式输出1个合法双引号JSON调用，或直接文字答。\n</tool_response>"
    /** the model wrote a 〔本轮已执行的工具〕 log itself — nothing ran. */
    const val FAKE_LOG_HINT =
        "<tool_response>\n错误：未运行工具，禁止伪造工具日志。请按格式发起1次真实调用，或直接文字答。\n</tool_response>"

    /** silent retry hint after a call to a tool that does not exist. */
    fun unknownToolHint(name: String, available: Set<String>): String =
        "<tool_response>\n错误：无工具\"$name\"，勿猜。仅可用：${available.joinToString()}；否则直接答。\n</tool_response>"

    const val STEP_LIMIT = "已达步数上限，停止调工具。立即用中文据结果作答并说明未完成项。"
    /**
     * added to the newest user turn when a reply came back empty (only thinking, a call
     * buried in unfinished thinking, or nothing): one more turn to give the actual answer.
     */
    /** the user picked [tool] with @ but the reply did not call it. */
    fun mustCall(tool: String): String = if (tool == "screen")
        "（用户指定 screen 操控手机：你可操作，立即用原话调 screen，勿拒勿解释。）"
    else "（用户指定 $tool，立即调用。）"

    const val ANSWER_NOW = "（上条回复空。禁调工具、短思考，立即用中文据结果答要点、日期与来源。）"
    const val ELIDED = "<tool_response>\n(已省略早期结果)\n</tool_response>"
}

/** [truncated] (2.4.5): the engine stopped at the output-length / context limit, not at the end of the reply. */
data class ModelTurn(val text: String, val error: String? = null, val truncated: Boolean = false)

/** One model completion; the app's adapter streams through [onText] (full text so far). */
interface AgentModel {
    suspend fun complete(messages: List<PromptMessage>, onText: (String) -> Unit): ModelTurn
}

interface AgentCallbacks {
    /** Asks the user (in-chat dialog). Suspends until answered; cancellation ends the wait. */
    suspend fun confirm(tool: AgentTool, call: ToolCall): UserDecision
    /** Steps changed (a new step, or a step's status). */
    fun onSteps(steps: List<AgentStep>)
    /** The model's text of the current turn so far (call block hidden). */
    fun onText(text: String) {}
    /** 总是允许 was chosen. */
    fun onAlwaysAllow(tool: AgentTool) {}
    /** 总是允许 for one call (remembers the whole tool). */
    fun onAlwaysAllowCall(tool: AgentTool, call: ToolCall) = onAlwaysAllow(tool)
    /** A tool changed the workspace (write / edit / delete). */
    fun onWorkspaceChanged() {}
    /** the memory tool changed USER.md / MEMORY.md. */
    fun onMemoryChanged() {}
    /** a tool is about to run (permission granted) — voice speaks a short 「我查一下」. */
    suspend fun beforeTool(tool: AgentTool, call: ToolCall) {}
}

/**
 * 4.0.3：思考没闭合、且思考正文以一次完整的工具调用结尾（流在调用结束处被截停）时取出这次调用。纯函数。
 * 只认末尾：思考中间草拟过、后面又接着想的，不算。
 */
object OpenThinkCall {
    fun from(raw: String): ParsedReply.Call? {
        val open = raw.lastIndexOf("<think>", ignoreCase = true)
        if (open < 0 || raw.lastIndexOf("</think>", ignoreCase = true) > open) return null
        val inner = raw.substring(open + "<think>".length).trimEnd()
        if (!(inner.endsWith("</tool_call>") || inner.endsWith("```") || inner.endsWith("}"))) return null
        return ToolCallParser.parse(inner) as? ParsedReply.Call
    }
}

enum class AgentStop { DONE, MAX_STEPS, ERROR, /** 3.6.4：同一工具同样参数反复调用而停下。 */ REPEATED }

data class AgentOutcome(
    /** Raw text of the final turn (think tags kept; the UI parses them). */
    val finalText: String,
    val steps: List<AgentStep>,
    val stop: AgentStop,
    val error: String? = null,
    /**
     * the whole prompt of this run as the engine saw it (system, history, every tool call
     * and result, and the final answer). The next 智能体 turn continues from it, so the engine's
     * KV cache is reused and the model keeps the tool results of earlier turns.
     */
    val transcript: List<PromptMessage> = emptyList(),
)

/**
 * Pi-style minimal agent loop: model → parse → permission → execute → result appended →
 * again, until the model answers without a tool, [maxSteps] tool calls ran, or the coroutine is
 * cancelled (stop button; [CancellationException] propagates). A call that cannot be parsed is
 * retried once with an error hint. Older tool outputs are elided when the history outgrows
 * [contextBudget] (estimated tokens). Engine-agnostic and unit-tested with a fake model.
 */
class AgentLoop(
    private val model: AgentModel,
    private val tools: List<AgentTool>,
    private val permissionOf: (AgentTool) -> Permission,
    private val env: ToolEnv,
    private val callbacks: AgentCallbacks,
    private val maxSteps: Int = AgentSettings.DEFAULT_MAX_STEPS,
    private val contextBudget: Int = Int.MAX_VALUE,
    /** Text of a turn → the answer part (reasoning removed). */
    private val answerOf: (String) -> String = { it },
    /** Runs a tool off the caller's thread (Dispatchers.IO in the app). */
    private val runTool: suspend (() -> ToolResult) -> ToolResult = { it() },
    /**
     * what the user added while the run was going (「用户补充：…」), read before every model
     * step; it rides on the newest user-side message (not yet prefilled, so the KV prefix stays).
     */
    private val pendingNotes: () -> String? = { null },
    /** tools the user picked with @ for this turn; a reply that skips them is pushed once. */
    private val requiredTools: List<String> = emptyList(),
    /** the user's own words, run as the `screen` task when the model still refuses. */
    private val userTask: String = "",
) {
    private val steps = ArrayList<AgentStep>()
    /**
     * 2.7.4：静默重试（未知工具 / 必选工具被拒）前已经流出的正文。之前下一回合一开始流式就把它
     * 整段替换掉（用户看到「先出一大段又被撤回」）；现在它留在显示文本最前，直到挂到下一张工具卡片
     * 的 lead 上或并入最终回答。
     */
    private var carry = ""

    suspend fun run(base: List<PromptMessage>): AgentOutcome {
        val msgs = base.toMutableList()
        var fixed = base.size
        var calls = 0
        // 3.6.4（审查 16）：步数设「无限」时的熔断——同一工具、同样参数连续 [AgentSettings.REPEAT_STOP] 次就收尾
        var lastSig = ""; var repeats = 0
        var retried = false
        var unknownRetried = false
        var echoRetried = false
        var nudged = false
        var toolPushed = false
        // 4.0.1 第2包：这次写过的网页文件（工作区相对路径）和已经为报错修了几轮
        val webWritten = ArrayList<String>()
        var webFixes = 0
        // raw text of each unreadable call attempt (kept in the UI and logged), and the card of attempt 1.
        val failedRaw = ArrayList<String>()
        var retryStep: AgentStep? = null
        // the tolerant parser fallback recognises exactly the tools of this run.
        ToolCallParser.knownTools = tools.map { it.name }.toSet() + LegacyCalls.NAMES
        while (true) {
            currentCoroutineContext().ensureActive()
            pendingNotes()?.takeIf { it.isNotBlank() }?.let { injectNote(msgs, it) }
            fixed = fit(msgs, fixed)
            val tLlm0 = System.currentTimeMillis()
            val turn = model.complete(msgs.toList()) { callbacks.onText(liveText(it)) }
            android.util.Log.i(AGENT_TAG, "step $calls: llm=${System.currentTimeMillis() - tLlm0}ms msgs=${msgs.size} prompt~${msgs.sumOf { it.content.length / 4 }}tok raw=\"${turn.text.take(500).replace('\n', ' ')}\"")
            if (turn.error != null) return AgentOutcome(turn.text, steps.toList(), AgentStop.ERROR, turn.error)
            // a call written inside unfinished thinking (the stream is cut right after it, so
            // the think block never closes) used to leave an empty answer: run that call instead.
            // a call that only appears inside thinking is not run (was callInOpenThink).
            val answer = answerOf(turn.text)
            var parsed = ToolCallParser.fillMainArg(ToolCallParser.parse(answer), userTask)
            // 4.0.3 第2包（测试反馈「开智能体+思考，想到一半就收了、不吐字」）：思考模型常在 <think> 里直接写调用，
            // 输出在调用结尾被截停、思考没闭合，以前判成空回答再催一句，任务就断了。调用在思考末尾就照常执行。
            if (parsed is ParsedReply.Final && answer.isBlank()) OpenThinkCall.from(turn.text)?.let {
                android.util.Log.w(AGENT_TAG, "call at the end of unfinished thinking: run it")
                parsed = ToolCallParser.fillMainArg(it, userTask)
            }
            retryStep?.let { if (parsed !is ParsedReply.Malformed) { update(it.copy(result = "已重试")); retryStep = null } }
            // the user picked a tool (@screen) but the reply skips it — small local models
            // often refuse. Push once; if it still refuses, run `screen` with the user's own words.
            val missing = requiredTools.firstOrNull { r -> tools.any { it.name == r } && steps.none { it.tool == r } }
            if (parsed is ParsedReply.Final && missing != null && calls < maxSteps) {
                if (!toolPushed) {
                    toolPushed = true
                    android.util.Log.w(AGENT_TAG, "picked tool $missing not called (push once)")
                    carry = AgentCarry.join(carry, ToolRollup.stripEcho(answer.trim())).trim()
                    msgs += PromptMessage(PromptMessage.ASSISTANT, answer.trim().ifEmpty { "…" })
                    msgs += PromptMessage(PromptMessage.USER, AgentPrompt.mustCall(missing))
                    continue
                }
                if (missing == ScreenTool.name && userTask.isNotBlank()) {
                    android.util.Log.w(AGENT_TAG, "picked tool screen refused twice: run it with the user's words")
                    parsed = ParsedReply.Call(ToolCall(ScreenTool.name, kotlinx.serialization.json.buildJsonObject {
                        put("task", kotlinx.serialization.json.JsonPrimitive(userTask))
                    }, CallFormat.FENCED), "")
                }
            }
            when (val p = parsed) {
                is ParsedReply.Final -> {
                    // the model wrote a fake tool log (copied from history) instead of calling.
                    // 2.7.4：去掉抄写的工具日志后还有正文就直接用（以前整段已显示的回答被静默重试清掉）。
                    if (ToolRollup.hasEcho(answer) && !echoRetried && ToolRollup.stripEcho(answer).isBlank()) {
                        echoRetried = true
                        android.util.Log.w(AGENT_TAG, "fake tool log in answer (silent retry)")
                        msgs += PromptMessage(PromptMessage.ASSISTANT, answer.trim())
                        msgs += PromptMessage(PromptMessage.USER, AgentPrompt.FAKE_LOG_HINT)
                        continue
                    }
                    val clean = ToolRollup.stripEcho(answer.trim())
                    if (clean.isBlank()) {
                        // an empty answer (thinking only / hit the length cap) showed the user
                        // nothing after a search. One forced follow-up, then the results themselves.
                        if (!nudged) {
                            nudged = true
                            android.util.Log.w(AGENT_TAG, "empty answer after ${steps.size} step(s) (forced follow-up)")
                            nudge(msgs, AgentPrompt.ANSWER_NOW)
                            continue
                        }
                        if (steps.any { it.tool != FORMAT_ERROR }) {
                            val text = closeThink(turn.text) + fallbackAnswer(steps)
                            return AgentOutcome(text, steps.toList(), AgentStop.DONE,
                                transcript = msgs + PromptMessage(PromptMessage.ASSISTANT, answerOf(text).trim()))
                        }
                    }
                    // 4.0.1 第2包「干完要验收」：写过网页就先试运行；有报错交回模型修（最多 WebVerify.MAX_FIXES 轮）
                    var left = ""
                    if (clean.isNotBlank()) when (val v = verifyWeb(webWritten, webFixes < WebVerify.MAX_FIXES)) {
                        null -> {}
                        else -> {
                            val (entry, report, step) = v
                            if (report.errors.isNotEmpty() && webFixes < WebVerify.MAX_FIXES) {
                                webFixes++
                                update(step.copy(lead = AgentCarry.join(carry, ToolCallParser.visibleText(turn.text)).trim()))
                                carry = ""; callbacks.onText("")
                                msgs += PromptMessage(PromptMessage.ASSISTANT, clean)
                                msgs += PromptMessage(PromptMessage.USER, WebVerify.fixPrompt(entry, report))
                                continue
                            }
                            if (report.errors.isNotEmpty()) left = WebVerify.leftNote(entry, report)
                        }
                    }
                    val kept = carry.trim(); carry = ""
                    return AgentOutcome(AgentCarry.join(kept, ToolCallParser.stripCalls(ToolRollup.stripEcho(turn.text))) + left, steps.toList(), AgentStop.DONE,
                        transcript = msgs + PromptMessage(PromptMessage.ASSISTANT, AgentCarry.join(kept, clean) + left))
                }
                is ParsedReply.Malformed -> {
                    failedRaw += turn.text
                    logRaw(failedRaw.size, p.error, turn.text)
                    if (retried) {
                        // Second unreadable call in a row: stop and show what the model wrote.
                        // the unreadable markup is hidden; only the prose before it stays.
                        // the raw output of every failed attempt stays one tap away.
                        retryStep?.let { update(it.copy(result = "重试后仍无法识别")); retryStep = null }
                        steps += AgentStep(tool = FORMAT_ERROR, title = "查看原始输出", result = p.error, status = StepStatus.ERROR,
                            detail = failedRaw.mapIndexed { i, r -> "── 第 ${i + 1} 次输出 ──\n${r.trim()}" }.joinToString("\n\n"))
                        callbacks.onSteps(steps.toList())
                        val kept = carry; carry = ""
                        return AgentOutcome(AgentCarry.join(kept, ToolCallParser.stripCalls(p.before)), steps.toList(), AgentStop.ERROR, "模型的工具调用格式两次都无法识别：${p.error}")
                    }
                    retried = true
                    // attempt 1 is kept (folded) instead of being replaced by attempt 2's stream.
                    android.util.Log.w(AGENT_TAG, "malformed call (retry): ${p.error}")
                    // 2.7.4：调用标记前的正文留在卡片上方（lead），不再随重试消失。
                    AgentStep(tool = FORMAT_ERROR, title = "第 1 次输出（格式无法识别）", result = "工具格式不对，正在重试…",
                        status = StepStatus.ERROR, detail = turn.text.trim(), lead = AgentCarry.join(carry, ToolCallParser.stripCalls(p.before)).trim())
                        .let { carry = ""; retryStep = it; publish(it) }
                    msgs += PromptMessage(PromptMessage.ASSISTANT, answer.trim())
                    msgs += PromptMessage(PromptMessage.USER, AgentPrompt.retryHint(p.error))
                }
                is ParsedReply.Call -> {
                    retried = false
                    failedRaw.clear()
                    if (calls >= maxSteps) return finishAtLimit(msgs, fixed, p)
                    val sig = p.call.name + "|" + p.call.args.toString()
                    repeats = if (sig == lastSig) repeats + 1 else 1; lastSig = sig
                    if (repeats >= AgentSettings.REPEAT_STOP) return finishAtLimit(msgs, fixed, p, AgentStop.REPEATED)
                    calls++
                    var call = p.call
                    // a misnamed call (ls/cat/…) is fixed to a real tool silently.
                    val avail = tools.map { it.name }.toSet()
                    // 3.7.1：旧工具名（list_dir / read_file / search_local / web_search …）换成新工具和参数
                    if (call.name !in avail) LegacyCalls.translate(call.name.trim().lowercase(), call.args, avail)?.takeIf { it.first in avail }?.let { (n, a) ->
                        android.util.Log.i(AGENT_TAG, "legacy: ${call.name} -> $n")
                        call = call.copy(name = n, args = a)
                    }
                    if (call.name !in avail) ToolCallParser.canonicalizeName(call.name, avail)?.let { fixed0 ->
                        android.util.Log.i(AGENT_TAG, "alias: ${call.name} -> $fixed0")
                        call = call.copy(name = fixed0)
                    }
                    // a skill called like a tool (daily-news{…}) → skill(name=daily-news).
                    if (call.name !in avail && SkillTool.name in avail && env.skills?.find(call.name) != null) {
                        android.util.Log.i(AGENT_TAG, "skill as tool: ${call.name} -> skill")
                        call = call.copy(name = SkillTool.name, args = kotlinx.serialization.json.buildJsonObject { put("name", kotlinx.serialization.json.JsonPrimitive(call.name)) })
                    }
                    val tool = tools.firstOrNull { it.name == call.name }
                    // optional input files that do not exist (generate_image image="notes/x.png"
                    // invented by a small model) are dropped, so the call runs without them.
                    if (tool != null) call = call.copy(args = dropMissingInputs(tool.name, call.args, env))
                    var step = AgentStep(tool = call.name, args = Args.summary(call.args), lead = AgentCarry.join(carry, ToolCallParser.visibleText(turn.text)).trim(),
                        title = StepTitle.of(call.name, call.args))
                    val stepStart = System.currentTimeMillis()
                    if (tool == null && !unknownRetried) {
                        // first unknown tool — silent retry with a hint, no red card.
                        unknownRetried = true
                        android.util.Log.w(AGENT_TAG, "unknown tool \"${call.name}\" (silent retry); raw=${call.args.toString().take(200)}")
                        carry = AgentCarry.join(carry, ToolCallParser.visibleText(answer)).trim()
                        msgs += PromptMessage(PromptMessage.ASSISTANT, rawCall(answer, call))
                        msgs += PromptMessage(PromptMessage.USER, AgentPrompt.unknownToolHint(call.name, avail))
                        continue
                    }
                    // a write the length limit cut off saves its complete lines only, then
                    // asks for the rest with append=true (it used to save the cut text and say OK).
                    var cut: AgentOutput.Cut? = null
                    var cutNothing = false
                    if (tool != null && turn.truncated && call.name in AgentOutput.WRITE_TOOLS && AgentOutput.callUnclosed(answer)) {
                        val content = Args.str(call.args, "content", "text", "data")
                        cut = content?.let { AgentOutput.cutWrite(it) }
                        if (cut == null) cutNothing = true
                        else call = call.copy(args = kotlinx.serialization.json.JsonObject(call.args.filterKeys { it != "text" && it != "data" } +
                            ("content" to kotlinx.serialization.json.JsonPrimitive(cut.kept))))
                        android.util.Log.w(AGENT_TAG, "${call.name} cut by the length limit: kept ${cut?.lines ?: 0} line(s)")
                    }
                    publish(step)
                    var result: ToolResult
                    val status: StepStatus
                    if (cutNothing) {
                        result = ToolResult(false, AgentOutput.nothingNote(Args.str(call.args, "path", "file", "file_path", "filename")),
                            I18n.s(R.string.agent245_cut_nothing))
                        status = StepStatus.ERROR
                    } else if (tool == null) {
                        // Still unknown after the retry: a gray note, not a red error card.
                        result = ToolResult(false, "Error: unknown tool \"${call.name}\". Available: ${avail.joinToString()}", "未知工具（已忽略）")
                        status = StepStatus.DENIED
                    } else {
                        val perm = tool.permissionFor(call.args, permissionOf(tool), env)
                        var decision: UserDecision? = null
                        if (perm == Permission.ASK) {
                            step = step.copy(status = StepStatus.ASKING); update(step)
                            decision = callbacks.confirm(tool, call)
                            if (decision == UserDecision.ALWAYS_ALLOW) callbacks.onAlwaysAllowCall(tool, call)
                            step = step.copy(status = StepStatus.RUNNING); update(step)
                        }
                        if (!PermissionPolicy.mayRun(perm, decision)) {
                            result = ToolResult(false, if (perm == Permission.DENY) "Error: this tool is denied in the user's settings." else "Error: the user declined this action.",
                                if (perm == Permission.DENY) "设置中已拒绝" else "用户已拒绝")
                            status = StepStatus.DENIED
                        } else {
                            callbacks.beforeTool(tool, call)
                            result = try {
                                if (tool is SuspendTool) {
                                    // long-running tool (process_file) — progress goes into its card.
                                    val running = step
                                    tool.runSuspend(call.args, env) { p -> update(running.copy(result = p)) }
                                } else runTool { tool.run(call.args, env) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                // a wrong-argument error carries the tool's full signature.
                                val usage = if (t is IllegalArgumentException) "\nUsage: ${tool.promptLine}" else ""
                                ToolResult(false, "Error: ${t.message ?: t.javaClass.simpleName}$usage", (t.message ?: "执行失败").take(40))
                            }
                            status = if (result.ok) StepStatus.OK else StepStatus.ERROR
                            android.util.Log.i(AGENT_TAG, "step $calls: tool=${call.name} ok=${result.ok} ${System.currentTimeMillis() - stepStart}ms")
                            if (result.ok && tool.risk in CHANGES) callbacks.onWorkspaceChanged()
                            if (result.ok && call.name in WebVerify.WRITE_NAMES) noteWebWrite(call.args, webWritten)
                            // 4.0.2（A6）：读过外部内容后，web 的外发类调用要先问
                            if (result.ok && UntrustedText.isExternal(call.name)) env.untrusted = true
                            if (result.ok && tool.risk == ToolRisk.MEMORY) callbacks.onMemoryChanged()
                        }
                    }
                    cut?.let { k ->
                        if (result.ok) {
                            val path = Args.str(call.args, "path", "file", "file_path", "filename").orEmpty()
                            val appended = Args.bool(call.args, "append") == true
                            result = result.copy(
                                output = result.output + "\n" + AgentOutput.continueNote(path, k, appended),
                                summary = I18n.s(R.string.agent245_cut_saved, k.lines),
                            )
                        }
                    }
                    update(step.copy(result = result.summary, status = status, detail = result.output, plan = result.plan, images = result.images, files = result.files))
                    // the model's own text (cut at the end of its call), not a rewritten
                    // canonical block: it matches what the engine decoded, so the KV cache is kept.
                    msgs += PromptMessage(PromptMessage.ASSISTANT, rawCall(answer, call))
                    // 3.7.1 read 图片：图跟着这条工具结果给能看图的模型
                    msgs += PromptMessage(PromptMessage.USER, AgentPrompt.toolResponse(call.name, result), images = result.seeImages)
                }
            }
        }
    }

    /** appends [note] to the newest user-side message (a tool result or the request), or adds one. */
    private fun injectNote(msgs: MutableList<PromptMessage>, note: String) {
        val i = msgs.lastIndex
        if (i >= 0 && msgs[i].role == PromptMessage.USER) msgs[i] = msgs[i].copy(content = msgs[i].content.trimEnd() + "\n\n" + note.trim())
        else msgs += PromptMessage(PromptMessage.USER, note.trim())
        android.util.Log.i(AGENT_TAG, "user note injected (${note.length} chars)")
    }

    /** optional reference-file args per tool (inputs only — never output paths). */
    private val OPTIONAL_INPUTS = mapOf(GenerateImageTool.name to listOf("image", "init_image", "image_path", "path"))

    private fun dropMissingInputs(tool: String, args: kotlinx.serialization.json.JsonObject, env: ToolEnv): kotlinx.serialization.json.JsonObject {
        val keys = OPTIONAL_INPUTS[tool] ?: return args
        val drop = keys.filter { k ->
            val v = Args.primitive(args, k)?.trim() ?: return@filter false
            v.isEmpty() || runCatching { !env.sandbox.resolve(v).isFile }.getOrDefault(true)
        }
        if (drop.isEmpty()) return args
        android.util.Log.i(AGENT_TAG, "$tool: dropped missing optional input(s) $drop")
        return kotlinx.serialization.json.JsonObject(args.filterKeys { it !in drop })
    }

    /** Step limit hit: one last turn without tools for a summary (a stray call in it is dropped). */
    private suspend fun finishAtLimit(msgs: MutableList<PromptMessage>, fixed: Int, p: ParsedReply.Call, stop: AgentStop = AgentStop.MAX_STEPS): AgentOutcome {
        msgs += PromptMessage(PromptMessage.ASSISTANT, p.call.canonical())
        msgs += PromptMessage(PromptMessage.USER, AgentPrompt.STEP_LIMIT)
        fit(msgs, fixed)
        val turn = model.complete(msgs.toList()) { callbacks.onText(AgentCarry.join(carry, ToolCallParser.visibleText(it))) }
        val r = ToolCallParser.parse(answerOf(turn.text))
        var text = when (r) {
            is ParsedReply.Final -> turn.text
            is ParsedReply.Call -> r.before
            is ParsedReply.Malformed -> r.before
        }
        // nothing said at the limit → the newest tool results instead of an empty bubble.
        val said = if (r is ParsedReply.Final) r.text else text
        if (turn.error == null && said.isBlank()) text = closeThink(turn.text.takeIf { r is ParsedReply.Final }.orEmpty()) + fallbackAnswer(steps)
        if (carry.isNotBlank()) { text = AgentCarry.join(carry, text); carry = "" }
        return AgentOutcome(text, steps.toList(), stop, turn.error,
            transcript = msgs + PromptMessage(PromptMessage.ASSISTANT, answerOf(text).trim()))
    }

    /**
     * [note] added to the newest user message (a tool response or the request) rather than as
     * a new message, so roles still alternate (Gemma-style templates reject two user turns).
     */
    private fun nudge(msgs: MutableList<PromptMessage>, note: String) {
        val i = msgs.indexOfLast { it.role == PromptMessage.USER }
        if (i == msgs.lastIndex && i >= 0) msgs[i] = msgs[i].copy(content = msgs[i].content.trimEnd() + "\n" + note)
        else msgs += PromptMessage(PromptMessage.USER, note)
    }

    /** The model's reply as written (already cut after its call); the canonical block if it is empty. */
    private fun rawCall(answer: String, call: ToolCall): String = answer.trim().ifEmpty { call.canonical() }

    /** the raw output of an unreadable call attempt, in logcat-sized pieces. */
    private fun logRaw(attempt: Int, error: String, raw: String) {
        android.util.Log.w(AGENT_TAG, "unreadable call attempt $attempt ($error), raw ${raw.length} chars:")
        raw.chunked(3000).forEachIndexed { i, c -> android.util.Log.w(AGENT_TAG, "raw[$attempt.$i] $c") }
    }

    /** 流式时显示的文字：被藏起来的写文件调用换成「正在写 x · 第 N 行…」（4.0.1 第2包，以前看着像卡住）。 */
    private fun liveText(raw: String): String {
        val visible = ToolCallParser.visibleText(raw)
        val shown = AgentCarry.join(carry, visible)
        if (visible.length >= raw.length || !raw.startsWith(visible)) return shown
        val p = WriteProgress.of(raw.substring(visible.length)) ?: return shown
        return if (shown.isBlank()) p else shown.trimEnd() + "\n\n" + p
    }

    private fun noteWebWrite(args: kotlinx.serialization.json.JsonObject, into: MutableList<String>) {
        val path = Args.str(args, "path", "file", "file_path", "filename") ?: return
        val rel = runCatching { env.sandbox.relative(env.sandbox.resolve(path)) }.getOrNull() ?: return
        if (WebVerify.isWebFile(rel)) { into.remove(rel); into += rel }
    }

    /**
     * 试运行这次写过的网页（没有 [ToolEnv.preview]、没写网页、找不到入口页 = null）。清空 [written]。
     * [fixing]：有报错时还会交回模型修（卡片写「修复中」）。
     */
    private suspend fun verifyWeb(written: MutableList<String>, fixing: Boolean): Triple<String, PreviewReport, AgentStep>? {
        val pv = env.preview ?: return null
        if (written.isEmpty()) return null
        val entry = WebVerify.entryFor(written.toList()) { p -> runCatching { env.sandbox.resolve(p).isFile }.getOrDefault(false) }
        written.clear()
        entry ?: return null
        // 不用 publish：正在流出的回答留在屏幕上，卡片出现在它上面
        var step = AgentStep(tool = WebVerify.STEP_TOOL, title = "试运行 $entry", result = "试运行中…")
        steps += step; callbacks.onSteps(steps.toList())
        var report: PreviewReport? = null
        var failed: String? = null
        runTool {
            try { report = pv.check(env.sandbox.resolve(entry), env.sandbox.root) } catch (e: CancellationException) { throw e } catch (t: Throwable) { failed = t.message ?: t.javaClass.simpleName }
            ToolResult(true, "", "")
        }
        val r = report
        if (r == null) {
            android.util.Log.w(AGENT_TAG, "preview $entry failed: $failed")
            update(step.copy(result = "没能试运行", status = StepStatus.ERROR, detail = failed.orEmpty()))
            return null
        }
        android.util.Log.i(AGENT_TAG, "preview $entry: loaded=${r.loaded} errors=${r.errors.size}")
        step = step.copy(result = WebVerify.summary(r, fixing), status = if (r.errors.isEmpty()) StepStatus.OK else StepStatus.ERROR, detail = WebVerify.detail(entry, r),
            // 交付时卡片上带文件卡（打开 = 全屏预览）；还要交回去修时不带
            files = if (r.errors.isEmpty() || !fixing) listOf(entry) else emptyList())
        update(step)
        return Triple(entry, r, step)
    }

    private fun publish(s: AgentStep) {
        carry = ""
        steps += s; callbacks.onSteps(steps.toList())
        // the turn's text now lives on the step (above its card); the live text starts over.
        callbacks.onText("")
    }

    private fun update(s: AgentStep) {
        val i = steps.indexOfFirst { it.id == s.id }
        if (i >= 0) steps[i] = s else steps += s
        callbacks.onSteps(steps.toList())
    }

    /**
     * Keeps the prompt under [contextBudget]. 1.13.0 order (the old one dropped whole earlier turns
     * while their big tool outputs survived, so the model "forgot" what was just asked):
     *  1. tool outputs of earlier turns are shortened to their head ([EARLIER_KEEP] chars);
     *  2. the oldest tool outputs of this run are replaced by a stub;
     *  3. tool outputs of earlier turns are replaced by a stub;
     *  4. the oldest earlier rounds are dropped whole (a round = a user request and everything up to
     *     the next one), so the history never starts with an assistant turn or a tool response.
     * System prompt and the current request always stay.
     */
    private fun fit(msgs: MutableList<PromptMessage>, fixedIn: Int): Int {
        var fixed = fixedIn
        fun total() = msgs.sumOf { TokenEstimator.message(it.content) }
        if (total() <= contextBudget) return fixed
        val start = if (msgs.firstOrNull()?.role == PromptMessage.SYSTEM) 1 else 0
        val before = msgs.size
        fun isToolOut(m: PromptMessage) = m.role == PromptMessage.USER && m.content.startsWith("<tool_response>") && m.content != AgentPrompt.ELIDED
        // 1. shorten earlier turns' tool outputs
        for (i in start until (fixed - 1).coerceAtLeast(start)) {
            if (total() <= contextBudget) return fixed
            val m = msgs[i]
            if (isToolOut(m)) msgs[i] = m.copy(content = shortenToolOutput(m.content, EARLIER_KEEP))
        }
        // 2. this run's oldest outputs (2.1.7: never the newest one — the answer turn after a step
        // limit or an empty reply ends on a note, so "all but the last message" could stub it out)
        val newest = msgs.indexOfLast { isToolOut(it) }
        for (i in fixed until msgs.size - 1) {
            if (total() <= contextBudget) return fixed
            if (i == newest) continue
            val m = msgs[i]
            if (isToolOut(m)) msgs[i] = m.copy(content = AgentPrompt.ELIDED)
        }
        // 3. earlier turns' outputs → stub
        for (i in start until (fixed - 1).coerceAtLeast(start)) {
            if (total() <= contextBudget) return fixed
            val m = msgs[i]
            if (isToolOut(m)) msgs[i] = m.copy(content = AgentPrompt.ELIDED)
        }
        // 4. drop whole rounds, oldest first
        while (total() > contextBudget && fixed - start > 1) {
            msgs.removeAt(start); fixed--
            while (fixed - start > 1 && !isRequest(msgs[start])) { msgs.removeAt(start); fixed-- }
        }
        if (msgs.size != before) android.util.Log.i(AGENT_TAG, "fit dropped ${before - msgs.size} msgs")
        return fixed
    }

    private fun isRequest(m: PromptMessage) = m.role == PromptMessage.USER && !m.content.startsWith("<tool_response>")

    companion object {
        const val FORMAT_ERROR = "格式错误"
        /** step timing + raw-output log tag (adb logcat -s IrisAgent). */
        const val AGENT_TAG = "IrisAgent"
        /** Characters of an earlier turn's tool output kept before it is stubbed out. */
        const val EARLIER_KEEP = 600

        /** Head of a `<tool_response>` block, closed again, with a marker that text was cut. */
        fun shortenToolOutput(block: String, keep: Int): String {
            val body = block.removePrefix("<tool_response>").removeSuffix("</tool_response>").trim()
            if (body.length <= keep) return block
            return "<tool_response>\n" + body.take(keep).trimEnd() + "\n…(shortened to save context)\n</tool_response>"
        }
        private val CHANGES = setOf(ToolRisk.WRITE, ToolRisk.DELETE)

        const val FALLBACK_HEAD = "（模型没有给出回答，以下是工具找到的结果）"
        const val FALLBACK_MAX = 1500

        /** Raw turn text with an unclosed `<think>` closed, so text appended after it is the answer. */
        fun closeThink(raw: String): String {
            val t = raw.trimEnd()
            val open = t.lastIndexOf("<think>", ignoreCase = true)
            val close = t.lastIndexOf("</think>", ignoreCase = true)
            return when {
                open > close -> "$t\n</think>\n\n"
                t.isNotEmpty() -> "$t\n\n"
                else -> ""
            }
        }

        /**
         * what the user sees when the model said nothing after its tools: the newest
         * successful tool output (search hits with snippets, page text), header and truncation
         * notes removed, capped; or a short note naming the tools that ran.
         */
        fun fallbackAnswer(steps: List<AgentStep>): String {
            val last = steps.lastOrNull { it.status == StepStatus.OK && it.detail.isNotBlank() }
                ?: return "（模型没有给出回答。已运行：" + steps.joinToString("、") { it.title.ifBlank { it.tool } } + "。可以重试或换个问法。）"
            val body = last.detail.lines()
                .filterNot { it.startsWith("Search results for ") || it.startsWith("[TRUNCATED by the tool") || it.startsWith("Note: ") }
                .joinToString("\n").trim()
            val capped = if (body.length > FALLBACK_MAX) body.take(FALLBACK_MAX).trimEnd() + "…" else body
            return FALLBACK_HEAD + "\n\n" + capped
        }
    }
}

/** 2.7.4：静默重试时已显示正文的拼接（纯函数，单测）。 */
object AgentCarry {
    /**
     * [carry]（之前回合已流出的正文）放到 [shown] 的正文最前。[shown] 有「无开标签的 …</think>」时放在
     * 闭标签之后，免得被当成思考；其余情况放在最前（ThinkParser 把 <think> 前的文字算正文）。
     */
    fun join(carry: String, shown: String): String {
        val k = carry.trim()
        if (k.isEmpty()) return shown
        if (shown.isBlank()) return k
        val open = shown.indexOf("<think>", ignoreCase = true)
        val close = shown.indexOf("</think>", ignoreCase = true)
        if (close >= 0 && (open < 0 || open > close)) {
            val at = close + "</think>".length
            return shown.substring(0, at) + "\n\n" + k + "\n\n" + shown.substring(at).trimStart()
        }
        return k + "\n\n" + shown
    }
}
