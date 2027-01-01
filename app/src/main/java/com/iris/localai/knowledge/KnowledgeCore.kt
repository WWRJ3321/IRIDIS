package com.iris.localai.knowledge

import com.iris.localai.agent.tools.HtmlText
import com.iris.localai.util.CtxMessage
import com.iris.localai.util.TokenEstimator
import kotlinx.serialization.Serializable
import kotlin.math.ln

/**
 * 知识库: the pure part (JVM-tested). Files the user drops into the workspace's
 * `knowledge/` folder are cut into ~500-character chunks and ranked with BM25 over a tokenizer
 * that splits Latin text into words and CJK text into overlapping bigrams. No embeddings.
 */
object KbTokenizer {
    private fun isCjk(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS || b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            b == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS || b == Character.UnicodeBlock.HIRAGANA ||
            b == Character.UnicodeBlock.KATAKANA || b == Character.UnicodeBlock.HANGUL_SYLLABLES
    }

    /** "IRIDIS 本地知识库v2" → [iridis, 本地, 地知, 知识, 识库, v2]. A lone CJK character stays a unigram. */
    fun tokens(text: String): List<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        val run = StringBuilder()
        fun flushWord() { if (word.isNotEmpty()) { out += word.toString(); word.setLength(0) } }
        fun flushRun() {
            if (run.length == 1) out += run.toString()
            else for (i in 0 until run.length - 1) out += run.substring(i, i + 2)
            run.setLength(0)
        }
        for (ch in text) {
            when {
                isCjk(ch) -> { flushWord(); run.append(ch) }
                ch.isLetterOrDigit() -> { flushRun(); word.append(ch.lowercaseChar()) }
                else -> { flushWord(); flushRun() }
            }
        }
        flushWord(); flushRun()
        return out
    }
}

object KbChunker {
    const val SIZE = 500
    const val OVERLAP = 80

    /**
     * Cuts [text] into pieces of at most [size] characters, preferring a paragraph, then a sentence
     * end, then a space; consecutive pieces share about [overlap] characters. Pure.
     */
    fun chunk(text: String, size: Int = SIZE, overlap: Int = OVERLAP): List<String> {
        require(size > 0 && overlap >= 0)
        val t = text.replace("\r\n", "\n").replace(Regex("[ \\t]+"), " ").replace(Regex("\n{3,}"), "\n\n").trim()
        if (t.isEmpty()) return emptyList()
        if (t.length <= size) return listOf(t)
        val boundaries = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT).apply { setText(t) }
        val out = ArrayList<String>()
        var start = 0
        while (start < t.length) {
            var end = (start + size).coerceAtMost(t.length)
            if (end < t.length) {
                val window = t.substring(start, end)
                val min = size / 2
                val cut = listOf(window.lastIndexOf("\n\n"), window.indexOfLast { it in "。！？.!?；;\n" }, window.lastIndexOf(' '))
                    .firstOrNull { it >= min }
                if (cut != null) end = start + cut + 1
            }
            // Never split a surrogate pair or a combining sequence, even in the overlap.
            if (!boundaries.isBoundary(end)) end = boundaries.preceding(end)
            if (end <= start) end = boundaries.following(start)
            out += t.substring(start, end).trim()
            if (end >= t.length) break
            val next = (end - overlap).coerceAtLeast(start + 1)
            start = if (boundaries.isBoundary(next)) next else boundaries.following(next)
        }
        return out.filter { it.isNotEmpty() }
    }

    /** Truncation budgets use UTF-16 units, but never leave half a character. */
    fun prefix(text: String, limit: Int): String {
        if (limit >= text.length) return text
        if (limit <= 0) return ""
        val boundaries = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT).apply { setText(text) }
        return text.substring(0, if (boundaries.isBoundary(limit)) limit else boundaries.preceding(limit))
    }
}

@Serializable
data class KbChunk(val file: String, val text: String, val index: Int = 0)

/**
 * 4.0.0 Beta7 第9包（A7）：整个知识库的段数上限。大概能放下一本 800 万字的书；再多向量与索引常驻内存
 * 容易不够（App 没开 largeHeap）。超了的新文件只收录前面能放下的部分并标「只收录了前一部分」。Pure.
 */
object KbCap {
    const val MAX_CHUNKS = 20_000

    /** 已收录的 [keep] 先占位，[fresh]（按顺序）依次放进剩下的名额；放不下的部分截掉并标 truncated。 */
    fun fit(keep: List<KbFileEntry>, fresh: List<KbFileEntry>, max: Int = MAX_CHUNKS): List<KbFileEntry> {
        var left = (max - keep.sumOf { it.chunks.size }).coerceAtLeast(0)
        return fresh.map { e ->
            if (e.chunks.size <= left) { left -= e.chunks.size; e }
            else e.copy(chunks = e.chunks.take(left), truncated = true).also { left = 0 }
        }
    }
}

/** One indexed file: its path in knowledge/, and size + mtime to notice changes. */
@Serializable
data class KbFileEntry(
    val path: String, val size: Long, val mtime: Long, val chunks: List<String> = emptyList(),
    /** 2.7.2：文字超过 [KbText.MAX_CHARS]，只收录了前面一部分。 */
    val truncated: Boolean = false,
    val documentId: String? = null,
)

@Serializable
data class KbIndexData(val version: Int = 1, val files: List<KbFileEntry> = emptyList(), val root: String? = null)

/** A file as seen in the folder (mtime 0 when unknown, e.g. through the SAF grant). */
data class KbSourceFile(val path: String, val size: Long, val mtime: Long, val documentId: String? = null)

/**
 * how well a hit covers its query. [matched] = distinct query terms found in the chunk (or its file name),
 * [terms] = query terms that count (no stop words, present in the index, not in most chunks), [share] = idf of the
 * matched terms / idf of all [terms], [norm] = BM25 score / the query's upper bound Σ idf·(k1+1),
 * [nameHit] = a query term is in the file name, [longSingle] = the only term has ≥ 3 characters.
 */
data class KbCover(
    val matched: Int, val terms: Int, val share: Double, val norm: Double, val nameHit: Boolean, val longSingle: Boolean,
    /** 2.7.2：片段里原样出现了问题中的整个词（如「分院帽」，不只是其中的二字组）。 */
    val phraseHit: Boolean = false,
)

/** [chunkIndex] = position of the chunk in its file (-1 unknown); 「第 chunkIndex+1 段」. 2.4.1: [cover] from [KbRanker.search]. */
data class KbHit(
    val file: String, val text: String, val score: Double, val chunkIndex: Int = -1, val covers: List<Int> = emptyList(),
    val cover: KbCover? = null,
) {
    /** (file, chunk) pairs this hit's text holds (after [KbMerge.expand]: the merged neighbours too). */
    val keys: Set<Pair<String, Int>> get() = (covers.ifEmpty { listOf(chunkIndex) }).filter { it >= 0 }.map { file to it }.toSet()
}

object KbChanges {
    data class Plan(val keep: List<KbFileEntry>, val reindex: List<KbSourceFile>, val removed: List<String>) {
        val changed: Boolean get() = reindex.isNotEmpty() || removed.isNotEmpty()
    }

    /** Which files must be (re)read: new, or size / mtime differ. Pure. */
    fun plan(old: List<KbFileEntry>, now: List<KbSourceFile>, force: Boolean = false): Plan {
        val byPath = old.associateBy { it.path }
        val keep = ArrayList<KbFileEntry>()
        val re = ArrayList<KbSourceFile>()
        for (f in now) {
            val o = byPath[f.path]
            if (!force && o != null && o.size == f.size && o.mtime == f.mtime && o.documentId == f.documentId) keep += o else re += f
        }
        val present = now.map { it.path }.toSet()
        return Plan(keep, re, old.map { it.path }.filter { it !in present })
    }
}

/**
 * BM25 over the chunks of an index. Build once per index version; [search] is pure.
 * 2.7.2：①词表 + 每片段排好序的 (词 id, 次数) 数组，大文件（几万片段）也不再是几万个 HashMap；
 * ②问题先去掉「知识库里 / 关于 / 怎么描述」这类说法再取词（[KbQuery.focus]），跨词的无意义二字组不再计分；
 * ③片段里原样出现问题中的整词（「分院帽」）加分 [PHRASE_BONUS]；④按片段排序，多个文件命中时先各取各自最好的一段（[KbRank.diversify]）。
 */
class KbRanker(chunks: List<KbChunk>, private val k1: Double = 1.2, private val b: Double = 0.75) {
    private val docs = chunks
    /** the chunks this ranker was built over (for the vector side, [KbSemantic]). */
    val chunks: List<KbChunk> get() = docs
    private val vocab = HashMap<String, Int>()
    private var dfArr = IntArray(1024)
    private val ids = arrayOfNulls<IntArray>(chunks.size)
    private val counts = arrayOfNulls<IntArray>(chunks.size)
    private val len = IntArray(chunks.size)
    /** tokens of each file name (a term found there makes a one-word query count), per distinct file. */
    private val nameTokens = HashMap<String, Set<String>>()

    init {
        val local = HashMap<Int, Int>()
        for ((i, c) in chunks.withIndex()) {
            local.clear()
            var n = 0
            for (t in KbTokenizer.tokens(c.file.substringAfterLast('/') + " " + c.text)) {
                val id = vocab.getOrPut(t) { vocab.size }
                local[id] = (local[id] ?: 0) + 1; n++
            }
            val keys = local.keys.toIntArray().also { it.sort() }
            ids[i] = keys
            counts[i] = IntArray(keys.size) { local.getValue(keys[it]) }
            len[i] = n
            if (vocab.size > dfArr.size) dfArr = dfArr.copyOf(maxOf(vocab.size, dfArr.size * 2))
            for (k in keys) dfArr[k]++
            nameTokens.getOrPut(c.file) { KbTokenizer.tokens(c.file.substringAfterLast('/').substringBeforeLast('.')).toSet() }
        }
    }
    private val avg = if (len.isEmpty()) 1.0 else len.average().coerceAtLeast(1.0)

    val size: Int get() = docs.size

    private fun df(token: String): Int = vocab[token]?.let { dfArr[it] } ?: 0

    private fun tf(i: Int, id: Int): Int {
        val k = java.util.Arrays.binarySearch(ids[i]!!, id)
        return if (k >= 0) counts[i]!![k] else 0
    }

    /** inverse document frequency of [token] over the chunks (0 when unseen). */
    fun idf(token: String): Double {
        val d = df(token)
        if (d == 0) return 0.0
        val n = docs.size.toDouble()
        return ln(1 + (n - d + 0.5) / (d + 0.5))
    }

    /**
     * the query terms that count: no stop words ([KbQuery.STOP]), present in the index, and — with at least
     * [COMMON_MIN_CHUNKS] chunks — in no more than [COMMON_SHARE] of them (a word in most chunks says nothing),
     * unless every term is that common (then they still rank; the coverage gate judges them).
     * 2.7.2: taken from [KbQuery.focus] (meta phrasing removed); the whole query when that leaves nothing.
     */
    fun terms(query: String): List<String> {
        val n = docs.size
        fun pick(q: String): List<String> {
            val seen = KbQuery.meaningful(q).distinct().filter { df(it) > 0 }
            val rare = seen.filter { t -> n < COMMON_MIN_CHUNKS || df(t) <= n * COMMON_SHARE }
            return rare.ifEmpty { seen }
        }
        return pick(KbQuery.focus(query)).ifEmpty { pick(query) }
    }

    /** [boostFiles] = files the previous turn hit (a follow-up likely continues there): score ×[BOOST]. */
    fun search(query: String, limit: Int, boostFiles: Collection<String> = emptyList()): List<KbHit> {
        val q = terms(query)
        if (q.isEmpty() || docs.isEmpty()) return emptyList()
        val n = docs.size.toDouble()
        val qIds = q.map { vocab.getValue(it) }
        val idfs = q.map { t -> ln(1 + (n - df(t) + 0.5) / (df(t) + 0.5)) }
        val idfSum = idfs.sum().coerceAtLeast(1e-9)
        val upper = idfSum * (k1 + 1)
        val phrases = KbQuery.phrases(query).filter { p -> KbTokenizer.tokens(p).any { it in q } }
        val scored = ArrayList<KbHit>()
        for (i in docs.indices) {
            var s = 0.0
            var matched = 0
            var matchedIdf = 0.0
            for (j in q.indices) {
                val f = tf(i, qIds[j])
                if (f == 0) continue
                val idf = idfs[j]
                s += idf * f * (k1 + 1) / (f + k1 * (1 - b + b * len[i] / avg))
                matched++; matchedIdf += idf
            }
            if (s > 0) {
                val text = docs[i].text
                val phraseHit = phrases.isNotEmpty() && phrases.any { text.contains(it, ignoreCase = true) }
                if (phraseHit) s *= 1 + PHRASE_BONUS
                val cover = KbCover(
                    matched = matched, terms = q.size, share = matchedIdf / idfSum, norm = minOf(s / upper, 1.0 + PHRASE_BONUS),
                    nameHit = q.any { it in nameTokens.getValue(docs[i].file) }, longSingle = q.size == 1 && q[0].length >= 3,
                    phraseHit = phraseHit,
                )
                scored += KbHit(docs[i].file, text, if (docs[i].file in boostFiles) s * BOOST else s, docs[i].index, cover = cover)
            }
        }
        return KbRank.diversify(scored.sortedByDescending { it.score }, limit)
    }
}

/** 2.7.2：片段排序后的取法。Pure. */
object KbRank {
    /**
     * [sorted] 已按分数从高到低：先每个文件各取它最好的一段（按分数先后），再按分数补满 [limit]。
     * 多本书都命中时每本都有机会出现；只有一个文件命中时就是普通的前 [limit] 段。
     */
    fun diversify(sorted: List<KbHit>, limit: Int): List<KbHit> {
        if (limit <= 0) return emptyList()
        val out = ArrayList<KbHit>()
        val seen = HashSet<String>()
        for (h in sorted) { if (out.size >= limit) break; if (seen.add(h.file)) out += h }
        for (h in sorted) { if (out.size >= limit) break; if (out.none { it === h }) out += h }
        return out
    }
}

/** 2.7.2：片段里原样出现整个问题词时的加分（×(1+这个数)）。 */
const val PHRASE_BONUS = 0.5

/** score factor for files the previous turn cited. */
const val BOOST = 1.3
/** with this many chunks or more, a term found in more than [COMMON_SHARE] of them is not counted. */
const val COMMON_MIN_CHUNKS = 4
const val COMMON_SHARE = 0.5

/** D2: follow-up questions borrow the previous user question's keywords. Pure. */
object KbQuery {
    private val LEAD = Regex("^(?:那|这|它|第[0-9一二三四五六七八九十百]+|上面|刚才|还有)")
    private val TAIL = Regex("(?:呢|那个|这个)[？?。！!\\s]*$")
    /** Bigrams too common to say what a question is about. */
    val STOP: Set<String> = setOf("什么", "怎么", "么时", "时候", "一下", "是不", "不是", "可以", "这个", "那个", "我们", "你们", "一个", "有没", "没有",
        "我的", "你的", "的是", "是什", "怎样", "如何", "多少", "哪里", "请问", "还有", "上面", "刚才", "the", "a", "is", "of", "to", "and", "what") +
        // everyday chat words (as the tokenizer's bigrams), so 你好 / 今天心情不错 retrieve nothing.
        listOf("你好", "您好", "今天", "明天", "昨天", "现在", "觉得", "感觉", "知道", "这样", "那样", "这么", "那么", "我想", "想要", "帮我",
            "帮忙", "怎么样", "聊聊", "聊天", "谢谢", "不错", "哈哈", "嘿嘿", "真的", "有点", "非常", "特别", "一些", "一点", "可能", "应该",
            "需要", "因为", "所以", "但是", "然后", "如果", "就是", "还是", "或者", "已经", "自己", "大家", "东西", "事情", "为什么", "是吗",
            "好吗", "行吗", "对吧", "给我", "告诉", "一起", "我是", "你是", "他是", "她是").flatMap { KbTokenizer.tokens(it) } +
        listOf("i", "me", "my", "you", "your", "it", "this", "that", "in", "on", "for", "with", "be", "are", "was", "can", "how", "do",
            "does", "hi", "hello", "hey", "please", "thanks", "tell", "about", "an", "we", "some")
    const val TOP_K = 4
    /**
     * whole-message acknowledgements. Retrieval is skipped only when the ENTIRE trimmed message
     * (punctuation / emoji / whitespace removed, case-folded) is one of these or a combination of them
     * (好的，继续). No substring / token matching: anything with a question or extra content retrieves.
     */
    val ACK = setOf("好的", "好", "好吧", "好嘞", "嗯", "嗯嗯", "嗯呢", "哦", "噢", "继续", "接着", "然后", "再来", "谢谢", "多谢", "感谢",
        "谢啦", "收到", "明白", "明白了", "了解", "知道了", "是的", "没问题", "ok", "okay", "k", "thanks", "thankyou", "thx", "ty",
        "yes", "yep", "goon", "continue", "next", "sure", "gotit", "cool", "nice")
    private val ACK_SPLIT = Regex("[\\s\\p{P}\\p{S}~～]+")

    /** True only when the whole [text] is acknowledgement words (each piece between punctuation is in [ACK]). */
    fun isPureAck(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return true
        val parts = t.split(ACK_SPLIT).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return true
        return parts.all { it in ACK } || parts.joinToString("") in ACK
    }

    fun meaningful(text: String): List<String> = KbTokenizer.tokens(text).filter { it !in STOP }

    /**
     * 2.7.2：去掉只说「去哪找 / 怎么问」的部分（知识库里、书中、关于、怎么描述、是什么样的…），换成空格，
     * 这样「知识库里关于分院帽怎么描述」只剩「分院帽」，不再产生「库里」「于分」「帽怎」这类跨词二字组。Pure.
     */
    fun focus(text: String): String = META.replace(text, " ")

    private val META = Regex(
        "(?:在|从)?(?:我的)?(?:知识库|资料库)(?:里面|里|中|内|上)?的?|(?:书|文档|资料|文件|小说|原文)(?:里面|里|中|内)的?|" +
            "关于|有关|(?:是)?(?:怎么|如何|怎样)(?:描述|形容|写|讲|说|介绍|评价)的?|(?:描述|形容|介绍)一下|是什么样(?:子)?的?|什么样的?"
    )

    /** 问题里的整词：去掉说法后连续的汉字（3–12 字，不全是停用词）与 ≥ 3 个字母的英文词。Pure. */
    fun phrases(text: String): List<String> {
        val f = focus(text)
        val out = LinkedHashSet<String>()
        Regex("[\\u4e00-\\u9fff]{3,12}").findAll(f).forEach { m -> if (meaningful(m.value).isNotEmpty()) out += m.value }
        Regex("[A-Za-z][A-Za-z0-9]{2,}").findAll(f).forEach { m -> if (m.value.lowercase() !in STOP) out += m.value }
        return out.toList()
    }

    /** Terms that say what [current] is about; empty only for a pure acknowledgement ([isPureAck]). */
    fun effective(current: String): List<String> {
        if (isPureAck(current)) return emptyList()
        val m = meaningful(current).distinct()
        return m.ifEmpty { KbTokenizer.tokens(current).distinct().ifEmpty { listOf(current.trim()) } }
    }

    fun isFollowUp(current: String): Boolean {
        val t = current.trim()
        return meaningful(t).distinct().size < 4 || LEAD.containsMatchIn(t) || TAIL.containsMatchIn(t)
    }

    /**
     * [current] alone, or — when it is short or starts / ends with a pointer (那/这/它/第N/上面/刚才/还有/呢) —
     * [current] + the top [TOP_K] keywords of [previousUser] (by [idf], highest first). [previousHitsFiles]
     * are not part of the text: pass them to the search as boostFiles.
     */
    @Suppress("UNUSED_PARAMETER")
    fun build(current: String, previousUser: String?, previousHitsFiles: List<String> = emptyList(), idf: (String) -> Double = { 1.0 }): String {
        val prev = previousUser?.trim().orEmpty()
        if (prev.isEmpty() || !isFollowUp(current)) return current
        val have = KbTokenizer.tokens(current).toSet()
        val words = meaningful(prev).distinct().filter { it !in have }
            .withIndex().sortedWith(compareByDescending<IndexedValue<String>> { idf(it.value) }.thenBy { it.index })
            .take(TOP_K).map { it.value }
        return if (words.isEmpty()) current else current.trim() + " " + words.joinToString(" ")
    }
}

/** D3: a hit grows into its neighbouring chunks of the same file. Pure. */
object KbMerge {
    /** Joins two consecutive chunks, dropping the shared overlap (≈ [KbChunker.OVERLAP] characters). */
    fun join(a: String, b: String): String {
        val max = minOf(a.length, b.length, KbChunker.OVERLAP + 40)
        for (k in max downTo 8) if (a.endsWith(b.substring(0, k))) return a + b.substring(k)
        return a + "\n" + b
    }

    /**
     * Each hit takes chunk i-1 and/or i+1 of its file ([chunks] gives a file's chunks) while the text
     * stays within [maxChars]; a hit already covered by an earlier (better) one is dropped.
     */
    fun expand(hits: List<KbHit>, chunks: (String) -> List<String>, maxChars: Int, already: Set<Pair<String, Int>> = emptySet()): List<KbHit> {
        val covered = HashSet<Pair<String, Int>>(already)
        val out = ArrayList<KbHit>()
        for (h in hits) {
            if (h.chunkIndex >= 0 && (h.file to h.chunkIndex) in covered) continue
            val all = if (h.chunkIndex >= 0) chunks(h.file) else emptyList()
            if (h.chunkIndex !in all.indices || all[h.chunkIndex] != h.text) { out += h; continue }
            var text = h.text
            var lo = h.chunkIndex; var hi = h.chunkIndex
            covered += h.file to h.chunkIndex
            for (step in 0 until 2) {
                val next = hi + 1
                if (next in all.indices && (h.file to next) !in covered) {
                    val j = join(text, all[next]); if (j.length <= maxChars) { text = j; hi = next; covered += h.file to next }
                }
                val prev = lo - 1
                if (prev in all.indices && (h.file to prev) !in covered) {
                    val j = join(all[prev], text); if (j.length <= maxChars) { text = j; lo = prev; covered += h.file to prev }
                }
            }
            out += h.copy(text = text, covers = (lo..hi).toList())
        }
        return out
    }
}

/** D4: 「租房合同.md · 第 3 段」 labels kept on a reply (ChatMessage.kbSources). Pure. */
object KbSource {
    private val RE = Regex("^(.+) · 第 (\\d+) 段$")
    fun label(h: KbHit): String = if (h.chunkIndex >= 0) "${h.file} · 第 ${h.chunkIndex + 1} 段" else h.file
    /** file + 0-based chunk index (-1 when the label has none). */
    fun parse(label: String): Pair<String, Int> = RE.find(label)?.let { it.groupValues[1] to it.groupValues[2].toInt() - 1 } ?: (label to -1)
    fun chip(label: String): String = "出处：$label"

    /** 4.0.0 Beta7 第9包（A10）：界面上显示的出处（「文件 · 第 N 段」按界面语言；存着的标签格式不变）。 */
    fun display(label: String): String {
        val (file, idx) = parse(label)
        return if (idx >= 0) com.iris.localai.I18n.s(com.iris.localai.R.string.b709_kb_part, file, idx + 1) else label
    }

    /** 2.7.2：注入给模型的出处：「《书名》（文件 哈利波特1.txt · 第 3 段）」，多本书同时出现时模型分得清。Pure. */
    fun title(h: KbHit): String {
        val name = h.file.substringAfterLast('/')
        val base = name.substringBeforeLast('.').ifEmpty { name }
        return "《$base》（$name" + (if (h.chunkIndex >= 0) " · 第 ${h.chunkIndex + 1} 段" else "") + "）"
    }
    fun files(labels: List<String>): List<String> = labels.map { parse(it).first }.distinct()
}

/** What the model reads. Pure. */
object KbPrompt {
    /**
     * 4.0.3 第2包（测试反馈「不管问什么都只引用 2 条、容易漏」）：上限 2 → 5、1200 → 2400 字。
     * 实际条数仍按相关度自适应（REL_SCORE / relevant），小上下文还受 KbBudget 的 15% 限制。
     */
    const val INJECT_SNIPPETS = 5
    const val INJECT_CHARS = 2400
    const val TOOL_SNIPPETS = 4
    /** 4.0.0 Beta6（M4-a）：search_knowledge 一段（含拼上的相邻段）最多这么多字。 */
    const val TOOL_MERGE_CHARS = 700
    /** a snippet gets at least this many characters; with less room fewer snippets go in. */
    const val MIN_SNIPPET_CHARS = 120

    /** the hits [inject] actually writes into the block (the ones to cite / label). Pure. */
    fun injected(hits: List<KbHit>, maxChars: Int = INJECT_CHARS): List<KbHit> =
        if (maxChars <= 0 || hits.isEmpty()) emptyList()
        else hits.take(minOf(INJECT_SNIPPETS, (maxChars / MIN_SNIPPET_CHARS).coerceAtLeast(1)))

    /** Block added to the user's turn in 对话 mode: at most [maxChars] characters of snippet text. */
    fun inject(all: List<KbHit>, maxChars: Int = INJECT_CHARS): String {
        val hits = injected(all, maxChars)
        if (hits.isEmpty()) return ""
        val per = maxChars / hits.size
        return buildString {
            append("<knowledge>\n").append(com.iris.localai.prompts.Prompts.get(com.iris.localai.prompts.PromptKey.KB_INJECT)).append('\n')
            hits.forEachIndexed { i, h -> append("[${i + 1}] ").append(KbSource.title(h)).append("：").append(clip(h.text, per)).append('\n') }
            append("</knowledge>")
        }
    }

    fun toolOutput(query: String, hits: List<KbHit>, perChars: Int = 400): String =
        if (hits.isEmpty()) "No knowledge snippets match \"$query\"."
        else hits.mapIndexed { i, h -> "${i + 1}. [${KbSource.title(h)}] ${clip(h.text, perChars)}" }.joinToString("\n")

    /** Label under a reply that was given knowledge snippets (2.4.1: only shown when the reply cites them, [cited]). */
    fun chip(n: Int): String = com.iris.localai.I18n.s(com.iris.localai.R.string.b709_kb_cited, n) // A10：按界面语言

    /**
     * the [sources] labels (「租房合同.md · 第 3 段」, in injection order) that [reply] actually cites: by
     * its number `[n]` / `【n】`, its file name, or the file name without extension (≥ 2 characters). Pure.
     */
    fun cited(reply: String, sources: List<String>): List<String> {
        if (reply.isBlank() || sources.isEmpty()) return emptyList()
        fun marked(n: Int) = "[$n]" in reply || "【$n】" in reply || "［$n］" in reply
        // 3.0.1 r3：回复里有编号时按编号算，不再因为提到书名就把同一文件的每一段都列出来。
        val numbered = sources.indices.any { marked(it + 1) }
        return sources.filterIndexed { i, label ->
            val path = KbSource.parse(label).first
            val name = path.substringAfterLast('/')
            val base = name.substringBeforeLast('.')
            marked(i + 1) || name in reply || (!numbered && base.length >= 2 && base in reply)
        }
    }

    private val SUP = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private val MARK = Regex("""[ \u00A0]?(?:\[(\d{1,2})]|【(\d{1,2})】|［(\d{1,2})］)""")

    /**
     * 3.0.1 r3：显示用。模型常在每句后面都写一遍 `[1]`；同一行里同一个编号只留最后一个，并改成上标
     * （¹ ²），只认 1..[n]，代码块里不动。存的原文不变。Pure.
     */
    fun tidyMarks(text: String, n: Int): String {
        if (n <= 0 || text.isEmpty()) return text
        var fence = false
        return text.lines().joinToString("\n") { line ->
            if (line.trimStart().startsWith("```")) { fence = !fence; return@joinToString line }
            if (fence) return@joinToString line
            val hits = MARK.findAll(line).map { m -> m to (m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()) }
                .filter { it.second in 1..n }.toList()
            if (hits.isEmpty()) return@joinToString line
            val last = hits.associate { it.second to it.first.range.first }
            val sb = StringBuilder()
            var at = 0
            for ((m, k) in hits) {
                sb.append(line, at, m.range.first)
                if (last[k] == m.range.first) {
                    val prevSup = sb.isNotEmpty() && sb.last() in SUP
                    if (prevSup) sb.append('˒')
                    sb.append(if (k <= 9) SUP[k].toString() else "[$k]")
                }
                at = m.range.last + 1
            }
            sb.append(line, at, line.length)
            sb.toString()
        }
    }

    /** a legacy reply (count only, no labels) cites its snippets when it has a `[n]` marker. */
    fun citesAny(reply: String, n: Int): Boolean = (1..n.coerceAtMost(9)).any { "[$it]" in reply || "【$it】" in reply }

    fun clip(s: String, n: Int): String {
        val t = s.replace(Regex("\\s+"), " ").trim()
        return if (t.length <= n) t else t.substring(0, (n - 1).coerceAtLeast(1)) + "…"
    }
}

/** Which files go into the index, and how their bytes become text. Pure. */
object KbFormats {
    val TEXT = setOf("txt", "md", "markdown", "csv", "json", "log", "srt")
    val HTML = setOf("html", "htm")
    /** e-books; the chapters become plain text and go through the same chunker + BM25. */
    val EPUB = setOf("epub")
    /** 3.1：Office / OpenDocument（[DocText]）与 PDF 文字层（[pdf]，App 启动时接上 PdfBox）。 */
    val OFFICE = DocText.EXT
    val PDF = setOf("pdf")
    @Volatile var pdf: ((ByteArray) -> String?)? = null
    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()
    fun supported(name: String) = !name.startsWith(".") && !name.startsWith("~$") && ext(name).let { it in TEXT || it in HTML || it in EPUB || it in OFFICE || it in PDF }
    /** Size cap per file: an .epub carries images and zip overhead, so it may be larger than a text file. */
    fun maxBytes(name: String, textMax: Long): Long = when (ext(name)) {
        in EPUB -> EpubText.MAX_FILE_BYTES
        in OFFICE -> DocText.MAX_FILE_BYTES
        in PDF -> 32_000_000L
        in TEXT -> maxOf(textMax, KbText.MAX_FILE_BYTES) // 2.7.2：txt 等 32 MB（流式切片）
        else -> textMax
    }

    /** 2.7.2：纯文本（txt / md …）走流式编码识别 + 切片（[KbText.chunkFile]）。 */
    fun streamable(name: String): Boolean = ext(name) in TEXT

    /** 2.7.2：编码自动识别（BOM / UTF-8 / GB18030 / Big5，[KbText.decode]）。 */
    fun text(name: String, bytes: ByteArray): String? = extract(name, bytes).text

    /** 4.0.0 Beta7 第9包（A12）：PDF 文字层，带「是否超页数 / 字数、只读了前一部分」（App 启动时接上 PdfBox）。 */
    @Volatile var pdfCut: ((ByteArray) -> Extracted)? = null

    /** 读出的文字与是否只读了前一部分。 */
    data class Extracted(val text: String?, val truncated: Boolean = false)

    /** [text] 加上截断标记：EPUB / Office 超字数、PDF 超页数或字数时 [Extracted.truncated] = true。 */
    fun extract(name: String, bytes: ByteArray): Extracted {
        if (ext(name) in EPUB) return EpubText.extract(bytes)
        if (ext(name) in OFFICE) return DocText.extract(name, bytes)
        if (ext(name) in PDF) return pdfCut?.invoke(bytes) ?: Extracted(pdf?.invoke(bytes))
        val s = KbText.decode(bytes) ?: return Extracted(null)
        return Extracted(if (ext(name) in HTML) HtmlText.toText(s) else s)
    }
}

/**
 * .epub → plain text. Unzips in memory, follows META-INF/container.xml to the OPF, reads the
 * chapters in spine order and strips their markup with HtmlText. Falls back to every (x)html entry in name
 * order when there is no usable spine. Never throws; null when nothing readable is inside. Pure.
 */
object EpubText {
    const val MAX_FILE_BYTES = 32_000_000L
    /** Uncompressed (x)html/opf read in total, and the text kept: a zip bomb or a huge book stops here. */
    const val MAX_UNZIPPED = 48_000_000L
    const val MAX_CHARS = 3_000_000

    private val ROOTFILE = Regex("(?is)<(?:\\w+:)?rootfile\\b[^>]*>")
    private val ITEM = Regex("(?is)<(?:\\w+:)?item\\b[^>]*>")
    private val ITEMREF = Regex("(?is)<(?:\\w+:)?itemref\\b[^>]*>")

    fun attr(tag: String, name: String): String? =
        Regex("(?is)[\\s<]$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").find(tag)?.let { m ->
            m.groupValues[1].ifEmpty { m.groupValues[2] }
        }

    private fun isMarkup(n: String) = n.substringAfterLast('.', "").lowercase().let { it == "xhtml" || it == "html" || it == "htm" || it == "opf" || it == "xml" }

    fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        runCatching {
            java.util.zip.ZipInputStream(bytes.inputStream()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory || !isMarkup(e.name)) continue
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = z.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNZIPPED) return out
                        buf.write(chunk, 0, n)
                    }
                    out[e.name.trimStart('/')] = buf.toByteArray()
                }
            }
        }
        return out
    }

    /** Joins [href] (relative, maybe %-encoded, maybe with #fragment) onto the OPF's folder. */
    fun resolve(base: String, href: String): String {
        val h = runCatching { java.net.URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8") }.getOrDefault(href.substringBefore('#'))
        val parts = (if (base.isEmpty()) emptyList() else base.split('/')).toMutableList()
        for (seg in h.split('/')) when (seg) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
            else -> parts.add(seg)
        }
        return parts.joinToString("/")
    }

    /** Chapter paths in reading order (spine), from the OPF text and its path. Pure. */
    fun spine(opfPath: String, opf: String): List<String> {
        val base = opfPath.substringBeforeLast('/', "")
        val manifest = ITEM.findAll(opf).mapNotNull { m ->
            val id = attr(m.value, "id") ?: return@mapNotNull null
            val href = attr(m.value, "href") ?: return@mapNotNull null
            id to href
        }.toMap()
        return ITEMREF.findAll(opf).mapNotNull { m -> attr(m.value, "idref")?.let { manifest[it] } }
            .map { resolve(base, it) }.distinct().toList()
    }

    fun toText(bytes: ByteArray): String? = extract(bytes).text

    /** A12：[KbFormats.Extracted.truncated] = 超过 [maxChars] 字，后面的章节没读。 */
    fun extract(bytes: ByteArray, maxChars: Int = MAX_CHARS): KbFormats.Extracted {
        val files = unzip(bytes)
        if (files.isEmpty()) return KbFormats.Extracted(null)
        fun str(b: ByteArray) = b.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val opfPath = files["META-INF/container.xml"]?.let { ROOTFILE.find(str(it))?.value?.let { t -> attr(t, "full-path") } }
            ?.trimStart('/')?.takeIf { it in files }
            ?: files.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
        val order = opfPath?.let { p -> spine(p, str(files.getValue(p))).filter { it in files } }.orEmpty()
            .ifEmpty { files.keys.filter { it.substringAfterLast('.').lowercase() in setOf("xhtml", "html", "htm") }.sorted() }
        val sb = StringBuilder()
        var cut = false
        for ((k, p) in order.withIndex()) {
            val t = HtmlText.toText(str(files.getValue(p))).trim()
            if (t.isEmpty()) continue
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(t)
            if (sb.length >= maxChars) { cut = sb.length > maxChars || order.drop(k + 1).any { q -> HtmlText.toText(str(files.getValue(q))).isNotBlank() }; break }
        }
        return KbFormats.Extracted(KbChunker.prefix(sb.toString(), maxChars).ifBlank { null }, cut)
    }
}

/** 引用知识库 in 对话 mode. */
/**
 * 4.0.2（RJ 01-02 反馈）：用户带了图片 / 文件来问（「给这篇文章写读后感」），说的就是附件，
 * 知识库里碰巧有相近的文档也不该插进来——小模型会跟着知识库写偏。只有明说「知识库 / 我的资料」时才照常检索。纯函数。
 */
object KbGate {
    private val ASK_KB = Regex("知识库|资料库|我的资料|我的笔记|我的文档|我存的|参考资料|knowledge base|my notes|my docs|my files", RegexOption.IGNORE_CASE)
    fun skip(text: String, hasAttachments: Boolean): Boolean = hasAttachments && !ASK_KB.containsMatchIn(text)
}

object KbChat {
    /**
     * Snippets for [current] (2.3.2: no search when it has no effective term, e.g. 好的 / 继续).
     * 收紧: at most [MAX_SNIPPETS], only hits ≥ the best × [REL_SCORE], no neighbour merge (KbMerge), and a
     * follow-up no longer borrows [previousUser]'s keywords ([boostFiles] still favours the files cited last turn).
     * With an embedding model and vectors ([KnowledgeBase.semantic]) the pick is hybrid (BM25 + cosine, RRF,
     * cosine gate: [KbVectors.select]); otherwise the tightened BM25 alone.
     * [exclude] = (file, chunk) already in a kept block: skipped.
     */
    @Suppress("UNUSED_PARAMETER")
    fun hits(
        kb: KnowledgeBase, current: String, previousUser: String? = null, boostFiles: List<String> = emptyList(),
        maxChars: Int = KbPrompt.INJECT_CHARS, exclude: Set<Pair<String, Int>> = emptySet(),
    ): List<KbHit> = runCatching {
        if (KbQuery.effective(current).isEmpty() || maxChars <= 0) return emptyList()
        if (!kb.hasFiles()) return emptyList()
        val hybrid = kb.semantic?.let { s -> runCatching { s.hits(current, boostFiles, exclude) }.getOrNull() }
        (hybrid ?: dedupe(keep(kb.search(current, MAX_SNIPPETS + 2 + exclude.size.coerceAtMost(6), boostFiles)), exclude)).take(MAX_SNIPPETS)
    }.getOrDefault(emptyList())

    /** snippets per turn, hybrid or BM25. */
    const val MAX_SNIPPETS = KbPrompt.INJECT_SNIPPETS

    /** a hit the current words alone do not reach ([direct]) stays only with score ≥ [CARRIED_MIN_SCORE]. Pure. */
    fun gateCarried(hits: List<KbHit>, direct: Set<Pair<String, Int>>): List<KbHit> =
        hits.filter { h -> h.keys.any { it in direct } || h.score >= CARRIED_MIN_SCORE }

    /** drops hits whose chunk is already injected in a kept block. Pure. */
    fun dedupe(hits: List<KbHit>, exclude: Set<Pair<String, Int>>): List<KbHit> =
        if (exclude.isEmpty()) hits else hits.filter { h -> h.chunkIndex < 0 || (h.file to h.chunkIndex) !in exclude }

    /** carried-over keywords alone must score at least this. */
    const val CARRIED_MIN_SCORE = 1.5

    /**
     * Below this BM25 score a snippet shares only a common word or two with the question. 2.4.1: only for hits
     * without a [KbCover] (fakes / old callers); ranked hits use [relevant] + [MIN_NORM] instead.
     */
    const val MIN_SCORE = 0.6
    /** D5: a hit is kept when it scores at least this share of the best one. 2.5.1: 0.35 → 0.6. */
    const val REL_SCORE = 0.6
    /** at least this share of the query's idf must be matched (≥ 2 distinct terms). */
    const val MIN_SHARE = 0.35
    /** score / the query's BM25 upper bound must reach this. 2.5.1: 0.15 → 0.25. */
    const val MIN_NORM = 0.25

    /**
     * 覆盖度门槛: ≥ 2 distinct terms matched covering ≥ [MIN_SHARE] of the query's idf — or, for a one-term
     * query, a term of ≥ 3 characters or one found in the file name — and a normalised score ≥ [MIN_NORM].
     * Hits without a [KbCover] pass (nothing to judge). Pure.
     */
    fun relevant(h: KbHit): Boolean {
        val c = h.cover ?: return true
        val covered = if (c.terms <= 1) c.matched >= 1 && (c.longSingle || c.nameHit) else c.matched >= 2 && c.share >= MIN_SHARE
        return covered && c.norm >= MIN_NORM
    }

    fun threshold(hits: List<KbHit>): Double {
        val top = hits.maxOfOrNull { it.score } ?: 0.0
        return if (hits.any { it.cover != null }) top * REL_SCORE else maxOf(MIN_SCORE, top * REL_SCORE)
    }

    /** D5: adaptive cut, top1 × 0.35 (2.4.1: after [relevant]; max(0.6, …) only for hits without a cover). Pure. */
    fun keep(hits: List<KbHit>): List<KbHit> { val r = hits.filter(::relevant); val t = threshold(r); return r.filter { it.score >= t } }

    /** the relative cut alone — used to see which chunks the current words reach for [gateCarried]. Pure. */
    fun reach(hits: List<KbHit>): List<KbHit> { val t = (hits.maxOfOrNull { it.score } ?: 0.0) * REL_SCORE; return hits.filter { it.score >= t } }

    /** Puts [block] in front of the message [id]'s text (prompt only; the stored message is untouched). Pure. */
    fun attach(msgs: List<CtxMessage>, id: String, block: String): List<CtxMessage> =
        msgs.map { if (it.id == id) CtxMessage(it.id, it.role, block + "\n\n" + it.content) else it }

    /** every message of [msgs] that has a block in [blocks] gets it in front (prompt only). Pure. */
    fun attachAll(msgs: List<CtxMessage>, blocks: Map<String, String>): List<CtxMessage> =
        if (blocks.isEmpty()) msgs
        else msgs.map { m -> blocks[m.id]?.let { CtxMessage(m.id, m.role, it + "\n\n" + m.content) } ?: m }

    /** stores [block] for [id], keeping at most [MAX_KEPT] (oldest dropped first). */
    fun <T> remember(blocks: MutableMap<String, T>, id: String, block: T) {
        blocks.remove(id)
        blocks[id] = block
        val it = blocks.keys.iterator()
        while (blocks.size > MAX_KEPT && it.hasNext()) { it.next(); it.remove() }
    }

    /** Memory blocks kept per message (2.3.2: knowledge blocks are bounded by [KbBudget] instead). */
    const val MAX_KEPT = 64
}

/** a knowledge block as injected, with the chunks it holds (for dedupe) and its size. */
data class KbBlock(val text: String, val keys: Set<Pair<String, Int>>) {
    val tokens: Int get() = TokenEstimator.estimate(text)
}

/**
 * 知识库预算: only the newest [KEEP_TURNS] user messages keep their block in the prompt, together at
 * most [SHARE] of the window; over budget the oldest goes first. Older kept blocks are never rewritten,
 * so the prompt prefix up to the newest message stays byte-stable (KV-cache reuse). Pure.
 */
object KbBudget {
    const val KEEP_TURNS = 2
    const val SHARE = 0.15
    /** Characters ≈ tokens for CJK; a conservative factor for the per-turn character cap. */
    fun limit(nCtx: Int): Int = (nCtx.coerceAtLeast(0) * SHARE).toInt()

    /**
     * Blocks that go into the prompt. [userIds] = the conversation's user message ids, oldest first.
     */
    fun select(userIds: List<String>, blocks: Map<String, KbBlock>, nCtx: Int): Map<String, KbBlock> {
        val ids = userIds.takeLast(KEEP_TURNS).filter { it in blocks }
        val kept = ids.toMutableList()
        val max = limit(nCtx)
        while (kept.isNotEmpty() && kept.sumOf { blocks.getValue(it).tokens } > max) kept.removeAt(0)
        return kept.associateWith { blocks.getValue(it) }
    }

    /** Below this many tokens of room the newest turn takes the whole budget and the older block goes. */
    const val MIN_ROOM = 300

    /**
     * For a new block on [newId]: its room in tokens, and the chunks of the older kept block(s) to skip.
     * The newest turn wins: when the older block leaves less than [MIN_ROOM], it is dropped (oldest first).
     */
    fun plan(userIds: List<String>, blocks: Map<String, KbBlock>, newId: String, nCtx: Int): Pair<Int, Set<Pair<String, Int>>> {
        val max = limit(nCtx)
        val others = select(userIds, blocks - newId, nCtx).toList().toMutableList()
        while (others.isNotEmpty() && max - others.sumOf { it.second.tokens } < minOf(MIN_ROOM, max)) others.removeAt(0)
        return (max - others.sumOf { it.second.tokens }).coerceAtLeast(0) to others.flatMap { it.second.keys }.toSet()
    }

    /** Block overhead (tags + instruction line), so the snippet characters fit into [tokens]. */
    fun charsFor(tokens: Int): Int = (tokens - 60).coerceAtLeast(0)
}

/** paths inside knowledge/ — relative, '/'-separated, no ".." / absolute / hidden parts. Pure. */
object KbPaths {
    /** Folders a file may sit in: knowledge/a/b/c/file (the scan reaches depth 4). */
    const val MAX_FOLDER_DEPTH = 3
    const val MAX_NAME = 64
    private val BAD = Regex("[/\\\\:*?\"<>|\\u0000-\\u001f]")
    val EDITABLE = setOf("txt", "md", "markdown")

    /** Folder names keep the UI limit. Existing files can be longer, including their extension. */
    fun name(raw: String): String? = fileName(raw)?.takeIf { it.length <= MAX_NAME }

    fun fileName(raw: String): String? = raw.trim().takeIf {
        it.isNotEmpty() && !it.startsWith(".") && !BAD.containsMatchIn(it)
    }

    /** Leave enough UTF-8 bytes for both the extension and a collision suffix. */
    fun importName(raw: String, number: Int = 1): String? {
        val clean = fileName(raw.replace(BAD, "_").trim().ifEmpty { "file.txt" }) ?: return null
        val ext = clean.lastIndexOf('.').let { if (it < 0) "" else clean.substring(it) }
        val tail = (if (number == 1) "" else " ($number)") + ext
        val budget = 255 - tail.toByteArray().size
        if (budget <= 0) return null
        var base = KbChunker.prefix(clean.removeSuffix(ext), budget)
        while (base.toByteArray().size > budget) base = KbChunker.prefix(base, base.length - 1)
        return base.takeIf { it.isNotBlank() }?.plus(tail)
    }

    private fun parts(path: String): List<String>? {
        if (path.startsWith("/") || path.contains('\\')) return null
        val ps = path.split('/').filter { it.isNotEmpty() }
        return if (ps.all { name(it) == it }) ps else null
    }

    /** A folder path ("" = the root), or null when unsafe or deeper than [MAX_FOLDER_DEPTH]. */
    fun folder(path: String): String? = parts(path.trim().trimEnd('/'))?.takeIf { it.size <= MAX_FOLDER_DEPTH }?.joinToString("/")

    /** A file path (at least the name), or null when unsafe or too deep. */
    fun file(path: String): String? {
        val leaf = path.substringAfterLast('/')
        if (path.startsWith('/') || fileName(leaf) != leaf) return null
        val parent = folder(parent(path)) ?: return null
        return path.takeIf { join(parent, leaf) == it }
    }

    fun join(folder: String, name: String): String = if (folder.isEmpty()) name else "$folder/$name"
    fun depth(folder: String): Int = if (folder.isEmpty()) 0 else folder.count { it == '/' } + 1
    fun parent(path: String): String = path.substringBeforeLast('/', "")
    /** [path] lies inside folder [folder] (not the folder itself). */
    fun under(path: String, folder: String): Boolean = folder.isEmpty() || path.startsWith("$folder/")
    fun editable(path: String): Boolean = KbFormats.ext(path) in EDITABLE

    /** Breadcrumbs: ("", root label) then each folder of [folder] with its path. */
    fun crumbs(folder: String, root: String): List<Pair<String, String>> {
        val out = mutableListOf("" to root)
        var acc = ""
        for (p in folder.split('/').filter { it.isNotEmpty() }) { acc = join(acc, p); out += acc to p }
        return out
    }

    /** Direct sub-folders of [folder] among [all] folder paths. */
    fun subfolders(all: List<String>, folder: String): List<String> = all.filter { parent(it) == folder && it != folder }

}
