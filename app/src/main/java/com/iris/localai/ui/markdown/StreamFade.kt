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
}
