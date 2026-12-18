package com.iris.localai.ui.chat

import kotlin.math.abs
import kotlin.math.exp

/**
 * 3.7.2（RJ 12-18「历史聊天非线性滑动（类似苹果的那个曲线动画）加入轻微延迟」）：侧栏聊天记录滑动时，
 * 行稍微跟不上手指——离手指越远落后越多（手指下那行不落后），松手 / 停下后沿指数曲线追上，像 iOS 信息的气泡。
 *
 * 纯逻辑在这里（单测）；接线在 [HistoryDrawer]：列表视口的 NestedScrollConnection.onPostScroll 拿列表真正滚掉的量
 * 调 [add]，只在落后量不为 0 时逐帧 [decay]（停下就不跑帧）；每行 graphicsLayer 里 translationY 加上 落后量 × [weight]。
 * 系统关动画、生成中（LocalDecorativeMotion = false）、拖动排序中不做。
 */
internal object HistoryLag {
    /** 列表每滚 1 px 记下多少落后量。 */
    const val GAIN = 0.15f
    /** 最多落后多少 dp（轻微）。 */
    const val MAX_DP = 10f
    /** 追上的时间常数（毫秒）：每过这么久落后量剩 1/e，曲线先快后慢。 */
    const val TAU_MS = 120f
    /** 离手指这么多行及以外按满落后算。 */
    const val FULL_ROWS = 6f
    /** 落后量小于这么多 px 直接归零、停帧。 */
    const val REST_PX = 0.3f

    /** 列表滚了 [scrolled] px（与内容移动同向）后的落后量：方向与滚动相反，夹在 ±[maxPx]。 */
    fun add(lag: Float, scrolled: Float, maxPx: Float): Float = (lag - scrolled * GAIN).coerceIn(-maxPx, maxPx)

    /** 过了 [dtMs] 毫秒后的落后量（指数追上，太小归零）。 */
    fun decay(lag: Float, dtMs: Float): Float {
        if (dtMs <= 0f) return lag
        val v = lag * exp(-dtMs / TAU_MS)
        return if (abs(v) < REST_PX) 0f else v
    }

    /** 第 [rowIndex] 行的落后比例：手指下那行 [anchorIndex] 为 0，越远越大，[FULL_ROWS] 行外为 1。 */
    fun weight(rowIndex: Int, anchorIndex: Int): Float = (abs(rowIndex - anchorIndex) / FULL_ROWS).coerceIn(0f, 1f)
}
