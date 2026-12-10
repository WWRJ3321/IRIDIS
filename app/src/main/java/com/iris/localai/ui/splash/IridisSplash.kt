package com.iris.localai.ui.splash

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3.5.0 开屏动画 variant10d（参数见 [SplashSpec]）。系统 SplashScreen 只给白底，首帧起由这里接上，
 * 盖在主界面上播约 1.4 s 再淡出；主界面在下面照常加载，不拖慢启动。
 * 模糊用 RenderEffect（安卓 12+）；拿不到时（旧机）不模糊，其余动作照常。
 */
@Composable
fun IridisSplash(onFinished: () -> Unit) {
    val done by rememberUpdatedState(onFinished)
    var ms by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (!SplashSpec.finished(ms)) {
            ms = withFrameNanos { (it - start) / 1_000_000f }
        }
        done()
    }
    val paths = remember { SplashSpec.PIECES.map { PathParser().parsePathString(it.d).toPath() } }
    val blurOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = SplashSpec.overlayAlpha(ms) }
            .background(Color(SplashSpec.BACKGROUND))
            // 播放期间挡住点按，免得点到下面的界面
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size((SplashSpec.BOX_UNITS * SplashSpec.UNIT_DP).dp)) {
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

/** 用整体转动、逐渐收成品牌色的渐变给遮罩上色（SrcIn）。 */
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
}
