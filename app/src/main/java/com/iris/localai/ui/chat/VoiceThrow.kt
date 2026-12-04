package com.iris.localai.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation

/**
 * 3.1.3 进入语音模式：输入框右下角的语音按钮被「抛出」——沿一条向上的弧线飞到语音页光球的位置，
 * 一路放大、胶囊变圆，落地后由光球接手（共享元素式过渡，[DURATION_MS]）。减少动效时不飞，直接切换。
 * 纯数学部分（无 Compose 类型）单测 V313Test。
 */
object VoiceThrow {
    const val DURATION_MS = 460
    /** 语音页背景淡入用时（比飞行短，落地前背景已铺满）。 */
    const val FADE_MS = 280
    /** VoiceOrb 实心圆直径 / 画布边长（r0 = 0.30 × minDimension）。 */
    const val ORB_DISC_FRACTION = 0.60f
    /** 弧线顶点比起终点中较高者再高出的距离（占两点竖直距离的比例，至少 [MIN_LIFT_PX]）。 */
    const val LIFT = 0.35f
    const val MIN_LIFT_PX = 120f

    /** 二次贝塞尔：起点 (sx, sy)，终点 (ex, ey)，控制点在两点上方，t ∈ [0, 1]。 */
    fun point(t: Float, sx: Float, sy: Float, ex: Float, ey: Float): FloatArray {
        val k = t.coerceIn(0f, 1f)
        val cx = (sx + ex) / 2f
        val cy = minOf(sy, ey) - maxOf(MIN_LIFT_PX, kotlin.math.abs(sy - ey) * LIFT)
        val u = 1f - k
        return floatArrayOf(
            u * u * sx + 2f * u * k * cx + k * k * ex,
            u * u * sy + 2f * u * k * cy + k * k * ey,
        )
    }

    /** 线性插值（尺寸 / 圆角）。 */
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    /** 尺寸比位置先到位一点，看起来是「抛起来时就在长大」。 */
    fun grow(t: Float): Float = (t.coerceIn(0f, 1f) * 1.15f).coerceAtMost(1f)

    /** 是否要飞：有按钮位置、不减少动效。 */
    fun shouldFly(reduce: Boolean, hasButton: Boolean): Boolean = !reduce && hasButton
}

/** 飞行进度曲线：先快后慢落地。 */
internal val VoiceThrowEasing = CubicBezierEasing(0.3f, 0f, 0.2f, 1f)

/** 一次「抛出」的状态：按钮位置、光球位置、进度（1 = 不在飞）。 */
class VoiceThrowState {
    var button by mutableStateOf<Rect?>(null)
    var orb by mutableStateOf<Rect?>(null)
    /** 点了语音按钮、还没开始飞（第一帧就要把光球藏起来）。 */
    var pending by mutableStateOf(false)
    val progress = Animatable(1f)
    val flying: Boolean get() = pending || progress.value < 1f
    /** 光球可以显示的进度：等飞行落地（1）。 */
    val landing: Float get() = if (pending) 0f else progress.value

    suspend fun fly() {
        progress.snapTo(0f)
        pending = false
        progress.animateTo(1f, tween(VoiceThrow.DURATION_MS, easing = VoiceThrowEasing))
    }
}

@Composable
fun rememberVoiceThrow(): VoiceThrowState = remember { VoiceThrowState() }

/** 飞行中的按钮（画在语音页之上，[VoiceThrowState.flying] 时才有内容）。 */
@Composable
fun VoiceThrowLayer(state: VoiceThrowState, color: Color, modifier: Modifier = Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Canvas(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val t = state.progress.value
        if (t >= 1f) return@Canvas
        val b = state.button ?: return@Canvas
        val o = state.orb
        val d = o?.let { it.minDimension * VoiceThrow.ORB_DISC_FRACTION } ?: b.height
        val end = o?.center ?: b.center
        val p = VoiceThrow.point(t, b.center.x, b.center.y, end.x, end.y)
        val g = VoiceThrow.grow(t)
        val w = VoiceThrow.lerp(b.width, d, g)
        val h = VoiceThrow.lerp(b.height, d, g)
        val cx = p[0] - origin.x
        val cy = p[1] - origin.y
        val topLeft = Offset(cx - w / 2f, cy - h / 2f)
        // 与 VoiceOrb 同一种光照（左上方的径向高光），落地时看不出接缝。
        drawRoundRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.28f * g).compositeOver(color), color, color.copy(alpha = 0.92f)),
                center = Offset(cx - w * 0.17f, cy - h * 0.2f), radius = maxOf(w, h) * 0.8f,
            ),
            topLeft = topLeft, size = Size(w, h), cornerRadius = CornerRadius(h / 2f, h / 2f),
        )
    }
}

/**
 * vc339: an invisible target over where the voice capsule was ([button], root coordinates) while the
 * conversation bar has just opened; a press there calls [onPress] (switch to 全屏). Touches elsewhere pass through.
 */
@Composable
fun VoiceSecondTapCatcher(button: androidx.compose.ui.geometry.Rect, onPress: () -> Unit) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val press by androidx.compose.runtime.rememberUpdatedState(onPress)
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset((button.left - origin.x).toInt(), (button.top - origin.y).toInt()) }
                .size(with(density) { button.width.toDp() }, with(density) { button.height.toDp() })
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        press()
                        waitForUpOrCancellation()?.consume()
                    }
                },
        )
    }
}
