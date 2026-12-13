package com.iris.localai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.motion.LocalDecorativeMotion
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3.6.3（RJ 12-14，参考 @stackedlol 的 shark ascii animation）：主页「游鱼背景」。
 * 几条点阵鱼在问候和输入框后面慢慢游；中间一圈背景色光晕把它们压淡，字永远看得清。纯几何在 [FishSwim]（单测）。
 */
internal object FishSwim {
    /** 3.6.4：每秒重算 / 重画次数。 */
    const val FPS = 20f
    /** 脊椎点（不用 Compose 的 Offset，单测里没有 Compose）。 */
    data class P(val x: Float, val y: Float) { fun dist(o: P) = hypot(x - o.x, y - o.y) }
    /** 一条鱼：头的位置、朝向、速度、身长、最大半宽、一串脊椎点（头 → 尾）。 */
    class Fish(var x: Float, var y: Float, var heading: Float, val speed: Float, val length: Float, val width: Float, val seed: Int, val tint: Int) {
        val spine = ArrayList<P>()
        /** 脊椎点很密（每帧一个），算距离时抽成约 32 段就够；每走一步更新一次。 */
        var sampled: List<P> = emptyList()
        var tx = x; var ty = y
    }

    /** 身体半宽：头圆、身中最宽、尾柄细，尾巴末端张开成尾鳍；胸鳍在 0.3 附近。t = 0 头、1 尾。 */
    fun halfWidth(t: Float, w: Float): Float {
        if (t < 0f || t > 1f) return 0f
        val body = w * (4f * (t + 0.06f) * (1f - t)).coerceAtLeast(0f).pow(0.7f) * (1f - 0.55f * t)
        val fin = if (t in 0.26f..0.36f) w * 0.55f * sin(((t - 0.26f) / 0.10f) * PI.toFloat()) else 0f
        val tail = if (t > 0.86f) w * 1.1f * (t - 0.86f) / 0.14f else 0f
        return max(body + fin, tail)
    }

    /** 往目标转向（每秒最多转 [turn] 弧度），走一步，到了换下一个目标；脊椎跟着头。 */
    fun step(f: Fish, dt: Float, w: Float, h: Float, rnd: (Int) -> Float, turn: Float = 1.2f) {
        if (hypot(f.tx - f.x, f.ty - f.y) < f.length * 0.6f || f.spine.isEmpty()) {
            // 目标可以在画面外一点：鱼会游出去再回来
            f.tx = -0.15f * w + rnd(f.seed * 3 + f.spine.size) * 1.3f * w
            f.ty = -0.1f * h + rnd(f.seed * 7 + f.spine.size + 1) * 1.2f * h
        }
        val want = atan2(f.ty - f.y, f.tx - f.x)
        var d = want - f.heading
        while (d > PI) d -= (2 * PI).toFloat(); while (d < -PI) d += (2 * PI).toFloat()
        f.heading += d.coerceIn(-turn * dt, turn * dt)
        // 摆尾：头轻轻左右晃
        val wig = sin(f.spine.size * 0.15f + f.seed) * 0.25f
        f.x += cos(f.heading + wig * 0.3f) * f.speed * dt
        f.y += sin(f.heading + wig * 0.3f) * f.speed * dt
        f.spine.add(0, P(f.x, f.y))
        // 只留够一条身长的点
        var acc = 0f
        for (i in 1 until f.spine.size) {
            acc += f.spine[i].dist(f.spine[i - 1])
            if (acc > f.length) { while (f.spine.size > i + 1) f.spine.removeAt(f.spine.size - 1); break }
        }
        val stride = max(1, f.spine.size / 32)
        f.sampled = f.spine.filterIndexed { i, _ -> i % stride == 0 || i == f.spine.size - 1 }
    }

    /** 点 (px, py) 在鱼身上的浓度 0..1（0 = 不在身上）；背上深、肚子浅，再加一点斑点。 */
    fun density(f: Fish, px: Float, py: Float): Float {
        val s = f.sampled
        if (s.size < 2) return 0f
        var best = Float.MAX_VALUE; var bestT = 0f; var side = 0f
        var acc = 0f
        val total = run { var t = 0f; for (i in 1 until s.size) t += s[i].dist(s[i - 1]); max(t, 1f) }
        for (i in 1 until s.size) {
            val a = s[i - 1]; val b = s[i]
            val abx = b.x - a.x; val aby = b.y - a.y
            val l2 = abx * abx + aby * aby
            val seg = sqrt(l2)
            val u = if (l2 > 0f) (((px - a.x) * abx + (py - a.y) * aby) / l2).coerceIn(0f, 1f) else 0f
            val cx = a.x + abx * u; val cy = a.y + aby * u
            val d = hypot(px - cx, py - cy)
            if (d < best) { best = d; bestT = (acc + seg * u) / total; side = (abx * (py - a.y) - aby * (px - a.x)) }
            acc += seg
        }
        val hw = halfWidth(bestT, f.width)
        if (hw <= 0f || best > hw) return 0f
        val lat = (best / hw) * (if (side >= 0f) 1f else -1f)
        val spot = if (Math.floorMod((px * 0.37f).toInt() * 73 + (py * 0.41f).toInt() * 151 + f.seed, 11) == 0) 0.35f else 0f
        return (0.55f - 0.35f * lat + spot).coerceIn(0.15f, 1f) * (1f - 0.5f * (best / hw).pow(4))
    }

    fun hash01(n: Int): Float = (Math.floorMod(n * 1103515245 + 12345, 65536)) / 65536f
}

@Composable
fun HomeFish(modifier: Modifier = Modifier) {
    val c = Iris.colors
    val animate = LocalDecorativeMotion.current
    val tick = remember { mutableIntStateOf(0) }
    val school = remember { ArrayList<FishSwim.Fish>() }
    val dark = c.isDark
    val bg = c.chatBackground
    val tints = if (dark) listOf(Color(0xFFB8C6D8), Color(0xFF9FB2C8), Color(0xFFC9B9A2)) else listOf(Color(0xFF5E6E86), Color(0xFF7D8899), Color(0xFF8A7A62))
    val size = remember { arrayOf(Size.Zero) }
    LaunchedEffect(animate) {
        var last = -1L
        var acc = 0f
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last < 0) last = now
                val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                acc += dt
                val sz = size[0]
                if (sz.width > 0f && acc >= 1f / FishSwim.FPS) { // 3.6.4（审查 8）：30→20 帧，省电
                    if (school.isEmpty()) {
                        val u = sz.width
                        repeat(4) { i ->
                            school += FishSwim.Fish(
                                x = FishSwim.hash01(i * 17 + 3) * sz.width, y = FishSwim.hash01(i * 29 + 5) * sz.height,
                                heading = FishSwim.hash01(i * 13) * 6.28f, speed = u * (0.06f + 0.03f * FishSwim.hash01(i * 41)),
                                length = u * (0.30f + 0.14f * FishSwim.hash01(i * 7 + 1)), width = u * 0.045f, seed = i * 97 + 11, tint = i % 3,
                            )
                        }
                        // 先游一会儿，第一帧就有完整的身子
                        repeat(90) { school.forEach { f -> FishSwim.step(f, 1f / 30f, sz.width, sz.height, { n -> FishSwim.hash01(n) }) } }
                    }
                    if (animate) {
                        val step = acc; acc = 0f
                        school.forEach { f -> FishSwim.step(f, step, sz.width, sz.height, { n -> FishSwim.hash01(n + (now / 1_000_000_000L).toInt()) }) }
                        tick.intValue++
                    } else { acc = 0f; tick.intValue++ }
                }
            }
            if (!animate && school.isNotEmpty()) break
        }
    }
    Canvas(modifier.fillMaxSize()) {
        size[0] = this.size
        @Suppress("UNUSED_VARIABLE") val t = tick.intValue
        val cell = 6.dp.toPx()
        val dot = cell * 0.78f
        for (f in school) {
            if (f.spine.size < 2) continue
            var l = Float.MAX_VALUE; var tp = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (p in f.spine) { l = min(l, p.x); tp = min(tp, p.y); r = max(r, p.x); b = max(b, p.y) }
            val pad = f.width * 1.3f
            val tint = tints[f.tint]
            var gy = ((tp - pad) / cell).toInt() * cell
            while (gy <= b + pad) {
                var gx = ((l - pad) / cell).toInt() * cell
                while (gx <= r + pad) {
                    val d = FishSwim.density(f, gx + cell / 2f, gy + cell / 2f)
                    if (d > 0f) {
                        val s = dot * (0.45f + 0.55f * d)
                        drawRect(tint.copy(alpha = (if (dark) 0.55f else 0.65f) * d), Offset(gx + (cell - s) / 2f, gy + (cell - s) / 2f), Size(s, s))
                    }
                    gx += cell
                }
                gy += cell
            }
        }
        // 中间一圈背景色光晕：鱼游过问候和输入框时被压淡
        val center = Offset(this.size.width / 2f, this.size.height * 0.5f)
        val rad = this.size.width * 0.75f
        drawCircle(Brush.radialGradient(0f to bg.copy(alpha = 0.88f), 0.55f to bg.copy(alpha = 0.6f), 1f to Color.Transparent, center = center, radius = rad), rad, center)
    }
}
