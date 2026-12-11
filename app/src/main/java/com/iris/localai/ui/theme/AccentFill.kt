package com.iris.localai.ui.theme

/**
 * 3.5.1 第 4 包（I-047，RJ 12-11）：按钮 / 卡片的纯色底一律取「当前主题主色」（[IrisColors.accent]，
 * 即 外观 › 配色 选中的那一套，浅色 / 夜间各用自己的一档），不再写死品牌色 #5B6FF5。
 * 上面放白字 / 白图标，所以主色太亮时按同一色相往深压一点，直到白字对比度 ≥ [MIN_CONTRAST]（WCAG AA 正文）；
 * 已经够深的主色原样使用。纯函数，单测直接测。
 */
object AccentFill {
    const val MIN_CONTRAST = 4.5
    /** 每次压暗的步长与上限（最多压到原亮度的 40 %，任何主色都远到不了这里）。 */
    private const val STEP = 0.02
    private const val MAX_DARKEN = 0.6

    /** 白字可用的纯色底（ARGB，不透明）。 */
    fun onWhite(accent: Long): Long {
        val base = accent or 0xFF000000L
        var t = 0.0
        var c = base
        while (contrast(0xFFFFFFFFL, c) < MIN_CONTRAST && t < MAX_DARKEN) {
            t += STEP
            c = darken(base, t)
        }
        return c
    }

    /** 同一色相按比例压暗（t = 0 原色，1 = 黑）。 */
    fun darken(argb: Long, t: Double): Long {
        fun ch(s: Int) = ((argb shr s) and 0xFF).toDouble()
        fun m(v: Double) = Math.round(v * (1 - t)).toLong().coerceIn(0, 255)
        return 0xFF000000L or (m(ch(16)) shl 16) or (m(ch(8)) shl 8) or m(ch(0))
    }

    /** WCAG 对比度。 */
    fun contrast(a: Long, b: Long): Double {
        fun lum(c: Long): Double {
            fun ch(s: Int): Double { val v = ((c shr s) and 0xFF) / 255.0; return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
        }
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
}
