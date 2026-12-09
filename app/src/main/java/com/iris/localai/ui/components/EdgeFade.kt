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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositing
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
    /** 最外侧的模糊半径（dp）。3.4.4：模糊不再硬切，从渐隐区内侧 0 渐变到最外侧 [BLUR_DP]（清晰层与模糊层按渐变交叉淡化）。 */
    const val BLUR_DP = 4f
    /** 模糊从渐隐区的哪一处开始出现（0 = 渐隐区内沿，1 = 屏幕边缘）；0 即整个渐隐区都参与过渡。 */
    const val BLUR_START = 0f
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

    /**
     * 3.4.4 某个位置（0..1）模糊层的权重：内容区 0，渐隐区从内沿到边缘平滑升到 1（smoothstep，无分界线）。
     * 与 [chatEdgeFade] 里的 blurMask 一致（测试用）。
     */
    fun blurWeightAt(t: Float, s: FloatArray): Float {
        fun smooth(x: Float): Float { val k = x.coerceIn(0f, 1f); return k * k * (3f - 2f * k) }
        val topStart = s[2] * (1f - BLUR_START)
        val bottomStart = s[3] + (1f - s[3]) * BLUR_START
        return when {
            t < topStart && topStart > 0f -> smooth((topStart - t) / topStart)
            t > bottomStart && bottomStart < 1f -> smooth((t - bottomStart) / (1f - bottomStart))
            else -> 0f
        }
    }

    /** 模糊权重渐变的色标（位置, 权重），供绘制时组成遮罩；smoothstep 用 5 段近似。 */
    fun blurStops(s: FloatArray): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        val topStart = s[2] * (1f - BLUR_START)
        val bottomStart = s[3] + (1f - s[3]) * BLUR_START
        for (i in 0..5) { val t = topStart * i / 5f; out += t to blurWeightAt(t, s) }
        for (i in 0..5) { val t = bottomStart + (1f - bottomStart) * i / 5f; out += t to blurWeightAt(t, s) }
        return out.sortedBy { it.first }.distinctBy { it.first }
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
    // 3.4.4：清晰层 ×(1−w) + 模糊层 ×w，w 由渐变遮罩给出，从 0 平滑升到 1，不再有硬切分界线。
    val sharpPart = rememberGraphicsLayer()
    val blurPart = rememberGraphicsLayer()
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
            val bs = EdgeFade.blurStops(s)
            val blurMask = Brush.verticalGradient(*bs.map { (t, w) -> t to Color.Black.copy(alpha = w) }.toTypedArray())
            val sharpMask = Brush.verticalGradient(*bs.map { (t, w) -> t to Color.Black.copy(alpha = 1f - w) }.toTypedArray())
            val hasBand = s[2] > 0f || s[3] < 1f
            onDrawWithContent {
                if (EdgeFade.blurOn(sdk, streaming()) && hasBand) {
                    sharp.record { this@onDrawWithContent.drawContent() }
                    blurred.renderEffect = BlurEffect(r, r, TileMode.Decal)
                    blurred.record { drawLayer(sharp) }
                    sharpPart.compositingStrategy = LayerCompositing.Offscreen
                    sharpPart.record { drawLayer(sharp); drawRect(sharpMask, blendMode = BlendMode.DstIn) }
                    blurPart.compositingStrategy = LayerCompositing.Offscreen
                    blurPart.record { drawLayer(blurred); drawRect(blurMask, blendMode = BlendMode.DstIn) }
                    drawLayer(sharpPart)
                    drawLayer(blurPart)
                } else {
                    drawContent()
                }
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }
}
