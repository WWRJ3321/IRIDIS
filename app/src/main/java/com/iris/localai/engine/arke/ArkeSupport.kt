package com.iris.localai.engine.arke

import android.content.Context
import java.io.File

/**
 * 4.0.0 Beta5 实验性引擎（ARKE Spark）：哪些模型能走它、给多大上下文和线程，以及崩溃保护。
 * Pure parts unit-tested (V4000029Test).
 */
object ArkeSupport {
    const val MAX_CONTEXT = 8192
    const val MIN_CONTEXT = 512
    private const val MARKER = "arke-running"
    private const val TRIPPED = "arke-tripped"

    /** Spark X2.6 1.7B layout (the engine's dims are fixed): arch spark2_5, 28 blocks, 2048 wide, 131072 vocab. */
    fun headerOk(h: ArkeTokenizer.Companion.Header?): Boolean =
        h != null && h.arch == ArkeTokenizer.ARCH && h.blocks == 28L && h.embedding == 2048L && (h.vocab == 0L || h.vocab == 131072L)

    private val cache = HashMap<String, Boolean>()

    /** reads the GGUF header once per file (path + size + mtime). */
    fun eligible(file: File): Boolean {
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
        synchronized(cache) { cache[key]?.let { return it } }
        val ok = file.isFile && headerOk(ArkeTokenizer.header(file))
        synchronized(cache) { cache[key] = ok }
        return ok
    }

    /** IRIDIS context setting → engine capacity (global-layer KV ≈ 14 KB per token, 8192 ≈ 115 MB). */
    fun capacity(requested: Int): Int = (if (requested <= 0) 4096 else requested).coerceIn(MIN_CONTEXT, MAX_CONTEXT)

    /** IRIDIS thread plan → engine threads (its pool takes 1…8). */
    fun threads(requested: Int): Int = (if (requested <= 0) 4 else requested).coerceIn(1, 8)

    /**
     * A native crash inside the engine leaves the marker behind (the finally never runs); the next start
     * then sees it and stops offering the engine ([tripped]) until the user turns the switch off and on.
     */
    fun <T> guarded(context: Context?, block: () -> T): T {
        val dir = context?.filesDir ?: return block()
        val m = File(dir, MARKER)
        runCatching { m.writeText(System.currentTimeMillis().toString()) }
        try { return block() } finally { runCatching { m.delete() } }
    }

    /** true after a crash in the engine (marker left over from the last run). */
    fun tripped(context: Context): Boolean {
        val dir = context.filesDir
        val m = File(dir, MARKER)
        if (m.exists()) { runCatching { m.delete(); File(dir, TRIPPED).writeText("1") } }
        return File(dir, TRIPPED).exists()
    }

    /** the switch was turned on again: give the engine another chance. */
    fun reset(context: Context) { runCatching { File(context.filesDir, TRIPPED).delete(); File(context.filesDir, MARKER).delete() } }
}
