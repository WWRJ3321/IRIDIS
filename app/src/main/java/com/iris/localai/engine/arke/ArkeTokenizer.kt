package com.iris.localai.engine.arke

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * 4.0.0 Beta5 实验性引擎（ARKE Spark）：Spark X2.6（arch spark2_5）的 GGUF 头、词表与 BPE 分词。
 * 从 ARKE 的 SparkText 移植；原版按固定偏移读一个 SHA 钉死的文件，这里按 GGUF 键值顺序解析，
 * 同一架构的别的量化文件也能读（引擎本身再检查张量形状，不认就回到 llama.cpp）。Pure JVM，单元测试可跑。
 */
class ArkeTokenizer private constructor(
    private val pieces: Array<String>,
    private val control: BooleanArray,
    private val pairs: HashMap<Long, Int>,
) {
    private val base = IntArray(512)
    private val forward = CharArray(256)
    private val inverse = IntArray(512)
    private val ids = HashMap<String, Int>(pieces.size * 2)

    init {
        var next = 256
        for (i in 0 until 256) {
            val c = if (i in 33..126 || i in 161..172 || i >= 174) i else next++
            forward[i] = c.toChar(); inverse[c] = i
        }
        for (i in pieces.indices) {
            val t = pieces[i]
            ids[t] = i
            if (!control[i] && t.length == 1 && t[0].code < 512) base[t[0].code] = i
        }
    }

    val vocabSize: Int get() = pieces.size

    /** Byte-level BPE (GPT-2 style, spark2_5 pre-tokenizer). Special-token text in [input] is encoded as plain text. */
    fun encode(input: String): IntArray {
        if (input.isEmpty()) return IntArray(0)
        val out = ArrayList<Int>(input.length * 2)
        val m = PART.matcher(input)
        var previous = 0
        val word = IntArray(4096)
        while (m.find()) {
            if (m.start() != previous) throw IllegalArgumentException("unrecognised characters")
            previous = m.end()
            val bytes = m.group().toByteArray(Charsets.UTF_8)
            // very long runs (pasted data): split into chunks the O(n²) merge loop handles quickly
            var off = 0
            while (off < bytes.size) {
                val n = minOf(bytes.size - off, word.size)
                var used = 0
                for (j in off until off + n) word[used++] = base[forward[bytes[j].toInt() and 255].code]
                while (true) {
                    var best = Int.MAX_VALUE; var index = -1
                    for (i in 0 until used - 1) {
                        val r = pairs[key(word[i], word[i + 1])] ?: continue
                        if (r < best) { best = r; index = i }
                    }
                    if (index < 0) break
                    word[index] = best; used--
                    System.arraycopy(word, index + 2, word, index + 1, used - index - 1)
                }
                for (i in 0 until used) out.add(word[i])
                off += n
            }
        }
        if (previous != input.length) throw IllegalArgumentException("unrecognised characters")
        return out.toIntArray()
    }

    /** raw bytes of one token: control tokens (`</think>` …) as their literal text, the rest byte-level decoded. */
    fun bytes(id: Int): ByteArray {
        if (id < 0 || id >= pieces.size) return ByteArray(0)
        val p = pieces[id]
        if (control[id]) return p.toByteArray(Charsets.UTF_8)
        val b = ByteArray(p.length)
        for (j in p.indices) b[j] = inverse[p[j].code].toByte()
        return b
    }

    fun text(tokens: IntArray): String {
        val o = ByteArrayOutputStream()
        for (t in tokens) o.write(bytes(t))
        return String(o.toByteArray(), Charsets.UTF_8)
    }

    /** Streams UTF-8: holds back an incomplete multi-byte sequence until the next token completes it. */
    class Stream(private val tok: ArkeTokenizer) {
        private val pending = ByteArrayOutputStream()
        fun push(id: Int): String {
            pending.write(tok.bytes(id))
            val b = pending.toByteArray()
            val cut = completeLength(b)
            if (cut == 0) return ""
            pending.reset(); pending.write(b, cut, b.size - cut)
            return String(b, 0, cut, Charsets.UTF_8)
        }
        fun finish(): String {
            val b = pending.toByteArray(); pending.reset()
            return if (b.isEmpty()) "" else String(b, Charsets.UTF_8).trimEnd('\uFFFD')
        }
    }

    companion object {
        const val BOS = 0           // <｜start▁of▁sentence｜>
        const val EOS = 1           // <｜end▁of▁sentence｜>
        const val THINK = 3         // <think>
        const val END_THINK = 4     // </think>
        const val SYSTEM = 130972   // <|System|>
        const val USER = 130973     // <|User|>
        const val TOOL = 130974     // <|Tool|>
        const val BOT = 130976      // <|Bot|>
        const val ARCH = "spark2_5"

        private val PART = Regex(
            "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}{1,3}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*|\\s*[\\r\\n]|\\s+(?!\\S)|\\s+",
        ).toPattern()

        /** a reply ends at these (BOS/EOS/pad, the old role markers, FIM, and the chat roles). `<think>` / `</think>` are text. */
        fun stop(id: Int): Boolean = id == BOS || id == EOS || id == 2 || id in 5..13 || id in SYSTEM..130976

        private fun key(a: Int, b: Int): Long = (a.toLong() shl 18) or b.toLong()

        /** bytes of [b] that form complete UTF-8 characters (an unfinished sequence at the end is kept back). */
        fun completeLength(b: ByteArray): Int {
            var i = b.size - 1
            var back = 0
            while (i >= 0 && back < 4) {
                val c = b[i].toInt() and 0xFF
                if (c and 0xC0 != 0x80) {
                    val need = when { c < 0x80 -> 1; c >= 0xF0 -> 4; c >= 0xE0 -> 3; c >= 0xC0 -> 2; else -> 1 }
                    return if (back + 1 >= need) b.size else i
                }
                i--; back++
            }
            return b.size
        }

        /** GGUF header facts used to pick the engine; null = not a readable GGUF. */
        data class Header(val arch: String, val blocks: Long, val embedding: Long, val vocab: Long)

        fun header(file: File): Header? = runCatching {
            Gguf(file).use { g ->
                var arch = ""; var blocks = 0L; var emb = 0L; var vocab = 0L
                g.scan { k, t ->
                    when (k) {
                        "general.architecture" -> { arch = g.value(t) as String; true }
                        "$arch.block_count" -> { blocks = (g.value(t) as Number).toLong(); true }
                        "$arch.embedding_length" -> { emb = (g.value(t) as Number).toLong(); true }
                        "$arch.vocab_size" -> { vocab = (g.value(t) as Number).toLong(); true }
                        else -> false
                    }
                }
                Header(arch, blocks, emb, vocab)
            }
        }.getOrNull()

        /** reads tokens, token types and merges from the GGUF. Throws IOException when they are not there. */
        fun load(file: File): ArkeTokenizer = Gguf(file).use { g ->
            var tokens: Array<String>? = null
            var types: IntArray? = null
            val merges = HashMap<Long, Int>(1 shl 18)
            var mergeList: Array<String>? = null
            g.scan { k, t ->
                when (k) {
                    "tokenizer.ggml.tokens" -> { tokens = g.stringArray(t); true }
                    "tokenizer.ggml.token_type" -> { types = g.intArray(t); true }
                    "tokenizer.ggml.merges" -> { mergeList = g.stringArray(t); true }
                    else -> false
                }
            }
            val tk = tokens ?: throw IOException("GGUF has no tokenizer.ggml.tokens")
            val ml = mergeList ?: throw IOException("GGUF has no tokenizer.ggml.merges")
            val index = HashMap<String, Int>(tk.size * 2)
            for (i in tk.indices) index[tk[i]] = i
            for (rule in ml) {
                val split = rule.indexOf(' ')
                if (split <= 0) continue
                val a = index[rule.substring(0, split)] ?: continue
                val b = index[rule.substring(split + 1)] ?: continue
                val merged = index[rule.substring(0, split) + rule.substring(split + 1)] ?: continue
                merges.putIfAbsent(key(a, b), merged)
            }
            // rank = merged token id (Spark: merge rules are in id order, as SparkText checked)
            val ty = types
            val control = BooleanArray(tk.size) { i -> ty != null && i < ty.size && (ty[i] == 3 || ty[i] == 4) }
            ArkeTokenizer(tk, control, merges)
        }
    }

    /** Minimal sequential GGUF key/value reader (little-endian). */
    private class Gguf(file: File) : AutoCloseable {
        private val input: InputStream = BufferedInputStream(FileInputStream(file), 1 shl 20)
        private val data = DataInputStream(input)
        private val count: Long

        init {
            val magic = ByteArray(4); data.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "GGUF") throw IOException("not a GGUF file")
            val version = u32()
            if (version < 2) throw IOException("GGUF v$version not supported")
            u64() // tensor count
            count = u64()
        }

        private fun u8(): Int = data.readUnsignedByte()
        private fun u32(): Long = Integer.toUnsignedLong(Integer.reverseBytes(data.readInt()))
        private fun u64(): Long = java.lang.Long.reverseBytes(data.readLong())
        private fun str(): String {
            val n = u64()
            if (n < 0 || n > (1 shl 24)) throw IOException("bad GGUF string")
            val b = ByteArray(n.toInt()); data.readFully(b); return String(b, Charsets.UTF_8)
        }

        /** calls [visit] for each key with its type; visit returns true when it consumed the value. Stops after the kv section. */
        fun scan(visit: (String, Int) -> Boolean) {
            for (i in 0 until count) {
                val k = str(); val t = u32().toInt()
                if (!visit(k, t)) skip(t)
            }
        }

        fun value(t: Int): Any = when (t) {
            0 -> u8().toByte(); 1 -> u8().toByte(); 7 -> u8() != 0
            2, 3 -> java.lang.Short.reverseBytes(data.readShort()).toInt()
            4 -> u32(); 5 -> Integer.reverseBytes(data.readInt())
            6 -> java.lang.Float.intBitsToFloat(Integer.reverseBytes(data.readInt()))
            8 -> str()
            10, 11 -> u64()
            12 -> java.lang.Double.longBitsToDouble(u64())
            9 -> { val et = u32().toInt(); val n = u64(); val l = ArrayList<Any>(); for (j in 0 until n) l.add(value(et)); l }
            else -> throw IOException("GGUF type $t")
        }

        fun stringArray(t: Int): Array<String> {
            if (t != 9) throw IOException("expected array")
            val et = u32().toInt(); val n = u64()
            if (et != 8 || n < 0 || n > 4_000_000) throw IOException("expected string array")
            return Array(n.toInt()) { str() }
        }

        fun intArray(t: Int): IntArray {
            if (t != 9) throw IOException("expected array")
            val et = u32().toInt(); val n = u64()
            if (n < 0 || n > 4_000_000) throw IOException("bad array")
            return IntArray(n.toInt()) { (value(et) as Number).toInt() }
        }

        private fun skip(t: Int) {
            when (t) {
                0, 1, 7 -> data.skipBytes(1)
                2, 3 -> data.skipBytes(2)
                4, 5, 6 -> data.skipBytes(4)
                10, 11, 12 -> skipFully(8)
                8 -> skipFully(u64())
                9 -> { val et = u32().toInt(); val n = u64(); for (j in 0 until n) skip(et) }
                else -> throw IOException("GGUF type $t")
            }
        }

        private fun skipFully(n: Long) {
            var left = n
            while (left > 0) {
                val s = data.skip(left)
                if (s <= 0) { if (data.read() < 0) throw EOFException(); left-- } else left -= s
            }
        }

        override fun close() = input.close()
    }
}
