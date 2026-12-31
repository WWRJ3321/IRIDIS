package com.iris.localai.live

import com.iris.localai.translate.LangDetect
import com.iris.localai.translate.TransLang

/**
 * 4.0.0 Beta4 第 2 包：同声翻译的纯逻辑（单测 V4000020Test）——方向判断、选哪个翻译引擎、
 * 定稿句排队（积压时合并，翻译永远不拖慢识别）、悬浮窗里文字的裁剪。
 * 灵感来自 PR #35（hidektkt 的投屏翻译），这里是自己的实现。
 */
object LiveTranslate {

    enum class Direction { AUTO, ZH_EN, EN_ZH;
        fun next(): Direction = entries[(ordinal + 1) % entries.size]
    }

    enum class Source { MIC, PLAYBACK }

    enum class Engine { OFFLINE, MODEL, NONE }

    /** AudioPlaybackCapture 从 Android 10 起才有。 */
    fun canCapturePlayback(sdk: Int): Boolean = sdk >= 29

    private fun isCjk(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c in '\uF900'..'\uFAFF' ||
        c in '\u3040'..'\u30FF' || c in '\uAC00'..'\uD7AF'

    fun hasCjk(text: String): Boolean = text.any(::isCjk)

    /**
     * 自动：是中文（汉字至少占拉丁字母的 1/4，见 [LangDetect.detect]）→ 译成英文，否则 → 译成中文。
     * 手动锁定的方向优先。
     */
    fun target(text: String, dir: Direction): TransLang = when (dir) {
        Direction.ZH_EN -> TransLang.EN
        Direction.EN_ZH -> TransLang.ZH
        Direction.AUTO -> if (hasCjk(text) && LangDetect.detect(text) == TransLang.ZH) TransLang.EN else TransLang.ZH
    }

    fun source(target: TransLang): TransLang = if (target == TransLang.ZH) TransLang.EN else TransLang.ZH

    /** 识别时给语音模型的语言提示：锁定方向时告诉它说的是哪种话。 */
    fun asrLanguage(dir: Direction): String = when (dir) { Direction.AUTO -> "auto"; Direction.ZH_EN -> "zh"; Direction.EN_ZH -> "en" }

    /**
     * 选翻译引擎：装了这个方向的离线包（快、不占模型）优先；否则用已加载的对话模型（它正忙着别的回复时不抢）；都没有 = 只显示原文。
     */
    fun engine(packInstalled: Boolean, modelReady: Boolean, modelBusy: Boolean): Engine = when {
        packInstalled -> Engine.OFFLINE
        modelReady && !modelBusy -> Engine.MODEL
        else -> Engine.NONE
    }

    /** 两句接起来：中文之间不加空格，其它加一个。 */
    fun joinSentences(a: String, b: String): String = when {
        a.isEmpty() -> b
        b.isEmpty() -> a
        isCjk(a.last()) || isCjk(b.first()) || a.last() in "，。！？、；：" -> a + b
        else -> "$a $b"
    }

    /** 一句等待翻译的定稿。 */
    data class Item(val id: Int, val text: String, val target: TransLang, val merged: List<Int> = listOf(id))

    /**
     * 定稿句队列。翻译比说话慢时句子会积压：取的时候把排在前面、同一目标语言的几句合成一句一起译（最多 [mergeChars] 字），
     * 积压超过 [maxPending] 句就丢最旧的（它们仍显示原文），保证字幕跟得上。线程安全。
     */
    class Queue(private val maxPending: Int = 6, private val mergeChars: Int = 240) {
        private val items = ArrayDeque<Item>()
        private val dropped = ArrayList<Int>()

        @Synchronized fun offer(item: Item) {
            items.addLast(item)
            while (items.size > maxPending) dropped += items.removeFirst().merged
        }

        /** 被挤掉、不再翻译的句子 id（取走即清空）。 */
        @Synchronized fun takeDropped(): List<Int> = dropped.toList().also { dropped.clear() }

        @Synchronized fun take(): Item? {
            var first = items.removeFirstOrNull() ?: return null
            while (true) {
                val next = items.firstOrNull() ?: break
                if (next.target != first.target || first.text.length + next.text.length > mergeChars) break
                items.removeFirst()
                first = first.copy(text = joinSentences(first.text, next.text), merged = first.merged + next.merged)
            }
            return first
        }

        @Synchronized fun size(): Int = items.size
        @Synchronized fun clear() { items.clear(); dropped.clear() }
    }

    /** 一行字幕：原文定稿 + 译文（[translation] 为 null = 还没译 / 不译）。 */
    data class Line(val id: Int, val source: String, val translation: String? = null)

    /**
     * 悬浮窗里显示的内容：最近 [keep] 句定稿（译文区显示最后 3 句）+ 正在说的暂定句。线程安全。
     */
    class Board(private val keep: Int = 8) {
        private val lines = ArrayList<Line>()
        private var tentative = ""
        private var nextId = 1

        @Synchronized fun add(source: String): Int {
            val id = nextId++
            lines += Line(id, source)
            while (lines.size > keep) lines.removeAt(0)
            tentative = ""
            return id
        }

        @Synchronized fun setTentative(t: String) { tentative = t }

        /** 字幕按先进先出滚动，让整段译文随最后一个仍可见的源句一起离开。 */
        @Synchronized fun translate(ids: List<Int>, text: String) {
            val last = lines.indexOfLast { it.id in ids }
            if (last < 0) return
            for (i in 0..last) if (lines[i].id in ids) {
                lines[i] = lines[i].copy(translation = if (i == last) text else "")
            }
        }

        @Synchronized fun clear() { lines.clear(); tentative = "" }

        /** 原文区：定稿句接上暂定句。 */
        @Synchronized fun sourceText(): String = lines.fold("") { acc, l -> joinSentences(acc, l.source) }.let { joinSentences(it, tentative) }

        /** 译文区：最后 [n] 句译文（每句一行，合并的几句只显示一次）。 */
        @Synchronized fun translationText(n: Int = 3): String =
            lines.mapNotNull { it.translation }.filter { it.isNotBlank() }.takeLast(n).joinToString("\n")

        @Synchronized fun lastTranslation(): String = lines.lastOrNull { !it.translation.isNullOrBlank() }?.translation.orEmpty()

        @Synchronized fun isEmpty(): Boolean = lines.isEmpty() && tentative.isEmpty()
    }

    /**
     * 只留末尾能放进 [units] 宽度的字（中日韩字按 2、其它按 1 算，约等于半个字号宽一份）；从中间截断时尽量在词或句子边界开始。
     * 用来让原文区只显示最后两行左右，不必让 TextView 滚动。
     */
    fun tail(text: String, units: Int): String {
        if (units <= 0) return ""
        var used = 0
        var i = text.length
        while (i > 0) {
            val w = if (isCjk(text[i - 1])) 2 else 1
            if (used + w > units) break
            used += w; i--
        }
        if (i == 0) return text
        // 在开头附近找一个边界（空格 / 标点），找不到就硬截
        val cut = text.substring(i)
        val b = cut.indexOfFirst { it == ' ' || it in "，。！？、；：,.!?;:" }
        return if (b in 0 until minOf(12, cut.length - 1)) cut.substring(b + 1).trimStart() else cut
    }

    /** 宽 [widthPx] 的 [lines] 行、字号 [textPx] 大约能放多少单位（见 [tail]）。 */
    fun unitsFor(widthPx: Int, textPx: Float, lines: Int): Int =
        if (textPx <= 0f) 0 else ((widthPx / (textPx * 0.5f)).toInt() * lines * 9 / 10)
}
