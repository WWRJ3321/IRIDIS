package com.iris.localai.ui.splash

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.iris.localai.ui.theme.LocalIrisColors
import kotlin.math.cos
import kotlin.math.sin

/**
 * 开屏和主页之间的交接（3.5.0 第 2 包）。主页空状态的标志把自己在屏幕上的位置报到 [target]；
 * 开屏播放期间 [active] 为 true，主页标志先不画（alpha 0），由开屏标志飞过去，落位那一帧开屏撤掉、主页标志接着画，
 * 所以不会出现两个标志叠在一起。[blocked]：主界面上压着弹窗 / 引导时不飞，按「非空状态」原地缩小淡出。
 */
object SplashHandoff {
    @Volatile var target: Rect? = null
    /** 3.5.1（I-029）：主页标志的布局坐标，飞入时每帧现读位置（主页还在上移，起飞时定死的落点最后会差 12 dp）。 */
    @Volatile var targetCoords: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** 当前落点：坐标还挂着就现读，否则用最后一次报上来的矩形。 */
    fun liveTarget(): Rect? = targetCoords?.takeIf { it.isAttached }?.let {
        val p = it.positionInRoot(); Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
    } ?: target
    @Volatile var blocked: Boolean = false
    var active by androidx.compose.runtime.mutableStateOf(false)
    /** 主页进场比例 0..1（给主界面轻微上移用）；没在播开屏时是 1。 */
    var homeEnter by mutableFloatStateOf(1f)
}

/**
 * 3.5.0 开屏动画 variant10d（参数见 [SplashSpec]）。系统 SplashScreen 只给白底，首帧起由这里接上，
 * 盖在主界面上播约 1.12 s 收好，再用 350 ms 飞到主页空状态的标志处交接（第 2 包）；主界面在下面照常加载，不拖慢启动。
 * 模糊用 RenderEffect（安卓 12+）；拿不到时（旧机）不模糊，其余动作照常。
 */
@Composable
fun IridisSplash(onFinished: () -> Unit) {
    val done by rememberUpdatedState(onFinished)
    var ms by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        SplashHandoff.active = true; SplashHandoff.homeEnter = 0f
        onDispose { SplashHandoff.active = false; SplashHandoff.homeEnter = 1f }
    }
    // 收好那一刻定下飞不飞：主页空状态标志在场且没被弹窗压住就飞过去，否则原地缩小淡出。
    // 3.5.1：飞向哪里每帧现读（[SplashHandoff.liveTarget]），落位那一帧与主页标志的实际位置、大小一致。
    var dest by remember { androidx.compose.runtime.mutableStateOf<Rect?>(null) }
    var decided by remember { androidx.compose.runtime.mutableStateOf(false) }
    var canvas by remember { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (!SplashSpec.finished(ms)) {
            ms = withFrameNanos { (it - start) / 1_000_000f }
            if (!decided && ms >= SplashSpec.TOTAL_MS) {
                dest = SplashHandoff.liveTarget()?.takeIf { !SplashHandoff.blocked && it.width > 0f }
                decided = true
            }
            SplashHandoff.homeEnter = SplashSpec.homeEnter(ms)
        }
        // 落位：同一帧撤掉开屏、放出主页标志
        SplashHandoff.active = false
        done()
    }
    val paths = remember { SplashSpec.PIECES.map { PathParser().parsePathString(it.d).toPath() } }
    val blurOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // 3.5.3：深色模式下底色跟主题走（黑底），浅色仍白底
    val iris = LocalIrisColors.current
    val backdrop = if (iris.isDark) iris.chatBackground else Color(SplashSpec.BACKGROUND)
    Box(
        Modifier.fillMaxSize()
            // 白底在飞入时退掉，露出下面的主页（主页的淡入就是这一步）
            .drawBehind { drawRect(backdrop, alpha = SplashSpec.backdropAlpha(ms)) }
            // 播放期间挡住点按，免得点到下面的界面
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size((SplashSpec.BOX_UNITS * SplashSpec.UNIT_DP).dp)
                .onGloballyPositioned { canvas = Rect(it.positionInRoot(), it.size.toSize()) }
                .graphicsLayer {
                    val f = SplashSpec.fly(ms)
                    if (f > 0f) {
                        val d = dest?.let { SplashHandoff.liveTarget()?.takeIf { t -> t.width > 0f } ?: it }
                        if (d != null && canvas.width > 0f) {
                            scaleX = SplashSpec.lerp(1f, SplashSpec.handoffScaleX(d.width, canvas.width), f)
                            scaleY = SplashSpec.lerp(1f, SplashSpec.handoffScaleY(d.height, canvas.width), f)
                            translationX = (d.left + d.width * SplashSpec.handoffCenterX - canvas.center.x) * f
                            translationY = (d.top + d.height * SplashSpec.handoffCenterY - canvas.center.y) * f
                        } else {
                            val s = SplashSpec.lerp(1f, SplashSpec.FALLBACK_SCALE, f)
                            scaleX = s; scaleY = s; alpha = 1f - f
                        }
                    }
                },
        ) {
            // 背后一层很淡的同色光晕
            Spacer(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = SplashSpec.haloAlpha(ms)
                        if (blurOk) blur(this, SplashSpec.haloBlurUnits() * unitPx(size.minDimension))
                    }
                    .drawBehind {
                        SplashSpec.PIECES.forEachIndexed { k, p -> piece(paths[k], p, ms, SplashSpec.alpha(p, ms)) }
                        tint(ms)
                    },
            )
            SplashSpec.PIECES.forEachIndexed { k, p ->
                Spacer(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                            alpha = SplashSpec.alpha(p, ms)
                            if (blurOk) blur(this, SplashSpec.blurUnits(p, ms) * unitPx(size.minDimension))
                        }
                        .drawBehind { piece(paths[k], p, ms, 1f); tint(ms) },
                )
            }
        }
    }
}

private fun unitPx(side: Float) = side / SplashSpec.BOX_UNITS

/** 高斯 sigma（像素）→ RenderEffect 半径；太小就不模糊。 */
private fun blur(scope: androidx.compose.ui.graphics.GraphicsLayerScope, sigmaPx: Float) {
    scope.renderEffect = if (sigmaPx < 0.3f) null else {
        val r = ((sigmaPx - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
        BlurEffect(r, r, TileMode.Decal)
    }
}

/** 把一块形状按当前旋转、缩放画成黑色遮罩（视口中心对齐画布中心）。 */
private fun DrawScope.piece(path: Path, p: SplashSpec.Piece, ms: Float, a: Float) {
    if (a <= 0f) return
    val u = unitPx(size.minDimension)
    val c = SplashSpec.CENTER
    val rot = SplashSpec.rotation(p, ms); val s = SplashSpec.scale(p, ms)
    withTransform({
        translate(center.x - c * u, center.y - c * u)
        scale(u, u, pivot = Offset.Zero)
        rotate(rot, pivot = Offset(c, c))
        scale(s, s, pivot = Offset(c, c))
    }) { drawPath(path, Color.Black, alpha = a) }
}

/** 用整体转动的渐变给遮罩上色（SrcIn），收尾按 [SplashSpec.lmMix] 盖上 LM 渐变（SrcAtop，只盖在形状上）。 */
private fun DrawScope.tint(ms: Float) {
    val n = SplashSpec.REF_UNITS * unitPx(size.minDimension)
    val th = Math.toRadians(SplashSpec.gradientRotation(ms).toDouble())
    // 逆时针（屏幕 y 向下）转 th：(x,y) → (x cos + y sin, -x sin + y cos)
    val vx = (n * cos(th) + n * sin(th)).toFloat()
    val vy = (-n * sin(th) + n * cos(th)).toFloat()
    val stops = SplashSpec.stopsAt(ms).map { (o, c) -> o to Color(c) }.toTypedArray()
    drawRect(
        Brush.linearGradient(*stops, start = Offset(center.x - vx, center.y - vy), end = Offset(center.x + vx, center.y + vy)),
        blendMode = BlendMode.SrcIn,
    )
    val m = SplashSpec.lmMix(ms)
    if (m > 0f) {
        val u = unitPx(size.minDimension); val c = SplashSpec.CENTER
        fun at(x: Float, y: Float) = Offset(center.x + (x - c) * u, center.y + (y - c) * u)
        drawRect(
            Brush.linearGradient(
                listOf(Color(SplashSpec.LM_START), Color(SplashSpec.LM_END)),
                start = at(SplashSpec.LM_X0, SplashSpec.LM_Y0), end = at(SplashSpec.LM_X1, SplashSpec.LM_Y1),
            ),
            alpha = m, blendMode = BlendMode.SrcAtop,
        )
    }
}
