package com.iris.localai.data

/**
 * 3.7.0 顶栏三区的摆放（主页顶栏、主页布局页预览共用，纯函数，V3070001Test）。单位 px。
 * - 右区贴右；中区尽量正中，但不压右区（留 [gap]）；左区拿中区左边（或右区左边）剩下的宽度。
 */
object TopZones {
    /** 中区左边 x。 */
    fun centerX(width: Int, centerW: Int, endW: Int, gap: Int, hasCenter: Boolean, hasEnd: Boolean): Int {
        if (!hasCenter) return width
        val right = width - (if (hasEnd) endW + gap else 0)
        return ((width - centerW) / 2).coerceAtMost(right - centerW).coerceAtLeast(0)
    }

    /** 左区最多多宽。 */
    fun startMax(width: Int, centerX: Int, endW: Int, gap: Int, hasCenter: Boolean, hasEnd: Boolean): Int = when {
        hasCenter -> centerX - gap
        hasEnd -> width - endW - gap
        else -> width
    }

    /**
     * 拖动时落到哪个区：手指 x 到三个区（[starts] / [centers] / [ends] 是各区现在的左右边，中区空时是正中的占位格）的水平距离最近的那个；
     * 一样近时中区优先（只有在空白处才会一样近）。
     */
    fun nearest(x: Float, start: ClosedFloatingPointRange<Float>?, center: ClosedFloatingPointRange<Float>?, end: ClosedFloatingPointRange<Float>?): HomeLayout.Zone {
        fun d(r: ClosedFloatingPointRange<Float>?) = when {
            r == null -> Float.MAX_VALUE
            x < r.start -> r.start - x
            x > r.endInclusive -> x - r.endInclusive
            else -> 0f
        }
        val ds = d(start); val dc = d(center); val de = d(end)
        return when {
            dc <= ds && dc <= de -> HomeLayout.Zone.CENTER
            ds <= de -> HomeLayout.Zone.START
            else -> HomeLayout.Zone.END
        }
    }
}
