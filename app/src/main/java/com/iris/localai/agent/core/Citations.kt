package com.iris.localai.agent.core

import com.iris.localai.agent.tools.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*

/**
 * D 引用链接: the sources of a web_search answer, read back from the reply's own tool steps
 * (the step detail is the numbered result list the model saw, local or online model alike), so
 * the answer's inline [1] markers become links and a compact 来源 row sits under the message.
 */
object Citations {
    data class Source(val n: Int, val title: String, val url: String) {
        val domain: String get() = domainOf(url)
    }

    private val ITEM = Regex("^(\\d{1,2})\\. (.+)$")
    private val URL_LINE = Regex("^\\s+(https?://\\S+)\\s*$")
    /** [1] / [1,2] / [1][2] / 【1】, not a markdown link ([1](…)) and not inside a word. */
    private val MARK = Regex("[ \\u00A0]?[\\[【]\\s*(\\d{1,2}(?:\\s*[,，、]\\s*\\d{1,2})*)\\s*[\\]】](?!\\()")
    private val FENCE = Regex("(?s)```.*?(```|$)|`[^`\\n]*`")

    fun fromSteps(steps: List<AgentStep>): List<Source> {
        val out = ArrayList<Source>()
        val seen = HashSet<String>()
        for (s in steps) {
            if ((s.tool != WebSearchTool.name && s.tool != WebTool.name) || s.status != StepStatus.OK) continue
            var title: String? = null
            for (line in s.detail.lineSequence()) {
                ITEM.matchEntire(line)?.let { title = it.groupValues[2].trim(); return@let }
                val u = URL_LINE.matchEntire(line)?.groupValues?.get(1)
                val t = title
                if (u != null && t != null) {
                    if (seen.add(u)) out += Source(out.size + 1, t.substringBeforeLast(" (").ifBlank { t }, u)
                    title = null
                }
            }
        }
        return out
    }

    /** [text] with each [n] that names a source turned into a superscript markdown link (code left alone). */
    fun linkify(text: String, sources: List<Source>): String {
        if (sources.isEmpty() || (text.indexOf('[') < 0 && text.indexOf('【') < 0)) return text
        val byN = sources.associateBy { it.n }
        val code = FENCE.findAll(text).map { it.range }.toList()
        return MARK.replace(text) { m ->
            if (code.any { m.range.first in it }) return@replace m.value
            val ns = m.groupValues[1].split(',', '，', '、').mapNotNull { it.trim().toIntOrNull() }
            if (ns.isEmpty() || ns.any { it !in byN }) m.value
            // 3.1.1: no space before the badge and a WORD JOINER in front of each one, so a badge
            // never wraps onto the next line by itself.
            else ns.joinToString("") { n -> JOIN + "[" + superscript(n) + "](" + byN.getValue(n).url + ")" }
        }
    }

    /** U+2060 WORD JOINER: no line break between the sentence and its citation badge. */
    const val JOIN = "\u2060"

    /** A link text that is a citation badge (¹, ¹², from [linkify]) → its number, else null. Pure. */
    fun markNumber(text: String): Int? {
        if (text.isEmpty() || text.length > 2) return null
        var n = 0
        for (ch in text) { val d = SUP.indexOf(ch); if (d < 0) return null; n = n * 10 + d }
        return n.takeIf { it > 0 }
    }

    private const val SUP = "⁰¹²³⁴⁵⁶⁷⁸⁹"

    fun superscript(n: Int): String = n.toString().map { SUP[it - '0'] }.joinToString("")

    fun domainOf(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.")
}
