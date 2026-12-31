package com.iris.localai.ui.components

/**
 * 4.0.0 Beta4 第 5 包（RJ 12-22「千万不要拓展太大」）：热区只比看得见的大 15–30%。
 *
 * 纯计算，不碰 Compose（可在 JVM 单测）。Compose 默认会把小于 48 dp 的可点元素在空白处补到
 * 48×48（ViewConfiguration.minimumTouchTargetSize）；[CappedTouchTarget] 用这里算出的值替换那一维，
 * 热区 = 可见尺寸 × [FACTOR]（钳在 [MIN_FACTOR]..[MAX_FACTOR]），每边最多 [MAX_SIDE_DP]，
 * 且不超过与相邻可点元素间距的一半（两边的热区永不重叠）。
 */
object TouchTargetMath {
    /** 唯一的放大倍数常量。 */
    const val FACTOR = 1.25f
    const val MIN_FACTOR = 1.15f
    const val MAX_FACTOR = 1.30f
    /** 每边最多多出这么多（dp）。 */
    const val MAX_SIDE_DP = 10f

    /** 倍数钳到 1.15–1.30。 */
    fun factor(f: Float = FACTOR): Float = if (f.isNaN()) FACTOR else f.coerceIn(MIN_FACTOR, MAX_FACTOR)

    /**
     * 一维的热区尺寸（与 [visual] 同单位）：两边对称各加
     * min((visual×factor − visual)/2, maxSide, gapBefore/2, gapAfter/2)，不小于 0。
     * [visual] ≤ 0（还没量出来）返回 0：不扩展。
     */
    fun target(
        visual: Float,
        maxSide: Float = MAX_SIDE_DP,
        gapBefore: Float = Float.POSITIVE_INFINITY,
        gapAfter: Float = Float.POSITIVE_INFINITY,
        f: Float = FACTOR,
    ): Float {
        if (!(visual > 0f)) return 0f
        val side = minOf((visual * factor(f) - visual) / 2f, maxSide, gapBefore / 2f, gapAfter / 2f).coerceAtLeast(0f)
        return visual + 2f * side
    }
}
