package com.iris.localai.engine

import java.util.Locale

/** 3.1：测速结果的纯文本（复制用）。纯函数。 */
object BenchText {
    private fun f1(v: Float) = String.format(Locale.US, "%.1f", v)

    fun format(device: String, model: String, backend: String, rows: List<BenchResult>, extra: BenchExtra, version: String = com.iris.localai.BuildConfig.VERSION_NAME): String = buildString {
        append("IRIDIS ").append(version).append('\n')
        append(device).append('\n')
        if (model.isNotBlank()) append(model).append('\n')
        append(backend).append('\n')
        append("threads | prefill t/s | decode t/s | TTFT\n")
        for (r in rows) append(if (r.threads == 0) "-" else "${r.threads}").append(" | ").append(f1(r.prefillTps)).append(" | ")
            .append(f1(r.decodeTps)).append(" | ").append(r.firstTokenMs).append(" ms\n")
        if (extra.longTokens > 0) append("long prompt ").append(extra.longTokens).append(" tok: ").append(f1(extra.longPrefillTps))
            .append(" t/s, ").append(extra.longFirstMs).append(" ms\n")
        if (!extra.tempStart.isNaN() && !extra.tempEnd.isNaN()) append("temp ").append(f1(extra.tempStart)).append(" → ").append(f1(extra.tempEnd)).append(" °C\n")
    }.trimEnd()
}
