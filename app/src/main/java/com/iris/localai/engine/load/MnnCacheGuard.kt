package com.iris.localai.engine.load

import java.io.File

/**
 * 4.0.1（issue #45）：MNN 的权重 mmap 缓存（`cacheDir/mnn/<hash>/`）坏了就整份丢掉，不再一直乱码。
 *
 * MNN 只看 `*sync.static` 标记：标记在，就不再写权重，直接读缓存文件。加载途中进程死掉、
 * 或者系统空间紧时删掉了部分缓存文件，标记还在而权重不完整 → 模型读到空权重，回复全是
 * 「HHHH」，重启、开新对话都没用，只有清缓存才好；老版 MNN 遇到文件变短还会直接空指针闪退。
 *
 * 做法：每次加载前先检查再删掉自己的 [MARKER]，加载成功后重写它，里面记下当时每个缓存文件的
 * 大小。下次加载前：
 *  - 目录里有文件却没有 [MARKER] → 上次加载没走完（闪退 / 被杀），整份清掉；
 *  - 记下的文件少了或大小不对 → 被删过 / 截断过，整份清掉。
 * 之后多出来的文件（比如第一次回复时才写的 sync 标记）不算坏。
 */
object MnnCacheGuard {
    const val MARKER = "iris-cache-ok"

    enum class Verdict { EMPTY, OK, UNFINISHED, DAMAGED }

    fun check(dir: File): Verdict {
        val marker = File(dir, MARKER)
        if (!marker.isFile) return if (dir.listFiles().orEmpty().none { it.name != "$MARKER.tmp" }) Verdict.EMPTY else Verdict.UNFINISHED
        val recorded = parse(runCatching { marker.readText() }.getOrNull() ?: return Verdict.DAMAGED) ?: return Verdict.DAMAGED
        for ((name, size) in recorded) {
            val f = File(dir, name)
            if (!f.isFile || f.length() != size) return Verdict.DAMAGED
        }
        return Verdict.OK
    }

    /** 加载前调用：坏的整份清掉，然后删掉标记（加载成功前都算「没走完」）。返回是否清过。 */
    fun beforeLoad(dir: File): Boolean {
        val wipe = when (check(dir)) { Verdict.UNFINISHED, Verdict.DAMAGED -> true; else -> false }
        if (wipe) {
            dir.listFiles().orEmpty().forEach { it.deleteRecursively() }
        } else {
            File(dir, MARKER).delete()
        }
        dir.mkdirs()
        return wipe
    }

    /** 加载成功后调用：记下每个缓存文件的大小。 */
    fun afterLoad(dir: File) {
        val lines = dir.listFiles().orEmpty()
            .filter { it.isFile && it.name != MARKER }
            .sortedBy { it.name }
            .joinToString("\n") { "${it.length()}\t${it.name}" }
        runCatching {
            val tmp = File(dir, "$MARKER.tmp")
            tmp.writeText("v1\n$lines")
            if (!tmp.renameTo(File(dir, MARKER))) { tmp.delete() }
        }
    }

    internal fun parse(text: String): Map<String, Long>? {
        val rows = text.split('\n')
        if (rows.firstOrNull() != "v1") return null
        val out = LinkedHashMap<String, Long>()
        for (r in rows.drop(1)) {
            if (r.isEmpty()) continue
            val tab = r.indexOf('\t')
            if (tab <= 0) return null
            val size = r.substring(0, tab).toLongOrNull() ?: return null
            out[r.substring(tab + 1)] = size
        }
        return out
    }
}
