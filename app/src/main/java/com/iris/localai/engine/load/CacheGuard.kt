package com.iris.localai.engine.load

import java.io.File

/**
 * 3.4.1：「HHHH…」乱码（清除 App 缓存后恢复）的缓存校验与自愈。
 * - [stamp]：cacheDir 下影响推理结果的目录（kvprefix 提示 KV、opencl 编译好的 GPU 内核、les 清单）各放一个
 *   `.stamp`，内容 = App versionCode + 系统指纹（含 GPU 驱动升级）+ 芯片；不一致就清空目录再盖新章。
 * - [Degenerate]：回复开头 32 个字母 / 数字全是同一个字（或前 32 段完全相同）= 输出坏了。
 */
object CacheGuard {
    const val STAMP = ".stamp"
    val DIRS = listOf("kvprefix", "opencl", "les")

    fun key(versionCode: Int, fingerprint: String, soc: String): String = "v$versionCode|$fingerprint|$soc"

    /** 章不一致 → 清空 [dir]（保留目录）并写新章；返回是否清过。 */
    fun stamp(dir: File, key: String): Boolean {
        dir.mkdirs()
        val f = File(dir, STAMP)
        val old = runCatching { f.readText() }.getOrNull()
        if (old == key) return false
        dir.listFiles().orEmpty().forEach { if (it.isDirectory) it.deleteRecursively() else it.delete() }
        runCatching { f.writeText(key) }
        return old != null
    }

    /** 清空这几个缓存目录（输出坏了时用）；返回删掉的字节数。 */
    fun clearAll(cacheDir: File): Long {
        var b = 0L
        for (n in DIRS) File(cacheDir, n).listFiles().orEmpty().filter { it.name != STAMP }.forEach { f ->
            b += if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
        return b
    }

    /** 回复开头的乱码检测（只看开头，判定后不再计）。 */
    class Degenerate(private val need: Int = 32) {
        private val sb = StringBuilder()
        private var pieces = 0
        private var firstPiece: String? = null
        private var samePieces = true
        var decided = false; private set
        var bad = false; private set

        /** 喂一段输出；返回 true = 刚判定为乱码。 */
        fun feed(text: String): Boolean {
            if (decided) return false
            if (text.isNotEmpty()) {
                pieces++
                if (firstPiece == null) firstPiece = text else if (text != firstPiece) samePieces = false
            }
            for (ch in text) if (ch.isLetterOrDigit()) sb.append(ch)
            if (sb.length >= need) {
                decided = true
                bad = sb.substring(0, need).all { it == sb[0] } || (samePieces && pieces >= 8)
            } else if (pieces >= need) {
                decided = true
                bad = samePieces && firstPiece!!.isNotBlank()
            }
            return bad
        }

        /** 输出提前结束：不够长就当正常。 */
        fun close() { decided = true }
    }
}
