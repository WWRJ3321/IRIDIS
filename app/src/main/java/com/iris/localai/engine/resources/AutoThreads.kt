package com.iris.localai.engine.resources

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 3.1：按机型 + 模型自动选线程数（llama.cpp CPU，用户没手动指定线程时）。
 * 不另外跑测试：前几次正常回复轮流用 [candidates] 里的线程数，各记两次解码速度，
 * 之后固定用最快的（比档位默认快不到 5% 就仍用默认）。发热降频时不记录。
 */
object AutoThreads {
    const val SAMPLES = 2
    const val MIN_TOKENS = 32
    const val MIN_GAIN = 1.05f

    @Serializable
    data class Entry(val base: Int, val tps: Map<Int, List<Float>> = emptyMap(), val locked: Int = 0)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    @Volatile private var file: File? = null
    private var cache: MutableMap<String, Entry>? = null

    fun init(filesDir: File) { file = File(filesDir, "autothreads.json") }

    // ---- 纯函数（单测） ----
    /** 档位默认线程数上下各 2，限在 [2, maxCores]。 */
    fun candidates(base: Int, maxCores: Int): List<Int> =
        listOf(base - 2, base, base + 2).map { it.coerceIn(2, maxOf(2, maxCores)) }.distinct().sorted()

    /** 这次用几线程：已固定就用固定值；否则轮到样本最少的候选（并列取 base 优先）。 */
    fun pick(e: Entry?, base: Int, maxCores: Int): Int {
        if (e != null && e.base == base && e.locked > 0) return e.locked
        val c = candidates(base, maxCores)
        val tps = if (e?.base == base) e.tps else emptyMap()
        return c.minWithOrNull(compareBy<Int> { tps[it]?.size ?: 0 }.thenBy { if (it == base) 0 else 1 }) ?: base
    }

    /** 记一次速度；候选都够 [SAMPLES] 次就固定最快的。 */
    fun record(e: Entry?, base: Int, maxCores: Int, threads: Int, tps: Float): Entry {
        val cur = if (e?.base == base) e else Entry(base)
        if (cur.locked > 0 || tps <= 0f) return cur
        val c = candidates(base, maxCores)
        if (threads !in c) return cur
        val m = cur.tps.toMutableMap()
        m[threads] = ((m[threads] ?: emptyList()) + tps).takeLast(SAMPLES)
        var next = cur.copy(tps = m)
        if (c.all { (m[it]?.size ?: 0) >= SAMPLES }) {
            val avg = c.associateWith { t -> m[t]!!.average().toFloat() }
            val best = avg.maxByOrNull { it.value }!!
            val baseTps = avg[base] ?: 0f
            next = next.copy(locked = if (best.key != base && best.value >= baseTps * MIN_GAIN) best.key else base)
        }
        return next
    }

    // ---- 存取 ----
    @Synchronized private fun all(): MutableMap<String, Entry> = cache ?: run {
        val m = runCatching { file?.takeIf { it.isFile }?.readText()?.let { json.decodeFromString<Map<String, Entry>>(it) } }.getOrNull()
        (m?.toMutableMap() ?: mutableMapOf()).also { cache = it }
    }

    @Synchronized fun threadsFor(key: String, base: Int, maxCores: Int): Int = pick(all()[key], base, maxCores)

    @Synchronized fun report(key: String, base: Int, maxCores: Int, threads: Int, tokens: Int?, tps: Float?) {
        if ((tokens ?: 0) < MIN_TOKENS || tps == null) return
        val m = all()
        val old = m[key]
        val n = record(old, base, maxCores, threads, tps)
        if (n == old) return
        m[key] = n
        runCatching { file?.writeText(json.encodeToString(kotlinx.serialization.builtins.MapSerializer(String.serializer(), Entry.serializer()), m)) }
    }

    @Synchronized fun lockedFor(key: String): Int = all()[key]?.locked ?: 0
    @Synchronized fun clear() { cache = mutableMapOf(); runCatching { file?.delete() } }
}
