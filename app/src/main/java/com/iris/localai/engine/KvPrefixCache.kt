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
    fun tag(path: String, sizeAndTime: Pair<Long, Long>, kvType: Int, flash: Boolean, gpu: Boolean, mtp: Int,
            expertUsed: Int = 0, build: String = "", moeCpu: Boolean = false, env: String = ""): String =
        "$path|${sizeAndTime.first}|${sizeAndTime.second}|kv$kvType|fa${if (flash) 1 else 0}|${if (gpu) "gpu" else "cpu"}|mtp$mtp" +
            (if (expertUsed > 0) "|e$expertUsed" else "") + (if (build.isNotEmpty()) "|b$build" else "") +
            (if (moeCpu) "|moecpu" else "") + (if (env.isNotEmpty()) "|$env" else "")

    /**
     * 3.4.1：「HHHH…」乱码修复。以前的标签不含上下文长度、批大小、视觉投影（mmproj，开 / 关时 Qwen-VL
     * 的位置编码不同）、LES、实际 GPU 与系统（驱动）版本：这些变了仍读回旧 KV，输出就会一直重复同一个字。
     * 这里把它们都并进标签，任何一项不同就是另一份缓存（旧的按最近使用自然淘汰）。纯函数。
     */
    fun envTag(ctx: Int, batch: Int, mmproj: String?, mmprojSize: Long, mmprojGpu: Boolean, les: Boolean, gpuName: String, system: String): String =
        "c$ctx|nb$batch|mm${mmproj?.substringAfterLast('/') ?: "-"}:$mmprojSize:${if (mmprojGpu) "g" else "c"}|les${if (les) 1 else 0}|" +
            "g${gpuName.hashCode().toUInt().toString(16)}|s${system.hashCode().toUInt().toString(16)}"

    /**
     * 3.2.3：GPU（OpenCL）+ 量化 KV（Q8_0/Q4_0，需闪电注意力）时不落盘。ggml-opencl 的 set_tensor
     * 把整块量化 KV 当权重转成 SoA 布局（还按整块大小读数据），从盘里读回的 KV 因此全乱，
     * 模型就会一直吐「hhh」之类同一个字；清缓存删掉 .kvc 后第一次正常、下一次命中又坏。
     */
    fun supported(gpu: Boolean, flash: Boolean, kvType: Int): Boolean = !(gpu && flash && kvType > 0)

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
