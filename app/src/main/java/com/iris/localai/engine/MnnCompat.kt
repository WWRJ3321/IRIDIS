package com.iris.localai.engine

import java.io.File

/**
 * 3.7.8（RJ 12-20 修 MNN 加载闪退）：taobao-mnn 11 月起重新导出的模型（Qwen3.5 等）在
 * refresh_metadata.json 里写了 minimum_mnn_version（例如 3.6.2），tokenizer.mtok 是新格式。
 * 内置的 MNN（9f097c5，3.6.1）读新格式会越界，直接在 nativeLoad 里 SIGSEGV（memcpy）。
 * 加载前先比版本，太新就报错不加载，不再闪退。
 */
object MnnCompat {
    /** libiris_mnn.so 里编进去的 MNN 版本。升级预编译库时一起改。 */
    const val BUNDLED = "3.6.2" // 4.0.0 Beta1：升到 MNN b0239771（3.6.2）

    private val MIN_RE = Regex("\"minimum_mnn_version\"\\s*:\\s*\"([0-9][0-9.]*)\"")

    fun requiredVersion(dir: File): String? {
        val f = File(dir, "refresh_metadata.json")
        if (!f.isFile || f.length() > 2_000_000) return null
        return runCatching { MIN_RE.find(f.readText())?.groupValues?.get(1) }.getOrNull()
    }

    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** 不兼容时返回给用户看的原因；能加载返回 null。 */
    fun problem(dir: File, bundled: String = BUNDLED): String? {
        val need = requiredVersion(dir) ?: return null
        if (compare(need, bundled) <= 0) return null
        return "这个 MNN 模型需要 MNN $need 以上，IRIDIS 内置的是 $bundled，直接加载会闪退。请等 IRIDIS 升级 MNN，或换用 GGUF 版本。"
    }
}
