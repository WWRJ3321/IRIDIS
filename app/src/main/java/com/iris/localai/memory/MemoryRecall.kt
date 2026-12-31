package com.iris.localai.memory

import com.iris.localai.knowledge.KbQuery
import com.iris.localai.knowledge.KbTokenizer
import com.iris.localai.util.TokenEstimator
import kotlin.math.ln

/**
 * C: memory by relevance. ABOUT + PREF always (newest first; over budget the oldest go),
 * frozen into the system prompt before the first answer; FACT chosen by BM25 against the current
 * question and attached to that user message (like knowledge snippets), so the prefix stays put. Pure.
 */
object MemoryRecall {
    const val ABOUT = "【关于用户】"
    const val PREF = "【用户偏好】"
    const val FACTS = "【相关记忆】"
    /** Facts attached to one turn at most. 4.0.0 Beta7 第9包（A4）：5 → 3。 */
    const val MAX_FACTS = 3

    private fun line(i: MemoryItem) = "- " + i.text
    private fun cost(i: MemoryItem) = TokenEstimator.estimate(line(i)) + 1

    /** ABOUT + PREF, newest first, within [maxTokens] (the oldest are dropped). */
    fun fixed(items: List<MemoryItem>, maxTokens: Int): List<MemoryItem> {
        var left = maxTokens - TokenEstimator.estimate("$ABOUT\n$PREF\n${MemoryPrompt.NOTE}")
        val out = ArrayList<MemoryItem>()
        for (i in items.filter { it.kind != MemoryItem.Kind.FACT }.sortedByDescending { it.updatedAt }) {
            val c = cost(i)
            if (c > left) continue
            out += i; left -= c
        }
        return out
    }

    /**
     * 4.0.0 Beta7 第9包（A5）：覆盖度门槛（参考知识库 [com.iris.localai.knowledge.KbChat.relevant]，从宽）：
     * 问题里至少 2 个不同的词出现在这条里；或只命中 1 个词但占问题的一半以上（短问题）；或问题里一个整词（≥3 字 / 英文词）原样出现在这条里。
     * 只共一个二字词（问「手机怎么截图」碰上「我的手机号是…」）不再带上。Pure.
     */
    fun covers(fact: String, query: String): Boolean {
        val q = KbQuery.meaningful(query).distinct()
        if (q.isEmpty()) return false
        val have = KbTokenizer.tokens(fact).toHashSet()
        val matched = q.count { it in have }
        if (matched >= 2) return true
        if (matched == 0) return false
        // 只命中一个词：短问题（命中占一半以上，如「我住哪」）或问题里的整词原样出现才算
        return matched * 2 >= q.size || KbQuery.phrases(query).any { p -> fact.contains(p, ignoreCase = true) }
    }

    /** FACT items scored by BM25 against [query] (best first, score > 0 and passing [covers] only). */
    fun scoreFacts(items: List<MemoryItem>, query: String): List<Pair<MemoryItem, Double>> {
        val facts = items.filter { it.kind == MemoryItem.Kind.FACT }
        val q = KbQuery.meaningful(query).distinct()
        if (q.isEmpty() || facts.isEmpty()) return emptyList()
        val tf = facts.map { f -> KbTokenizer.tokens(f.text).groupingBy { it }.eachCount() }
        val len = tf.map { it.values.sum() }
        val avg = len.average().coerceAtLeast(1.0)
        val df = HashMap<String, Int>().also { d -> tf.forEach { m -> m.keys.forEach { d[it] = (d[it] ?: 0) + 1 } } }
        val n = facts.size.toDouble()
        return facts.indices.mapNotNull { i ->
            var s = 0.0
            for (t in q) {
                val f = tf[i][t] ?: continue
                val d = df.getValue(t)
                s += ln(1 + (n - d + 0.5) / (d + 0.5)) * f * 2.2 / (f + 1.2 * (0.25 + 0.75 * len[i] / avg))
            }
            if (s > 0 && covers(facts[i].text, query)) facts[i] to s else null
        }.sortedWith(compareByDescending<Pair<MemoryItem, Double>> { it.second }.thenByDescending { it.first.updatedAt })
    }

    /** Relevant FACT items for [query] within [maxTokens]; [exclude] = texts already in a kept block (A4: not repeated). */
    fun facts(items: List<MemoryItem>, query: String, maxTokens: Int, exclude: Set<String> = emptySet()): List<MemoryItem> {
        var left = maxTokens - TokenEstimator.estimate(FACTS)
        val out = ArrayList<MemoryItem>()
        for ((i, _) in scoreFacts(items, query)) {
            if (i.text in exclude) continue
            if (out.size >= MAX_FACTS) break
            val c = cost(i)
            if (c > left) continue
            out += i; left -= c
        }
        return out
    }

    /** ABOUT + PREF always, then FACTs relevant to [query]; all within [maxTokens]. */
    fun select(items: List<MemoryItem>, query: String, maxTokens: Int): List<MemoryItem> {
        val fixed = fixed(items, maxTokens)
        val used = TokenEstimator.estimate(block(fixed))
        return fixed + facts(items, query, maxTokens - used)
    }

    /** "【关于用户】…\n【用户偏好】…\n【相关记忆】…" (sections in that order, items in the given order). */
    fun block(selected: List<MemoryItem>): String = listOf(
        ABOUT to MemoryItem.Kind.ABOUT, PREF to MemoryItem.Kind.PREF, FACTS to MemoryItem.Kind.FACT,
    ).mapNotNull { (label, k) ->
        selected.filter { it.kind == k }.takeIf { it.isNotEmpty() }?.joinToString("\n", "$label\n") { line(it) }
    }.joinToString("\n")

    /** The block put in front of the current user message ("" when nothing is relevant). */
    fun turnBlock(items: List<MemoryItem>, query: String, maxTokens: Int, exclude: Set<String> = emptySet()): String {
        val f = facts(items, query, maxTokens, exclude)
        return if (f.isEmpty()) "" else block(f) + "\n" + MemoryPrompt.TURN_NOTE
    }
}

/**
 * 4.0.0 Beta7 第9包（A4）：「相关记忆」块和知识库块一样只留最近 [KEEP_TURNS] 条用户消息的，跨轮不重复同一条。Pure.
 */
object MemoryTurns {
    const val KEEP_TURNS = 2

    /** 进提示的记忆块：[userIds]（旧→新）里最近 [KEEP_TURNS] 条有非空块的。 */
    fun kept(userIds: List<String>, blocks: Map<String, String>): Map<String, String> =
        userIds.takeLast(KEEP_TURNS).mapNotNull { id -> blocks[id]?.takeIf { it.isNotEmpty() }?.let { id to it } }.toMap()

    /** 给 [currentId] 选记忆时要跳过的条目：同一窗口里其它保留块已带上的。 */
    fun exclude(userIds: List<String>, blocks: Map<String, String>, currentId: String): Set<String> =
        kept(userIds, blocks).filterKeys { it != currentId }.values.flatMap { texts(it) }.toSet()

    /** 一个块里的条目文字（「- 」开头的行）。 */
    fun texts(block: String): List<String> = block.lines().filter { it.startsWith("- ") }.map { it.removePrefix("- ") }
}
