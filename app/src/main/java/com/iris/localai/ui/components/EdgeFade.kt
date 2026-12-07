package com.iris.localai.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp

/**
 * 3.3.5 聊天列表上下边缘渐隐：滚到顶栏 / 输入框底下的内容渐渐变透明，最外侧一小段再加一点点模糊。
 * 静止时第一条 / 最后一条消息完全不受影响（渐隐区正好止于列表的上下留白处）。Pure part tested (V3030501Test).
 */
object EdgeFade {
    /** 顶部渐隐区比顶栏多出的长度（= 列表顶部留白 8 dp）。 */
    const val TOP_EXTRA_DP = 8f
    /** 底部渐隐区比输入框多出的长度（= 列表底部留白 16 dp）。 */
    const val BOTTOM_EXTRA_DP = 16f
    /** 轻模糊半径（dp）与它占渐隐区的外侧比例。 */
    const val BLUR_DP = 3f
    const val BLUR_BAND = 0.45f
    /** 渐隐曲线：区内 40% 处透明度 0.25（先慢后快，边缘更干净）。 */
    const val EASE_AT = 0.4f
    const val EASE_ALPHA = 0.25f

    /** 生成中不加模糊（每帧重绘时省一次全屏模糊）；只在 API 31+。 */
    fun blurOn(sdk: Int, streaming: Boolean): Boolean = sdk >= 31 && !streaming

    /**
     * 渐变色标位置（0..1，自上而下，单调不减）：顶部 0→[EASE_AT]→1，底部对称。高度太小时两区按比例压缩不交叉。
     * 返回 [t0=0, tEase, tTop, tBottom, tEase2, 1]。
     */
    fun stops(heightPx: Float, topPx: Float, bottomPx: Float): FloatArray {
        if (heightPx <= 0f) return floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        var top = topPx.coerceAtLeast(0f); var bottom = bottomPx.coerceAtLeast(0f)
        val sum = top + bottom
        if (sum > heightPx) { val k = heightPx / sum; top *= k; bottom *= k }
        val tTop = top / heightPx
        val tBottom = 1f - bottom / heightPx
        return floatArrayOf(0f, tTop * EASE_AT, tTop, tBottom, tBottom + (1f - tBottom) * (1f - EASE_AT), 1f)
    }

    /** 某个位置（0..1）的不透明度，与 [stops] 一致（测试用）。 */
    fun alphaAt(t: Float, s: FloatArray): Float {
        fun lerp(a: Float, b: Float, x: Float) = a + (b - a) * x
        return when {
            t <= s[0] -> 0f
            t < s[1] -> lerp(0f, EASE_ALPHA, (t - s[0]) / (s[1] - s[0]))
            t < s[2] -> lerp(EASE_ALPHA, 1f, (t - s[1]) / (s[2] - s[1]))
            t <= s[3] -> 1f
            t < s[4] -> lerp(1f, EASE_ALPHA, (t - s[3]) / (s[4] - s[3]))
            t < s[5] -> lerp(EASE_ALPHA, 0f, (t - s[4]) / (s[5] - s[4]))
            else -> 0f
        }
    }
}

/**
 * [topPx] / [bottomPx]：顶栏、输入框高度（像素，读在绘制阶段，变化只重画不重组）；[streaming] 生成中为 true（关模糊）。
 * 离屏合成 + DstIn 渐变遮罩；模糊用两层 GraphicsLayer（内容只录一次），只画在渐隐区外侧。
 */
@Composable
fun Modifier.chatEdgeFade(topPx: () -> Int, bottomPx: () -> Int, streaming: () -> Boolean): Modifier {
    val sharp = rememberGraphicsLayer()
    val blurred = rememberGraphicsLayer()
    val sdk = remember { android.os.Build.VERSION.SDK_INT }
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val top = topPx() + EdgeFade.TOP_EXTRA_DP.dp.toPx()
            val bottom = bottomPx() + EdgeFade.BOTTOM_EXTRA_DP.dp.toPx()
            val s = EdgeFade.stops(size.height, top, bottom)
            val clear = Color.Black.copy(alpha = 0f)
            val ease = Color.Black.copy(alpha = EdgeFade.EASE_ALPHA)
            val mask = Brush.verticalGradient(
                0f to clear, s[1] to ease, s[2] to Color.Black, s[3] to Color.Black, s[4] to ease, 1f to clear,
            )
            val r = EdgeFade.BLUR_DP.dp.toPx()
            val topBand = (s[2] * size.height) * EdgeFade.BLUR_BAND
            val bottomBand = ((1f - s[3]) * size.height) * EdgeFade.BLUR_BAND
            onDrawWithContent {
                if (EdgeFade.blurOn(sdk, streaming()) && (topBand > 0f || bottomBand > 0f)) {
                    sharp.record { this@onDrawWithContent.drawContent() }
                    blurred.renderEffect = BlurEffect(r, r, TileMode.Decal)
                    blurred.record { drawLayer(sharp) }
                    clipRect(top = topBand, bottom = size.height - bottomBand) { drawLayer(sharp) }
                    if (topBand > 0f) clipRect(bottom = topBand) { drawLayer(blurred) }
                    if (bottomBand > 0f) clipRect(top = size.height - bottomBand) { drawLayer(blurred) }
                } else {
                    drawContent()
                }
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }
}
