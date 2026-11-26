package com.iris.localai.engine

import android.content.Context
import java.io.File

/**
 * 3.1：系统提示（角色卡 / 智能体规则 / 知识库前缀）的 KV 落盘。原生库在新对话首次预填充后写
 * `<hash>.kvc`（MTP 另有 `.kvc.d`），之后同模型同设置的新对话直接读回，跳过这段预填充。
 * 放在 cacheDir：系统空间紧张时可以清；这里按最近使用保留到 [MAX_BYTES]。
 */
object KvPrefixCache {
    const val DIR = "kvprefix"
    const val MAX_BYTES = 1024L * 1024 * 1024

    fun dir(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

    /** 模型文件 + KV 设置；任何一项变了就是另一份缓存。纯函数。 */
    fun tag(path: String, sizeAndTime: Pair<Long, Long>, kvType: Int, flash: Boolean, gpu: Boolean, mtp: Int): String =
        "$path|${sizeAndTime.first}|${sizeAndTime.second}|kv$kvType|fa${if (flash) 1 else 0}|${if (gpu) "gpu" else "cpu"}|mtp$mtp"

    /** 删半截的 .tmp，再按最近使用保留到 [max]（.kvc 与它的 .d 一起算、一起删）。 */
    fun prune(dir: File, max: Long = MAX_BYTES) {
        val all = dir.listFiles().orEmpty()
        all.filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        val groups = victims(all.filter { it.name.endsWith(".kvc") }.map { k ->
            val d = File(k.path + ".d")
            Triple(k.name, k.lastModified(), k.length() + (if (d.isFile) d.length() else 0L))
        }, max)
        groups.forEach { n -> File(dir, n).delete(); File(dir, "$n.d").delete() }
        // 孤立的 .d（主文件已没了）
        dir.listFiles().orEmpty().filter { it.name.endsWith(".kvc.d") && !File(it.path.removeSuffix(".d")).exists() }.forEach { it.delete() }
    }

    /** (名字, 最近使用, 大小) → 要删的名字：从最旧的删到总量不超过 [max]。纯函数。 */
    fun victims(files: List<Triple<String, Long, Long>>, max: Long): List<String> {
        var total = files.sumOf { it.third }
        val out = ArrayList<String>()
        for (f in files.sortedBy { it.second }) {
            if (total <= max) break
            out += f.first; total -= f.third
        }
        return out
    }

    fun size(context: Context): Long = File(context.cacheDir, DIR).listFiles().orEmpty().sumOf { it.length() }
    fun clear(context: Context) { File(context.cacheDir, DIR).listFiles().orEmpty().forEach { it.delete() } }
}
