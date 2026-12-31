package com.iris.localai.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle

/**
 * 3.7.5（RJ 12-19 对比 Claude 录屏）：生成中最新的几个字由浅到深「晕开」。纯逻辑，单测 V3070501Test。
 * 尾部 [TAIL] 个字：越新越浅（最新的约 [MIN_ALPHA]），[progress] 0 → 1 时整体走到不透明。
 */
object StreamFade {
    const val TAIL = 10
    const val MIN_ALPHA = 0.12f
    const val SETTLE_MS = 320

    /** 倒数第 [fromEnd] 个字（0 = 最新）在 [progress] 时的不透明度。 */
    fun alpha(fromEnd: Int, progress: Float): Float {
        if (fromEnd >= TAIL) return 1f
        val base = MIN_ALPHA + (1f - MIN_ALPHA) * (fromEnd.toFloat() / TAIL)
        val p = progress.coerceIn(0f, 1f)
        return base + (1f - base) * p
    }

    fun apply(text: AnnotatedString, color: Color, progress: Float): AnnotatedString {
        if (progress >= 1f || text.isEmpty() || color == Color.Unspecified) return text
        val n = text.length
        val b = AnnotatedString.Builder(text)
        var k = 0
        var i = n
        while (i > 0 && k < TAIL) {
            var start = i - 1
            if (start > 0 && text[start].isLowSurrogate() && text[start - 1].isHighSurrogate()) start-- // emoji 不拆
            if (!text[start].isWhitespace()) {
                b.addStyle(SpanStyle(color = color.copy(alpha = color.alpha * alpha(k, progress))), start, i)
                k++
            }
            i = start
        }
        return b.toAnnotatedString()
    }

    /**
     * 4.0.0 Beta6 第6包：按「每个字自己的年龄」淡入。以前每来一批字整条尾巴从 0 重来，
     * 刚变实的字又被压灰，出字快时尾巴一直一亮一暗（RJ 12-24 录屏「一直闪」）。
     * 现在每批字只走一次 0→1，已经变实的字不会再变灰。
     */
    fun ageAlpha(ageMs: Long): Float {
        val t = (ageMs.toFloat() / SETTLE_MS).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) // 先快后慢
        return MIN_ALPHA + (1f - MIN_ALPHA) * e
    }

    /** 一批新字：[start, end) 与它出现的时刻（纳秒）。 */
    data class Batch(val start: Int, val end: Int, val bornNanos: Long)

    fun settled(batches: List<Batch>, nowNanos: Long): Boolean =
        batches.all { (nowNanos - it.bornNanos) / 1_000_000L >= SETTLE_MS }

    fun applyAged(text: AnnotatedString, color: Color, batches: List<Batch>, nowNanos: Long): AnnotatedString {
        if (batches.isEmpty() || text.isEmpty() || color == Color.Unspecified) return text
        val n = text.length
        var b: AnnotatedString.Builder? = null
        for (x in batches) {
            val s0 = x.start.coerceIn(0, n); val e0 = x.end.coerceIn(0, n)
            if (s0 >= e0) continue
            val a = ageAlpha((nowNanos - x.bornNanos) / 1_000_000L)
            if (a >= 1f) continue
            if (b == null) b = AnnotatedString.Builder(text)
            b.addStyle(SpanStyle(color = color.copy(alpha = color.alpha * a)), s0, e0)
        }
        return b?.toAnnotatedString() ?: text
    }
}
