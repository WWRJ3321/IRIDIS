package com.iris.localai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iris.localai.ui.motion.LocalDecorativeMotion
import com.iris.localai.ui.theme.Iris
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3.6.7 第 2 包（RJ 12-16）：主页「太阳系背景」，取代 3.6.3 的游鱼。
 * 和游鱼同一种方块点阵画法，只用黑 / 白 / 灰阶：中间方块太阳轻轻脉动，5 颗方块行星沿斜看的椭圆轨道公转
 * （第 3 颗带一颗卫星、第 5 颗带环），轨道是淡灰虚点，背景零星星点闪烁。
 *
 * 游鱼「不动」的教训（见 P/work/bugfix-3.6.7.md 第二包）：游鱼的帧循环挂在 [LocalDecorativeMotion] 上，
 * 它在 系统省电模式（RJ 12-16 确认他手机就是这个）、动画缩放为 0、视觉效果=省电、正在生成 时都是 false，
 * 游鱼就画完第一帧后 break，整个静止。
 * 这里只在「看不见」（Lifecycle < STARTED，或主页不在组合里）时暂停；其余情况最多降到 [SolarSystem.LOW_FPS]，一直在转。
 * 角度由累计的帧时间直接算（取模周期），不逐帧累加；时间状态只在 Canvas 绘制阶段读，不触发整页重组。
 * 纯几何 / 时钟在 [SolarSystem]（单测）。
 */
internal object SolarSystem {
    /** 主页正常每秒重画次数。 */
    const val FPS = 30f
    /** 聊天页（有消息时）每秒重画次数：更低，不和消息列表抢帧。 */
    const val CHAT_FPS = 20f
    /** 聊天页整体透明度 = 主页 × [CHAT_SCALE]（RJ 12-16：更淡、不显眼）。 */
    const val CHAT_SCALE = 0.4f
    /**
     * 系统省电模式（PowerManager.isPowerSaveMode）/ 动画缩放为 0（ANIMATOR_DURATION_SCALE=0，省电模式常顺带开）/
     * 视觉效果=省电 / 生成中：降到 15 fps 省电，但照样转（RJ 12-16：省电模式下也要转）。
     * 不用 Compose 的无限过渡 / animate 系列：动画缩放为 0 时它们直接跳到终值；withFrameNanos 的帧时间不受缩放影响。
     */
    const val LOW_FPS = 15f
    /** 轨道平面斜看：纵半轴 = 横半轴 × [TILT]。 */
    const val TILT = 0.46f
    /** 太阳在画面纵向的位置（0 顶 · 1 底）。 */
    const val CENTER_Y = 0.46f
    /** 方块边长（dp），和游鱼相同。 */
    const val CELL_DP = 6f
    /** 方块占格子的比例（和游鱼的 dot = cell × 0.78 相同）。 */
    const val DOT = 0.78f

    // 透明度（再乘方块覆盖度 / 明暗），整体低调；浅色主题再 × [LIGHT_SCALE]
    const val ORBIT_A = 0.11f
    const val STAR_A = 0.24f
    const val SUN_A = 0.30f
    const val PLANET_A = 0.36f
    const val LIGHT_SCALE = 0.85f

    /** 太阳半径（格）、脉动幅度（格）、脉动周期（秒）。 */
    const val SUN_R = 3.4f
    const val SUN_PULSE = 0.35f
    const val SUN_PULSE_SEC = 4.5f

    /**
     * 一颗行星：[orbit] 轨道横半轴（占画面宽）、[periodSec] 公转一圈秒数、[radius] 半径（格）、[phase] 起始角、
     * [shade] 亮度 0..1（灰阶深浅）、[ring] 带环、[moon] 带卫星。
     */
    data class Planet(
        val orbit: Float, val periodSec: Float, val radius: Float, val phase: Float, val shade: Float,
        val ring: Boolean = false, val moon: Boolean = false,
    )

    val PLANETS = listOf(
        Planet(0.15f, 16f, 0.9f, 0.4f, 0.70f),
        Planet(0.22f, 26f, 1.3f, 2.3f, 0.95f),
        Planet(0.30f, 40f, 1.5f, 4.1f, 0.85f, moon = true),
        Planet(0.38f, 62f, 1.1f, 1.2f, 0.60f),
        Planet(0.47f, 96f, 2.0f, 5.3f, 0.90f, ring = true),
    )
    const val MOON_PERIOD_SEC = 5f
    const val MOON_DIST = 3.2f
    const val MOON_R = 0.6f
    const val STARS = 42

    /** 主页 ↔ 聊天页浓淡过渡时长（毫秒），RJ 12-16：600–800ms、缓动。 */
    const val FADE_MS = 700L

    /** 缓入缓出（三次）：0..1 → 0..1，两端慢中间快。 */
    fun ease(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f
    }

    /**
     * 浓淡过渡：按帧时间自己算（不用 Compose 动画，系统动画缩放为 0 / 省电模式下也照样渐变，不跳）。
     * 过渡中途换方向时从当前值接着走，不跳回端点。
     */
    class Fade(initial: Float, private val durNanos: Long = FADE_MS * 1_000_000L) {
        private var from = initial
        var to = initial; private set
        private var start = Long.MIN_VALUE

        fun target(level: Float, now: Long) {
            if (level == to) return
            from = value(now); to = level; start = now
        }

        fun active(now: Long) = start != Long.MIN_VALUE && now - start < durNanos

        fun value(now: Long): Float {
            if (start == Long.MIN_VALUE) return to
            val p = (now - start).toFloat() / durNanos
            if (p >= 1f) return to
            return from + (to - from) * ease(p)
        }
    }

    /** [low] 省电类条件、[chat] 聊天页：取最低的那个，但从不为 0。 */
    fun fps(low: Boolean, chat: Boolean = false): Float {
        var f = if (chat) CHAT_FPS else FPS
        if (low) f = minOf(f, LOW_FPS)
        return f
    }

    /** 已走过一圈的几分之几（0 ≤ x < 1）。按整数纳秒取模，不累积误差、时间多长都不丢精度。 */
    fun turn(elapsedNanos: Long, periodSec: Float): Double {
        val p = max(1L, (periodSec * 1e9).toLong())
        return Math.floorMod(elapsedNanos, p).toDouble() / p
    }

    /** 公转角（弧度，0 ≤ a < 2π）：起始角 + 一圈的几分之几。 */
    fun angle(elapsedNanos: Long, periodSec: Float, phase: Float): Float {
        val a = (phase + 2.0 * PI * turn(elapsedNanos, periodSec)) % (2.0 * PI)
        return (if (a < 0) a + 2.0 * PI else a).toFloat()
    }

    /** 椭圆轨道上角 [a] 处相对太阳的位置；y 朝下为正（下半圈 = 离我们近的一侧）。 */
    fun pos(a: Float, semi: Float): FloatArray = floatArrayOf(cos(a) * semi, sin(a) * semi * TILT)

    /** 在太阳前面（离我们近的半圈）。 */
    fun inFront(a: Float) = sin(a) >= 0f

    /** 半径 [r]（格）的圆盘对离圆心 [d]（格）的方块的覆盖度 0..1：边缘半格过渡，行星不对齐格子也能平滑移动。 */
    fun cover(d: Float, r: Float): Float = (r + 0.5f - d).coerceIn(0f, 1f)

    /** 太阳当前半径（格）：轻微脉动。 */
    fun sunRadius(elapsedNanos: Long): Float =
        SUN_R + SUN_PULSE * sin(2.0 * PI * turn(elapsedNanos, SUN_PULSE_SEC)).toFloat()

    /**
     * 轨道虚点：沿椭圆每隔约 [spacing] 格取一点，贴到格子中心并去重。返回 [x0, y0, x1, y1, ...]（相对太阳，像素）。
     * 只在画面大小 / 格子变了时算一次。
     */
    fun orbitDots(semi: Float, cell: Float, spacing: Float = 2f): FloatArray {
        val b = semi * TILT
        // 椭圆周长（Ramanujan 近似）
        val h = ((semi - b) * (semi - b)) / ((semi + b) * (semi + b))
        val perim = PI.toFloat() * (semi + b) * (1f + 3f * h / (10f + sqrt(4f - 3f * h)))
        val n = max(8, (perim / (cell * spacing)).toInt())
        val seen = HashSet<Long>()
        val out = ArrayList<Float>(n * 2)
        // 按弧长等分：先密采样，再按累计长度取点
        val fine = n * 8
        var acc = 0f; var next = 0f
        var px = semi; var py = 0f
        for (i in 0..fine) {
            val t = (2.0 * PI * i / fine).toFloat()
            val x = cos(t) * semi; val y = sin(t) * b
            acc += hypot(x - px, y - py); px = x; py = y
            if (acc >= next) {
                next += perim / n
                val gx = floor(x / cell).toInt(); val gy = floor(y / cell).toInt()
                if (seen.add(gx.toLong() * 100_000L + gy)) { out += (gx + 0.5f) * cell; out += (gy + 0.5f) * cell }
            }
        }
        return out.toFloatArray()
    }

    fun hash01(n: Int): Float = Math.floorMod(n * 1103515245 + 12345, 65536) / 65536f

    /** 第 [i] 颗星的闪烁亮度 0.25..1（各自的周期 3–7 秒与相位）。 */
    fun twinkle(i: Int, elapsedNanos: Long): Float {
        val period = 3f + 4f * hash01(i * 31 + 7)
        val s = sin(2.0 * PI * (turn(elapsedNanos, period) + hash01(i * 17 + 3))).toFloat()
        return 0.25f + 0.75f * (0.5f + 0.5f * s) * (0.5f + 0.5f * s)
    }

    /**
     * 帧时钟：只在看得见时走；[frame] 按 fps 限帧，返回 true 表示该重画，[elapsed] = 看得见的累计时长（纳秒）。
     * [pause] 记下已走的时长，回来接着转，不会因为在后台久了猛跳一大截。
     */
    class Clock {
        private var base = 0L
        private var start = -1L
        private var lastDraw = -1L
        var elapsed = 0L; private set
        val running get() = start >= 0

        fun frame(now: Long, fps: Float): Boolean {
            if (start < 0) { start = now; lastDraw = -1 }
            val e = base + (now - start)
            // 0.9：60 / 120 Hz 的帧间隔有抖动，免得 20 fps 掉成 15 fps
            if (lastDraw >= 0 && now - lastDraw < (0.9e9 / fps).toLong()) return false
            lastDraw = now
            elapsed = e
            return true
        }

        fun pause() {
            if (start < 0) return
            base = elapsed; start = -1; lastDraw = -1
        }
    }
}

/** 画面大小 / 格子变了才重算的东西（轨道虚点、星点位置）。 */
private class SolarCache {
    var w = 0f; var h = 0f; var cell = 0f
    var orbits: List<FloatArray> = emptyList()
    var stars = FloatArray(0)

    fun ensure(w: Float, h: Float, cell: Float) {
        if (w == this.w && h == this.h && cell == this.cell) return
        this.w = w; this.h = h; this.cell = cell
        orbits = SolarSystem.PLANETS.map { SolarSystem.orbitDots(it.orbit * w, cell) }
        val n = SolarSystem.STARS
        stars = FloatArray(n * 2)
        for (i in 0 until n) {
            stars[i * 2] = (floor(SolarSystem.hash01(i * 97 + 13) * w / cell) + 0.5f) * cell
            stars[i * 2 + 1] = (floor(SolarSystem.hash01(i * 53 + 29) * h / cell) + 0.5f) * cell
        }
    }
}

/**
 * [chat] = true：聊天页（有消息）——同一层留在消息列表下面，透明度 × [SolarSystem.CHAT_SCALE]、降到 [SolarSystem.CHAT_FPS]。
 * 主页和聊天页是同一个实例（ChatScreen 里同一位置），进出对话时接着转，不重来；浓度在两者之间用 [SolarSystem.Fade]
 * 缓动过渡约 700ms（过渡期间按主页帧率画，省电时 15 fps 也照样渐变）。
 */
@Composable
fun HomeSolar(modifier: Modifier = Modifier, chat: Boolean = false) {
    val c = Iris.colors
    // 省电模式 / 动画缩放 0 / 视觉效果=省电 / 生成中：LocalDecorativeMotion=false（MainActivity 里含 powerSave 与
    // ValueAnimator.areAnimatorsEnabled()），这里只降到 15 fps，不停（游鱼就是在这里整个停住的）
    val low = !LocalDecorativeMotion.current
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = life.isAtLeast(Lifecycle.State.STARTED)
    val clock = remember { SolarSystem.Clock() }
    val elapsed = remember { mutableLongStateOf(0L) }
    val cache = remember { SolarCache() }
    // 进出对话不重启帧循环（行星位置连续）：循环里现读 chat，交给 Fade 渐变
    val chatNow by rememberUpdatedState(chat)
    val fade = remember { SolarSystem.Fade(if (chat) SolarSystem.CHAT_SCALE else 1f) } // 直接打开旧对话：一开始就是淡的
    val level = remember { mutableFloatStateOf(fade.to) }
    LaunchedEffect(visible, low) {
        if (!visible) { clock.pause(); return@LaunchedEffect }
        try {
            while (true) withFrameNanos { now ->
                fade.target(if (chatNow) SolarSystem.CHAT_SCALE else 1f, now)
                // 过渡中按主页帧率，过渡完聊天页再降帧
                val fps = SolarSystem.fps(low, chat = chatNow && !fade.active(now))
                if (clock.frame(now, fps)) { elapsed.longValue = clock.elapsed; level.floatValue = fade.value(now) }
            }
        } finally {
            clock.pause() // 退后台 / 离开主页 / 换帧率：记下走到哪
        }
    }
    val dark = c.isDark
    val fg = if (dark) Color(0xFFE6E6E6) else Color(0xFF1E1E1E)
    val theme = if (dark) 1f else SolarSystem.LIGHT_SCALE
    // 独立图层：每帧只重画这一层，不连带消息列表重画；列表滚动也不重画这一层
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        val t = elapsed.longValue // 只在绘制阶段读：每帧只重画，不重组
        val k = theme * level.floatValue // 主页 1 ↔ 聊天页 CHAT_SCALE，渐变中
        val cell = SolarSystem.CELL_DP.dp.toPx()
        cache.ensure(size.width, size.height, cell)
        drawSolar(t, cell, cache, fg, k)
    }
}

private fun DrawScope.square(fg: Color, x: Float, y: Float, cell: Float, cov: Float, alpha: Float) {
    if (cov <= 0f || alpha <= 0f) return
    val s = cell * SolarSystem.DOT * (0.45f + 0.55f * cov)
    drawRect(fg.copy(alpha = alpha.coerceIn(0f, 1f)), Offset(x - s / 2f, y - s / 2f), Size(s, s))
}

private fun DrawScope.drawSolar(t: Long, cell: Float, cache: SolarCache, fg: Color, k: Float) {
    val w = size.width; val h = size.height
    val cx = w / 2f; val cy = h * SolarSystem.CENTER_Y
    // 太阳中心贴格子，轨道虚点（相对太阳算好）也就落在格子上
    val ox = (floor(cx / cell) + 0.5f) * cell; val oy = (floor(cy / cell) + 0.5f) * cell

    // 星点
    val st = cache.stars
    for (i in 0 until st.size / 2) {
        val x = st[i * 2]; val y = st[i * 2 + 1]
        if (hypot(x - ox, y - oy) < SolarSystem.PLANETS.last().orbit * w * 0.5f) continue // 轨道里面不放星，免得乱
        square(fg, x, y, cell, 0.35f, SolarSystem.STAR_A * k * SolarSystem.twinkle(i, t))
    }
    // 轨道虚点
    for (dots in cache.orbits) {
        var i = 0
        while (i < dots.size) {
            square(fg, ox + dots[i], oy + dots[i + 1], cell, 0.15f, SolarSystem.ORBIT_A * k); i += 2
        }
    }
    val sunR = SolarSystem.sunRadius(t)
    // 后半圈的行星先画（被太阳挡住的格子不画），再画太阳，再画前半圈
    for (p in SolarSystem.PLANETS) {
        val a = SolarSystem.angle(t, p.periodSec, p.phase)
        if (!SolarSystem.inFront(a)) drawPlanet(p, a, t, ox, oy, cell, w, sunR, fg, k)
    }
    drawSun(t, ox, oy, cell, sunR, fg, k)
    for (p in SolarSystem.PLANETS) {
        val a = SolarSystem.angle(t, p.periodSec, p.phase)
        if (SolarSystem.inFront(a)) drawPlanet(p, a, t, ox, oy, cell, w, 0f, fg, k)
    }
}

private fun DrawScope.drawSun(t: Long, ox: Float, oy: Float, cell: Float, r: Float, fg: Color, k: Float) {
    val glow = 0.88f + 0.12f * sin(2.0 * PI * SolarSystem.turn(t, SolarSystem.SUN_PULSE_SEC)).toFloat()
    val flickStep = (t / 260_000_000L).toInt() // 边缘方块每 0.26 秒换一次明暗
    val n = (r + 3f).toInt()
    for (iy in -n..n) for (ix in -n..n) {
        val d = hypot(ix.toFloat(), iy.toFloat())
        val x = ox + ix * cell; val y = oy + iy * cell
        val cov = SolarSystem.cover(d, r)
        if (cov > 0f) {
            val edge = d > r - 1.3f
            val flick = if (edge) 0.55f + 0.45f * SolarSystem.hash01(ix * 131 + iy * 977 + flickStep * 7919) else 1f
            val core = 1f - 0.25f * (d / r) // 中间亮、边上暗一点
            square(fg, x, y, cell, cov, SolarSystem.SUN_A * k * glow * flick * core)
        } else if (d < r + 2.2f && SolarSystem.hash01(ix * 71 + iy * 313 + flickStep * 104729) > 0.82f) {
            // 日冕：外圈零星几个淡方块闪
            square(fg, x, y, cell, 0.3f, SolarSystem.SUN_A * k * 0.35f)
        }
    }
}

private fun DrawScope.drawPlanet(
    p: SolarSystem.Planet, a: Float, t: Long, ox: Float, oy: Float, cell: Float, w: Float, sunR: Float, fg: Color, k: Float,
) {
    val q = SolarSystem.pos(a, p.orbit * w)
    val px = ox + q[0]; val py = oy + q[1]
    // 朝太阳的一侧亮（灰阶明暗）
    val ld = max(1e-3f, hypot(q[0], q[1]))
    val lx = -q[0] / ld; val ly = -q[1] / ld
    val alpha = SolarSystem.PLANET_A * k * p.shade
    val hidden = { x: Float, y: Float -> sunR > 0f && hypot((x - ox) / cell, (y - oy) / cell) < sunR + 0.5f }

    if (p.ring) drawRing(p, px, py, cell, alpha, hidden, back = true, fg = fg)
    val r = p.radius
    val n = (r + 2f).toInt()
    val gx0 = floor(px / cell).toInt(); val gy0 = floor(py / cell).toInt()
    for (iy in gy0 - n..gy0 + n) for (ix in gx0 - n..gx0 + n) {
        val x = (ix + 0.5f) * cell; val y = (iy + 0.5f) * cell
        val dx = (x - px) / cell; val dy = (y - py) / cell
        val cov = SolarSystem.cover(hypot(dx, dy), r)
        if (cov <= 0f || hidden(x, y)) continue
        val lit = ((dx * lx + dy * ly) / max(r, 0.5f) * 0.5f + 0.5f).coerceIn(0f, 1f)
        square(fg, x, y, cell, cov, alpha * (0.45f + 0.55f * lit))
    }
    if (p.ring) drawRing(p, px, py, cell, alpha, hidden, back = false, fg = fg)
    if (p.moon) {
        val ma = SolarSystem.angle(t, SolarSystem.MOON_PERIOD_SEC, 0f)
        val mx = px + cos(ma) * SolarSystem.MOON_DIST * cell
        val my = py + sin(ma) * SolarSystem.MOON_DIST * cell * SolarSystem.TILT
        val behindPlanet = !SolarSystem.inFront(ma)
        val gx = floor(mx / cell).toInt(); val gy = floor(my / cell).toInt()
        for (iy in gy - 1..gy + 1) for (ix in gx - 1..gx + 1) {
            val x = (ix + 0.5f) * cell; val y = (iy + 0.5f) * cell
            val cov = SolarSystem.cover(hypot((x - mx) / cell, (y - my) / cell), SolarSystem.MOON_R)
            if (cov <= 0f || hidden(x, y)) continue
            if (behindPlanet && hypot((x - px) / cell, (y - py) / cell) < r + 0.5f) continue
            square(fg, x, y, cell, cov, alpha * 0.7f)
        }
    }
}

/** 行星环：扁椭圆，后半圈先画、前半圈压在行星上。 */
private fun DrawScope.drawRing(
    p: SolarSystem.Planet, px: Float, py: Float, cell: Float, alpha: Float,
    hidden: (Float, Float) -> Boolean, back: Boolean, fg: Color,
) {
    val ra = p.radius * 2.1f; val rb = p.radius * 0.7f
    val n = (ra + 1f).toInt()
    val gx0 = floor(px / cell).toInt(); val gy0 = floor(py / cell).toInt()
    for (iy in gy0 - 2..gy0 + 2) for (ix in gx0 - n..gx0 + n) {
        val x = (ix + 0.5f) * cell; val y = (iy + 0.5f) * cell
        val dx = (x - px) / cell; val dy = (y - py) / cell
        if ((dy < 0f) != back) continue
        val e = sqrt((dx / ra) * (dx / ra) + (dy / rb) * (dy / rb))
        val cov = (1f - abs(e - 1f) * ra / 0.8f).coerceIn(0f, 1f)
        if (cov <= 0f || hidden(x, y)) continue
        if (back && hypot(dx, dy) < p.radius + 0.3f) continue // 被行星挡住
        square(fg, x, y, cell, cov * 0.8f, alpha * 0.6f)
    }
}
