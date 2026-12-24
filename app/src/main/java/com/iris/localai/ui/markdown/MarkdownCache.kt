package com.iris.localai.ui.markdown

import android.util.LruCache

/**
 * Parse results for finished messages, shared across the whole list. A message scrolled off
 * screen and back (LazyColumn disposes its composition) is not parsed again.
 */
object MarkdownCache {
    private val cache = LruCache<String, List<MdBlock>>(96)

    fun get(text: String): List<MdBlock> {
        cache.get(text)?.let { return it }
        val parsed = MarkdownParser.parse(text)
        cache.put(text, parsed)
        return parsed
    }
}

/**
 * Incremental parser for a message that is still streaming.
 *
 * Text only ever grows at the end, so everything before the last "safe" blank line is parsed
 * once and its block instances are reused; each new token only re-parses the tail. Reusing the
 * same instances lets Compose skip recomposing the blocks that did not change.
 *
 * A blank line is a safe split when no fenced code / $$ math block is open across it and the
 * next line is not indented (an indented line could be a lazy list continuation). Under those
 * conditions parse(a + "\n\n" + b) == parse(a) + parse(b) for [MarkdownParser].
 */
class IncrementalMarkdown {
    private var stableLen = 0
    private var stableSource = ""
    private var stableBlocks: List<MdBlock> = emptyList()

    fun parse(raw: String): List<MdBlock> {
        val text = if (raw.indexOf('\r') >= 0) raw.replace("\r\n", "\n") else raw
        if (stableLen > text.length || !text.startsWith(stableSource)) reset()

        val split = text.lastIndexOf("\n\n")
        if (split > stableLen) {
            val segStart = if (stableLen == 0) 0 else stableLen + 2
            if (segStart <= split) {
                val segment = text.substring(segStart, split)
                val next = text.getOrNull(split + 2)
                // Only advance when the line after the blank is known and not indented.
                if (next != null && next != ' ' && next != '\t' && next != '\n' && balanced(segment)) {
                    stableBlocks = stableBlocks + MarkdownParser.parse(segment)
                    stableLen = split
                    stableSource = text.substring(0, split)
                }
            }
        }
        val tailStart = if (stableLen == 0) 0 else stableLen + 2
        val tail = if (tailStart >= text.length) "" else text.substring(tailStart)
        val shown = if (balanced(tail)) StreamTail.tidy(tail) else tail
        return if (shown.isBlank()) stableBlocks else stableBlocks + MarkdownParser.parse(shown)
    }

    private fun reset() {
        stableLen = 0
        stableSource = ""
        stableBlocks = emptyList()
    }

    /** True when [segment] closes every code fence and $$ block it opens. Mirrors the parser's rules. */
    private fun balanced(segment: String): Boolean {
        var fence: String? = null
        var math = false
        for (line in segment.split('\n')) {
            val t = line.trim()
            val open = fence
            if (open != null) {
                if (MarkdownParser.closesFence(line, open)) fence = null
                continue
            }
            if (math) {
                if (t == "$$") math = false
                continue
            }
            val m = FENCE.matchEntire(line)
            when {
                m != null -> fence = m.groupValues[1]
                t == "$$" -> math = true
            }
        }
        return fence == null && !math
    }

    private companion object {
        val FENCE = Regex("^\\s{0,3}(`{3,}|~{3,})\\s*([^`\\s]*).*$")
    }
}

/**
 * 4.0.0 Beta6 第7包：生成中的尾巴先「补齐」再解析，避免 Markdown 符号一闪：
 * - 最后一行只有一个还没写完的标记（`**`、`-`、`#`、`1.` 等）时先不显示这一行；
 * - 最后一段里 `**` 没配对时临时补上收尾，粗体从一开始就是粗体，不会先露出 `**` 再整段变粗重排；
 * - 行内代码反引号没配对时同理。
 * 只作用于显示，不改消息原文；不在代码块 / 公式块里时才处理。Pure.
 */
object StreamTail {
    private val LONE_MARKER = Regex("""^\s*(\*{1,3}|_{1,2}|[-+]|#{1,6}|\d{1,3}[.)]?|>)\s*$""")

    fun tidy(tail: String): String {
        if (tail.isEmpty() || insideBlock(tail)) return tail
        var t = tail
        val nl = t.lastIndexOf('\n')
        val last = t.substring(nl + 1)
        if (LONE_MARKER.matches(last)) t = t.substring(0, nl + 1)
        val paraStart = t.lastIndexOf("\n\n").let { if (it < 0) 0 else it + 2 }
        val para = t.substring(paraStart)
        if (para.isBlank()) return t
        // 行内代码
        if (para.count { it == '`' } % 2 == 1 && !para.trimStart().startsWith("```")) return t + "`"
        val stars = Regex("""(?<!\\)\*\*""").findAll(para.replace(Regex("`[^`]*`"), "")).count()
        if (stars % 2 == 1) {
            return if (t.endsWith("**")) t.dropLast(2) else t.trimEnd(' ') + "**"
        }
        return t
    }

    /** True when an unclosed ``` fence or $$ block is open: leave the tail as is. */
    private fun insideBlock(t: String): Boolean {
        var fence = false; var math = false
        for (line in t.split('\n')) {
            val x = line.trim()
            if (!math && (x.startsWith("```") || x.startsWith("~~~"))) fence = !fence
            else if (!fence && x == "$$") math = !math
        }
        return fence || math
    }
}
