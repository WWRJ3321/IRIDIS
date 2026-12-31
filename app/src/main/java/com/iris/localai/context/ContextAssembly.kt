package com.iris.localai.context

import com.iris.localai.data.TurnRefs
import com.iris.localai.memory.MemoryItem
import com.iris.localai.memory.MemoryRecall
import com.iris.localai.util.ContextPlanner
import com.iris.localai.util.TokenEstimator
import com.iris.localai.util.io.Attachments
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.ContextStrategy
import com.iris.localai.data.Conversation
import com.iris.localai.data.Role
import com.iris.localai.engine.PromptMessage
import com.iris.localai.memory.MemoryPrompt
import com.iris.localai.util.CtxMessage
import com.iris.localai.util.thinking.ThinkParser

/**
 * what goes in front of the context planner. Pure, unit-tested:
 *  - the active history (after a manual break, error / empty replies left out, thinking stripped);
 *  - in 智能体 mode an assistant message carries its tool steps rolled up, one line each, so the
 *    next turn knows what was already done (the 1.9.0 gap);
 *  - a compaction summary replaces the folded messages;
 *  - the frozen long-term-memory block joins the system prompt; 2.3: the summary leads the history.
 */
object ContextAssembly {

    fun active(messages: List<ChatMessage>, startAfterId: String?, withTools: Boolean, vision: Boolean = false): List<CompactMsg> {
        var list = messages
        if (startAfterId != null) {
            val i = list.indexOfFirst { it.id == startAfterId }
            if (i >= 0) list = list.drop(i + 1)
        }
        return list
            // an assistant reply with a notice-type error but real text stays in history.
            .filter { (it.error == null || (it.role == Role.ASSISTANT && it.content.isNotBlank())) && (it.content.isNotBlank() || it.attachments.isNotEmpty() || it.refs.isNotEmpty() || (withTools && it.agentSteps.isNotEmpty())) }
            .map { m ->
                CompactMsg(
                    m.id,
                    if (m.role == Role.USER) CompactMsg.USER else CompactMsg.ASSISTANT,
                    // attached text files ride along with the user's words.
                    if (m.role == Role.USER) TurnRefs.userText(m.content, Attachments.promptBlock(m.attachments, vision), m.refs) else ThinkParser.stripForHistory(m.content),
                    if (m.role == Role.ASSISTANT) m.agentSteps else emptyList(),
                )
            }
            .filterNot { !it.isUser && it.text.isBlank() && (!withTools || it.steps.isEmpty()) }
    }

    /** D: [blocks] (message id → block the planner attaches) counted into each message's estimate. */
    fun withExtras(active: List<CompactMsg>, blocks: Map<String, String>): List<CompactMsg> =
        if (blocks.isEmpty()) active else active.map { m ->
            blocks[m.id]?.takeIf { it.isNotBlank() }?.let { m.copy(extraTokens = TokenEstimator.estimate(it) + 2) } ?: m
        }

    /** Messages the planner still sees (the compacted part left out). */
    fun forPlanner(active: List<CompactMsg>, state: CompactState?, withTools: Boolean): List<CtxMessage> =
        Compactor.remaining(state, active).map { CtxMessage(it.id, it.role, it.promptText(withTools)) }

    /**
     * Base system prompt + memory, blank parts left out. 2.3: the compaction summary is no longer
     * part of it (see [lead]): the system prompt stays byte-identical across a compaction, so the
     * engines keep its KV cache.
     */
    fun system(base: String, memoryBlock: String): String = listOf(
        base.trim(),
        memoryBlock.trim(),
    ).filter { it.isNotEmpty() }.joinToString("\n\n")

    /** the compaction summary, placed in front of the remaining history (ContextRequest.lead). */
    fun lead(state: CompactState?, recall: Boolean = false): String =
        state?.let { Compactor.render(it) + if (recall) "\n" + RECALL_HINT else "" }.orEmpty()

    /** pi-vcc: after a compaction the original messages stay searchable — say how. */
    const val RECALL_HINT = "早期细节用 recall 查，勿重做已完成项。"

    /**
     * Whether automatic compaction runs for this reply. 2.2.9 E: one switch 「快满时自动整理」; 对话 only
     * under 按 token 预算 (a strategy picked in 开发者选项 keeps managing the window as before).
     */
    fun autoAllowed(agentMode: Boolean, strategy: ContextStrategy, autoCompact: Boolean): Boolean =
        autoCompact && (agentMode || strategy == ContextStrategy.TOKEN_BUDGET)

    /** E: a strategy other than 按 token 预算 was chosen in 开发者选项 → 「已由开发者选项接管」. */
    fun devTakeover(strategy: ContextStrategy): Boolean = strategy != ContextStrategy.TOKEN_BUDGET
    /** 只有对话模式被接管（[autoAllowed]：智能体模式仍按「快满时自动整理」），文案说清这一点；6 语言。 */
    val TAKEOVER: String get() = com.iris.localai.I18n.s(com.iris.localai.R.string.ctx27_takeover)

    /** The memory block for a conversation: its frozen ABOUT + PREF snapshot (2.2.9), capped to the window. */
    fun memoryBlock(conv: Conversation, inject: Boolean, contextTokens: Int, epoch: Int = 0): String =
        if (!inject || conv.memoryEpoch != epoch) "" else MemoryPrompt.frozen(conv.memorySnapshot.orEmpty(), MemoryPrompt.budget(contextTokens))

    /**
     * C: the relevant FACT items for the user message [query], put in front of that message
     * (not the system prompt). Half the memory budget; "" when nothing matches.
     */
    fun turnMemory(items: List<MemoryItem>, query: String, contextTokens: Int, exclude: Set<String> = emptySet()): String =
        MemoryRecall.turnBlock(items, query, MemoryPrompt.budget(contextTokens) / 2, exclude)

    /** Prompt messages of the base system + planner output, for tests and the agent prompt. */
    fun prompt(system: String, history: List<CtxMessage>, lead: String = ""): List<PromptMessage> =
        (if (system.isBlank()) emptyList() else listOf(PromptMessage(PromptMessage.SYSTEM, system))) +
            ContextPlanner.withLead(history.map { PromptMessage(it.role, it.content) }, lead)
}
