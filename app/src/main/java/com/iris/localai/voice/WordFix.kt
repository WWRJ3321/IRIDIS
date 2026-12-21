package com.iris.localai.voice

import kotlin.math.ln

/**
 * 4.0.0 Beta3（RJ 12-21 18:41「可以」）：语音输入松手后，按常用词库把「读音一样、字错了」的词改回来
 * （以经→已经、我门→我们、觉的→觉得）。不用模型，一句话几毫秒。读音差得远的（鸡缸→鸡蛋）改不了。
 *
 * 做法：对每段连续汉字做一次最优切词（词频越高越好）。原文切不成词的地方，可以换成「拼音完全相同、
 * 至少有一个字没变、而且常用」的词，但要扣分（[PENALTY]），所以只有原文明显不通时才会换。
 * 被换掉的字本身是生僻字（[GUARD_CHAR] 以下，多半是专有名词，如「骁龙」）的不换；用户热词当成很常用的词，不会被改。
 *
 * 词库：jieba dict.txt（MIT，assets/licenses/mit-jieba.txt），只留 1–4 个汉字、词频 ≥3 的 30 万条，
 * 源文件 assets/wordfix/words.txt.gz（约 1.5 MB；打包后是 wordfix/words.txt）。按长度分桶存成一整块 CharArray + 词频 IntArray，二分查找，
 * 常驻约 3 MB；第一次按住说话时在后台加载。
 *
 * 纯 JVM（单测）：读音由调用方传进来（App 里用系统 ICU，见 [IcuPinyin]）。
 */
object WordFix {
    const val PENALTY = 6.0
    const val MIN_CAND = 300
    const val GUARD_CHAR = 3000
    const val MAX_LEN = 4
    private const val HOTWORD_FREQ = 1_000_000

    class Dict(private val total: Double, private val buckets: Array<Bucket>, private val index: Map<String, String>) {
        class Bucket(val len: Int, val chars: CharArray, val freqs: IntArray) {
            val size: Int get() = freqs.size
            fun find(s: CharSequence, from: Int): Int {
                var lo = 0; var hi = size - 1
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val c = cmp(mid, s, from)
                    if (c == 0) return freqs[mid]
                    if (c < 0) lo = mid + 1 else hi = mid - 1
                }
                return 0
            }
            private fun cmp(i: Int, s: CharSequence, from: Int): Int {
                val base = i * len
                for (k in 0 until len) { val d = chars[base + k] - s[from + k]; if (d != 0) return d }
                return 0
            }
            fun word(i: Int): String = String(chars, i * len, len)
        }

        fun freq(s: CharSequence, from: Int = 0, len: Int = s.length): Int =
            if (len in 1..MAX_LEN) buckets[len - 1].find(s, from) else 0
        fun freq(w: String): Int = freq(w, 0, w.length)
        fun logp(f: Int): Double = ln(f / total)
        fun candidate(key: String): String? = index[key]
        val words: Int get() = buckets.sumOf { it.size }
    }

    /** 解析词库文本（第一行 `#total N`，之后每行「词 词频」，按长度再按字排好）。 */
    fun parse(lines: Sequence<String>, py: Hotwords.Pinyin): Dict {
        var total = 1.0
        val chars = Array(MAX_LEN) { StringBuilder() }
        val freqs = Array(MAX_LEN) { ArrayList<Int>() }
        val index = HashMap<String, String>()
        val best = HashMap<String, Int>()
        for (line in lines) {
            if (line.startsWith("#total ")) { total = line.substring(7).trim().toDouble(); continue }
            val sp = line.indexOf(' ')
            if (sp !in 1..MAX_LEN) continue
            val w = line.substring(0, sp)
            val f = line.substring(sp + 1).trim().toIntOrNull() ?: continue
            chars[w.length - 1].append(w); freqs[w.length - 1].add(f)
            if (w.length >= 2 && f >= MIN_CAND) {
                val k = key(w, 0, w.length, py) ?: continue
                if (f > (best[k] ?: 0)) { best[k] = f; index[k] = w }
            }
        }
        val buckets = Array(MAX_LEN) { i ->
            Dict.Bucket(i + 1, CharArray(chars[i].length).also { chars[i].getChars(0, chars[i].length, it, 0) }, freqs[i].toIntArray())
        }
        return Dict(total, buckets, index)
    }

    private fun key(s: CharSequence, from: Int, len: Int, py: Hotwords.Pinyin): String? {
        val sb = StringBuilder()
        for (k in from until from + len) { if (k > from) sb.append(' '); sb.append(py.of(s[k]) ?: return null) }
        return sb.toString()
    }

    private fun isHan(c: Char): Boolean = c in '\u4e00'..'\u9fff'

    /** 改正整段文字（只动连续汉字段）。[keep] = 用户热词，当成很常用的词、不会被改。 */
    fun fix(text: String, dict: Dict, py: Hotwords.Pinyin, keep: Collection<String> = emptyList()): String {
        if (text.isEmpty()) return text
        val keepSet = keep.filter { it.length in 2..MAX_LEN }.toHashSet()
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (!isHan(text[i])) { sb.append(text[i]); i++; continue }
            var j = i
            while (j < text.length && isHan(text[j])) j++
            sb.append(fixRun(text.substring(i, j), dict, py, keepSet))
            i = j
        }
        return sb.toString()
    }

    internal fun fixRun(s: String, dict: Dict, py: Hotwords.Pinyin, keep: Set<String>): String {
        val m = s.length
        if (m < 2) return s
        val best = DoubleArray(m + 1) { Double.NEGATIVE_INFINITY }; best[0] = 0.0
        val from = IntArray(m + 1); val out = arrayOfNulls<String>(m + 1)
        val unknown = dict.logp(1).let { it - ln(2.0) } // 词库里没有的单字
        val hot = dict.logp(HOTWORD_FREQ)
        for (j in 1..m) {
            for (i in maxOf(0, j - MAX_LEN) until j) {
                if (best[i] == Double.NEGATIVE_INFINITY) continue
                val len = j - i
                val sub = s.substring(i, j)
                val f = dict.freq(s, i, len)
                val sc: Double; val o: String
                when {
                    sub in keep -> { sc = hot; o = sub }
                    f > 0 -> { sc = dict.logp(f); o = sub }
                    len == 1 -> { sc = unknown; o = sub }
                    else -> {
                        val k = key(s, i, len, py) ?: continue
                        val c = dict.candidate(k) ?: continue
                        if (c.length != len || !replaceable(sub, c, dict)) continue
                        sc = dict.logp(dict.freq(c)) - PENALTY; o = c
                    }
                }
                if (best[i] + sc > best[j]) { best[j] = best[i] + sc; from[j] = i; out[j] = o }
            }
        }
        if (best[m] == Double.NEGATIVE_INFINITY) return s
        val parts = ArrayList<String>()
        var j = m
        while (j > 0) { parts.add(out[j]!!); j = from[j] }
        return parts.asReversed().joinToString("")
    }

    /** 至少一个字没变；被换掉的字都不是生僻字。 */
    internal fun replaceable(orig: String, cand: String, dict: Dict): Boolean {
        var same = 0
        for (k in orig.indices) {
            if (orig[k] == cand[k]) { same++; continue }
            if (dict.freq(orig, k, 1) < GUARD_CHAR) return false
        }
        return same > 0
    }

    // ---- App 里的词库（第一次按住说话时后台加载，之后常驻） ----
    @Volatile private var loaded: Dict? = null
    private val lock = Any()

    fun preload(context: android.content.Context) {
        if (loaded != null) return
        Thread({ runCatching { get(context) } }, "WordFix").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    fun get(context: android.content.Context): Dict? {
        loaded?.let { return it }
        synchronized(lock) {
            loaded?.let { return it }
            val d = runCatching {
                // 打包时 AGP 会把 .gz 资源解开并去掉扩展名（APK 里是 wordfix/words.txt，照样 zip 压缩）
                context.assets.open("wordfix/words.txt").use { raw ->
                    raw.bufferedReader().useLines { parse(it, IcuPinyin) }
                }
            }.onFailure { android.util.Log.w("WordFix", "load failed", it) }.getOrNull()
            loaded = d
            return d
        }
    }

    /** 词库还没加载好就原样返回（不等）。 */
    fun fixIfReady(text: String, keep: Collection<String>): String {
        val d = loaded ?: return text
        return runCatching { fix(text, d, IcuPinyin, keep) }.getOrDefault(text)
    }
}
