package com.iris.localai.data

import kotlin.math.roundToInt

/**
 * 3.7.0（RJ 12-16）：性能与资源里发热只留「限速温度」「终止温度」两根滑块，没有开关；拉到最右端 = 「无限制」= 关。纯函数（V3070001Test）。
 *
 * 存的值不变（AppSettings.thermalLimitC / thermalCutoffC，0 = 关，否则是温度），所以老设置不用改写就「迁移」好了：
 * 原来开关关着（0）→ 滑块在最右端、显示「无限制」；原来开着 → 滑块停在原温度。
 * 滑块范围 = [min, max + 1]，每 1°C 一格，最后一格（max + 1）就是「无限制」。
 */
object ThermalSlider {
    /** 存的温度 → 滑块位置（0 / 负数 = 最右端）。 */
    fun position(c: Int, min: Int, max: Int): Float = if (c <= 0) (max + 1).toFloat() else c.coerceIn(min, max).toFloat()

    /** 滑块位置 → 存的温度；拉过 [max]（最右端）= 0（关）。 */
    fun value(pos: Float, min: Int, max: Int): Int {
        val r = pos.roundToInt()
        return if (r > max) 0 else r.coerceIn(min, max)
    }

    fun range(min: Int, max: Int): ClosedFloatingPointRange<Float> = min.toFloat()..(max + 1).toFloat()

    /** Slider 的 steps（两端之间的格数）：min..max+1 共 max − min + 2 个位置。 */
    fun steps(min: Int, max: Int): Int = max - min

    fun unlimited(c: Int): Boolean = c <= 0

    /** 4.0.0 Beta5（#42）：限速 45°C 起、终止 50°C 起提醒「偏高」（终止默认 48°C，不该一进来就报警）。 */
    const val WARN_C = 45
    const val CUTOFF_WARN_C = 50
    fun warn(c: Int, at: Int = WARN_C): Boolean = c >= at

    /** 从有限制拉到「无限制」要先确认。 */
    fun needsConfirm(old: Int, new: Int): Boolean = new <= 0 && old > 0
}
