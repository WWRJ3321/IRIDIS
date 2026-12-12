package com.iris.localai.voice

/**
 * 3.6.0 语音输入热词（RJ 12-13 计划）：用户在 设置 › 语音 › 识别 里列一些词（人名、术语、产品名），
 * 识别出来的文字里「读音一样 / 很像、字不一样」的那一段，换成用户写的词。
 *
 * 为什么不用引擎自带的热词：本机用的 SenseVoice / Paraformer 是离线非流式模型，sherpa-onnx 的 hotwords
 * 只对 transducer（modified_beam_search）有效；所以在出字之后按拼音纠正，所有识别模型都能用。
 *
 * 纯 JVM（单测）：读音由调用方传进来（[Pinyin]，App 里用系统 ICU 的 Han-Latin），这里只管比对和替换。
 */
object Hotwords {
    /** 最多认多少个热词、每个多长（字符）。 */
    const val MAX_WORDS = 200
    const val MIN_LEN = 2
    const val MAX_LEN = 24

    /** 一个汉字 → 不带声调的小写拼音（如 "zhong"）；不是汉字 / 查不到 → null。 */
    fun interface Pinyin { fun of(ch: Char): String? }

    /** 设置里的原文 → 热词列表：按换行、逗号、顿号、分号拆开，去空白、去重，长度 2–24，最多 200 个。 */
    fun parse(raw: String): List<String> =
        raw.split('\n', ',', '，', '、', ';', '；')
            .map { it.trim() }
            .filter { it.length in MIN_LEN..MAX_LEN }
            .distinct()
            .take(MAX_WORDS)

    /** 设置里显示的数量。 */
    fun count(raw: String): Int = parse(raw).size

    /**
     * 声母 / 韵母的近音归一（南方口音和识别常见混淆）：zh=z、ch=c、sh=s、n=l、
     * 后鼻音 ing/eng/ang → in/en/an。只用于三个字及以上的热词（两个字的只认同音，免得误改常用词）。
     */
    fun fuzzy(py: String): String {
        var s = py
        s = when {
            s.startsWith("zh") -> "z" + s.substring(2)
            s.startsWith("ch") -> "c" + s.substring(2)
            s.startsWith("sh") -> "s" + s.substring(2)
            s.startsWith("n") && !s.startsWith("ng") -> "l" + s.substring(1)
            else -> s
        }
        if (s.endsWith("ing")) s = s.dropLast(3) + "in"
        else if (s.endsWith("eng")) s = s.dropLast(3) + "en"
        else if (s.endsWith("ang")) s = s.dropLast(3) + "an"
        return s
    }

    private fun isHan(c: Char): Boolean = c in '\u4e00'..'\u9fff' || c in '\u3400'..'\u4dbf'

    /**
     * 按热词纠正 [text]。长的热词先匹配；同一段只换一次；原文本来就是热词的不动。
     * 中文热词：等长窗口里每个字要么相同、要么读音相同（三字及以上允许近音），且至少一个字是汉字。
     * 英文 / 数字热词：不分大小写、按词边界，换成热词的写法（如 iridis → IRIDIS）。
     */
    fun apply(text: String, words: List<String>, py: Pinyin): String {
        if (text.isEmpty() || words.isEmpty()) return text
        var out = text
        for (w in words.sortedByDescending { it.length }) {
            out = if (w.any(::isHan)) replaceHan(out, w, py) else replaceLatin(out, w)
        }
        return out
    }

    private fun replaceLatin(text: String, w: String): String {
        val re = Regex("(?<![A-Za-z0-9])" + Regex.escape(w) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
        return re.replace(text) { w }
    }

    private fun replaceHan(text: String, w: String, py: Pinyin): String {
        val n = w.length
        if (text.length < n) return text
        val loose = n >= 3
        val target = Array(n) { i -> py.of(w[i])?.let { if (loose) fuzzy(it) else it } }
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (i + n <= text.length && matches(text, i, w, target, loose, py)) {
                sb.append(w); i += n
            } else {
                sb.append(text[i]); i++
            }
        }
        return sb.toString()
    }

    private fun matches(text: String, at: Int, w: String, target: Array<String?>, loose: Boolean, py: Pinyin): Boolean {
        var same = 0
        for (k in w.indices) {
            val a = text[at + k]
            val b = w[k]
            if (a == b) { same++; continue }
            if (!isHan(a) || !isHan(b)) return false
            val t = target[k] ?: return false
            val p = py.of(a)?.let { if (loose) fuzzy(it) else it } ?: return false
            if (p != t) return false
        }
        return same < w.length // 原文就是热词：不算（也不用换）
    }
}
