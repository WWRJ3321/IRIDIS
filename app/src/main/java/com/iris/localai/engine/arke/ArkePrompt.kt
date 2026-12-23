package com.iris.localai.engine.arke

import com.iris.localai.engine.PromptMessage

/**
 * Spark X2.6 chat template (tokenizer.chat_template of the GGUF), built straight as token ids:
 *   <s><|System|>\n you are a helpful assistant.[effort note][\n\n first system message]</s>
 *   <s><|User|>…</s>   <s><|Bot|></think>…</s>   (earlier replies carry no reasoning)
 *   <s><|Bot|><think>   (thinking on)   /   <s><|Bot|></think>   (thinking off)
 * Pure; unit-tested against the template text.
 */
object ArkePrompt {
    const val DEFAULT_SYSTEM = "you are a helpful assistant."
    private const val EFFORT_NOTE = "\n`thinking_effort` guides on how much to think in your thinking channel (not including the response channel), supported values include `low` and `high`.\nNow the system is invoked with `thinking_effort="

    /** IRIDIS effort (0 default, 1 low, 2 mid, 3 high) → Spark's two levels. */
    fun effort(level: Int): String = if (level == 1) "low" else "high"

    /** the system block's text (after `<|System|>`). */
    fun systemText(history: List<PromptMessage>, thinking: Boolean, effortLevel: Int): String {
        val sb = StringBuilder("\n").append(DEFAULT_SYSTEM)
        if (thinking) sb.append(EFFORT_NOTE).append(effort(effortLevel)).append("`.")
        val first = history.firstOrNull()?.takeIf { it.role == PromptMessage.SYSTEM }?.content.orEmpty()
        if (first.isNotEmpty()) sb.append("\n\n").append(first)
        return sb.toString()
    }

    fun build(tok: (String) -> IntArray, history: List<PromptMessage>, thinking: Boolean, effortLevel: Int): IntArray {
        val out = ArrayList<Int>(256)
        fun add(a: IntArray) { for (x in a) out.add(x) }
        out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.SYSTEM)
        add(tok(systemText(history, thinking, effortLevel)))
        out.add(ArkeTokenizer.EOS)
        history.forEachIndexed { i, m ->
            when (m.role) {
                PromptMessage.SYSTEM -> if (i > 0) {
                    out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.SYSTEM); add(tok("\n" + m.content)); out.add(ArkeTokenizer.EOS)
                }
                PromptMessage.ASSISTANT -> {
                    out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.BOT); out.add(ArkeTokenizer.END_THINK)
                    add(tok(stripThinking(m.content))); out.add(ArkeTokenizer.EOS)
                }
                "tool" -> {
                    out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.TOOL)
                    add(tok("<tool_response>" + m.content + "</tool_response>")); out.add(ArkeTokenizer.EOS)
                }
                else -> { out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.USER); add(tok(m.content)); out.add(ArkeTokenizer.EOS) }
            }
        }
        out.add(ArkeTokenizer.BOS); out.add(ArkeTokenizer.BOT)
        out.add(if (thinking) ArkeTokenizer.THINK else ArkeTokenizer.END_THINK)
        return out.toIntArray()
    }

    /** earlier replies go back without their reasoning (the template drops it too). */
    fun stripThinking(text: String): String {
        val end = text.lastIndexOf("</think>")
        val body = if (end >= 0) text.substring(end + "</think>".length) else if (text.startsWith("<think>")) "" else text
        return body.trimStart()
    }

    /**
     * drops the oldest turns (keeping a leading system message and the last user turn) until [fits] says yes.
     * Returns the history and how many messages were dropped; null = even the last turn alone does not fit.
     */
    fun fit(history: List<PromptMessage>, fits: (List<PromptMessage>) -> Boolean): Pair<List<PromptMessage>, Int>? {
        if (fits(history)) return history to 0
        val head = history.takeWhile { it.role == PromptMessage.SYSTEM }.take(1)
        val body = history.drop(head.size).toMutableList()
        var dropped = 0
        while (body.size > 1) {
            body.removeAt(0); dropped++
            while (body.size > 1 && body.first().role != PromptMessage.USER) { body.removeAt(0); dropped++ }
            val h = head + body
            if (fits(h)) return h to dropped
        }
        return null
    }

    /** tokens shared at the start of [a] and [b]. */
    fun common(a: IntArray, aLen: Int, b: IntArray): Int {
        val n = minOf(aLen, b.size)
        var i = 0
        while (i < n && a[i] == b[i]) i++
        return i
    }
}
