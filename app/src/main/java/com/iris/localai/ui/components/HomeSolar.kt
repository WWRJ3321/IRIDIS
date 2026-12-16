package com.iris.localai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iris.localai.ui.motion.LocalDecorativeMotion
import com.iris.localai.ui.theme.Iris
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3.6.7 主页「方块行星背景」，取代 3.6.3 的游鱼。
 * 第 2 包（RJ 12-16）：中间方块太阳 + 5 颗行星。
 * 第 3 包（RJ 12-16 真机反馈「绕着 LOGO 转，把太阳去掉；画面太虚」）：
 * - 去掉太阳（连同光点、脉动），行星绕主页 LOGO 的实际中心转：LOGO 用 [SolarAnchor.report] 报它在根坐标里的中心和半径，
 *   背景按 [SolarSystem.Follow] 平滑跟过去；LOGO 不在（进入聊天、被隐藏）时保持最后一次的中心，不跳。
 *   最内轨道的纵半轴也大于 LOGO 半径 + 行星半径 + 1 格（[SolarSystem.semis]），整圈都在 LOGO 外；
 *   背景画在 LOGO 下面，万一有重叠也是 LOGO 不透明部分自然挡住，不在 LOGO 上面叠方块。
 * - 不虚：格子边长取整数 px，所有方块都是整数 px 坐标、整数 px 边长的实心方块，互不重叠；浓度提高（行星约 0.6–0.7、
 *   轨道 0.2、星 0.3）；浅色前景用 #3A3A3A。行星是固定形状的精灵（实心为主，边缘少量过渡格），整体按 1px 取整平移——
 *   不再按 6dp 格子量化，帧间位移平滑，不一跳一跳。星点闪烁幅度减小。
 *
 * 游鱼「不动」的教训（见 P/work/bugfix-3.6.7.md 第二包）：只在「看不见」（Lifecycle < STARTED，或主页不在组合里）时暂停；
 * 省电模式 / 动画缩放 0 / 视觉效果=省电 / 生成中 只降到 [SolarSystem.LOW_FPS]，一直在转。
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
    const val TILT = 0.5f
    /** 还没收到 LOGO 位置时的默认中心（画面纵向，0 顶 · 1 底；RJ 截图里 LOGO 约在 43%）。 */
    const val CENTER_Y = 0.43f
    /** 还没收到 LOGO 时假定的 LOGO 半径（dp）：主页标志 62dp 的一半再留一点。 */
    const val DEFAULT_LOGO_R_DP = 34f
    /** 方块格子边长（dp），绘制时取整成整数 px。 */
    const val CELL_DP = 6f
    /** 方块占格子的比例：方块之间留缝，互不重叠。 */
    const val DOT = 0.78f
    /** 轨道虚点 / 星点的方块大小（占格子）：小一点的实心方块。 */
    const val ORBIT_DOT = 0.38f
    const val STAR_DOT = 0.44f
    /** 最内轨道离 LOGO 外沿至少再留的格数（在行星半径之外）。 */
    const val LOGO_GAP_CELLS = 1f
    /** 中心跟随 LOGO 的平滑时间常数（毫秒）：约 3τ 内走完。 */
    const val FOLLOW_MS = 180L

    // 透明度（第 3 包提高浓度，不再虚）：深色 / 浅色同一组数值，浅色靠更深的前景灰 #3A3A3A 保证看得清
    const val ORBIT_A = 0.20f
    const val STAR_A = 0.30f
    const val PLANET_A = 0.70f
    const val LIGHT_SCALE = 1f
    /** 行星精灵边缘过渡格的透明度（占实心的比例）。 */
    const val EDGE_A = 0.42f

    /**
     * 一颗行星：[orbit] 轨道横半轴（占画面宽，最内一圈不够绕开 LOGO 时整体外扩，见 [semis]）、[periodSec] 公转一圈秒数、
     * [radius] 半径（格）、[phase] 起始角、[shade] 亮度 0..1（灰阶深浅）、[ring] 带环、[moon] 带卫星。
     */
    data class Planet(
        val orbit: Float, val periodSec: Float, val radius: Float, val phase: Float, val shade: Float,
        val ring: Boolean = false, val moon: Boolean = false,
    )

    val PLANETS = listOf(
        Planet(0.19f, 16f, 1.2f, 0.4f, 0.90f),
        Planet(0.25f, 26f, 1.6f, 2.3f, 1.00f),
        Planet(0.31f, 40f, 1.8f, 4.1f, 0.95f, moon = true),
        Planet(0.375f, 62f, 1.4f, 1.2f, 0.88f),
        Planet(0.44f, 96f, 2.2f, 5.3f, 1.00f, ring = true),
    )
    const val MOON_PERIOD_SEC = 5f
    const val MOON_DIST = 4.2f
    const val MOON_R = 0.7f
    const val STARS = 42

    /** 主页 ↔ 聊天页浓淡过渡时长（毫秒），RJ 12-16：600–800ms、缓动。 */
    const val FADE_MS = 700L

    // ---- 3.6.7 第 3 包（RJ 12-16 追加）：主页空白处长按 2 秒，上下拖动背景行星的中心 ----
    /** 长按多久进入调整（毫秒）。 */
    const val LONG_PRESS_MS = 2000L
    /** 存下的位置 = 中心 y / 画面高，限制在 15%–85%。 */
    const val OFFSET_MIN = 0.15f
    const val OFFSET_MAX = 0.85f
    /** 没调过 / 吸回 LOGO：跟随 LOGO 中心（[AppSettings.solarOffsetY] 存负数）。 */
    const val OFFSET_DEFAULT = -1f
    /** 调整中轨道变亮的倍数（提示「正在调」）。 */
    const val ADJUST_GLOW = 1.8f
    /** LOGO 中心阻尼区（dp）：手指离 LOGO 中心这么近时，背景只走手指位移的 [SNAP_DAMP] 倍。 */
    const val SNAP_ZONE_DP = 24f
    const val SNAP_DAMP = 0.35f
    /** 手指（未阻尼的位置）进入这个距离就吸到 LOGO 中心并轻震（dp）。 */
    const val SNAP_IN_DP = 8f
    /** 吸住之后要拉到这么远才脱开（dp），比 [SNAP_IN_DP] 大 = 滞回，不来回抖。 */
    const val SNAP_OUT_DP = 16f

    /** 存的值规范化：负数 / NaN = 默认（跟 LOGO），其余夹到 15%–85%。 */
    fun clampOffset(f: Float): Float = if (f.isNaN() || f < 0f) OFFSET_DEFAULT else f.coerceIn(OFFSET_MIN, OFFSET_MAX)

    /** 画布里的中心 y：默认跟 LOGO 中心 [logoY]，调过就用 存的比例 × 画面高 [h]。 */
    fun centerY(offset: Float, logoY: Float, h: Float): Float {
        val o = clampOffset(offset)
        return if (o < 0f) logoY else o * h
    }

    /**
     * 拖动中的位置：[raw] 是手指累计的「本来该到」的位置，[y] 是背景实际中心。
     * 离 LOGO 中心 [SNAP_ZONE_DP] 以内阻力变大（位移 × [SNAP_DAMP]，区内外连续），手指进 [SNAP_IN_DP] 以内吸到中心，
     * 吸住后要拉出 [SNAP_OUT_DP] 才脱开。实际中心限制在画面 15%–85%（LOGO 本身在范围外时吸住仍对准 LOGO）。
     * [result] 松手时要存的值：吸住 = [OFFSET_DEFAULT]（跟 LOGO），否则 y / h。
     */
    class Drag(private val logoY: Float, startY: Float, private val h: Float, density: Float) {
        private val zone = SNAP_ZONE_DP * density
        private val snapIn = SNAP_IN_DP * density
        private val snapOut = SNAP_OUT_DP * density
        private val lo = OFFSET_MIN * h
        private val hi = OFFSET_MAX * h
        var snapped = abs(startY - logoY) <= snapIn; private set
        var raw = if (snapped) logoY else unmap(startY.coerceIn(lo, hi)); private set
        var y = if (snapped) logoY else map(raw); private set

        /** 阻尼映射：手指位置 → 背景位置（以 LOGO 中心为原点，区内 × [SNAP_DAMP]，区外平移接上）。 */
        fun map(r: Float): Float {
            val d = r - logoY; val ad = abs(d); val sg = if (d < 0f) -1f else 1f
            return logoY + sg * if (ad <= zone) ad * SNAP_DAMP else ad - zone * (1f - SNAP_DAMP)
        }

        /** [map] 的反函数。 */
        fun unmap(v: Float): Float {
            val d = v - logoY; val ad = abs(d); val sg = if (d < 0f) -1f else 1f
            val z = zone * SNAP_DAMP
            return logoY + sg * if (ad <= z) ad / SNAP_DAMP else ad + zone * (1f - SNAP_DAMP)
        }

        /** 手指竖向移动 [dy]（px）；返回 true = 这一下刚吸上（该轻震）。 */
        fun move(dy: Float): Boolean {
            raw += dy
            val d = abs(raw - logoY)
            var justSnapped = false
            if (snapped) { if (d > snapOut) snapped = false }
            else if (d <= snapIn) { snapped = true; justSnapped = true }
            if (snapped) { y = logoY; return justSnapped }
            val v = map(raw)
            val c = v.coerceIn(lo, hi)
            if (c != v) raw = unmap(c) // 顶到边：手指往回走立刻有反应，不用先把超出的部分走回来
            y = c
            return false
        }

        fun result(): Float = if (snapped) OFFSET_DEFAULT else clampOffset(if (h > 0f) y / h else OFFSET_DEFAULT)
    }

    /** 整数 px 的格子边长（不让方块落在半像素上发糊）。 */
    fun cellPx(density: Float): Int = max(2, (CELL_DP * density).roundToInt())

    /** 方块边长（整数 px）。 */
    fun dotPx(cell: Int, frac: Float = DOT): Int = max(1, (cell * frac).roundToInt())

    /**
     * 各轨道横半轴（px）：按画面宽取，最内一圈的纵半轴（× [TILT]）不够 LOGO 半径 + 行星半径 + [LOGO_GAP_CELLS] 格时，
     * 所有轨道一起往外挪同样的距离（间距不变）。
     */
    fun semis(w: Float, logoR: Float, cell: Float): FloatArray {
        val p0 = PLANETS[0]
        val need = (logoR + (p0.radius + LOGO_GAP_CELLS) * cell) / TILT
        val extra = max(0f, need - p0.orbit * w)
        return FloatArray(PLANETS.size) { PLANETS[it].orbit * w + extra }
    }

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

    /**
     * 轨道中心跟随 LOGO：第一次直接到位；之后按帧时间指数逼近目标（[FOLLOW_MS]），不跳；
     * 离目标不到 0.3px 时贴上。没有新目标就停在原处（LOGO 消失时保持最后一次的中心）。
     */
    class Follow(private val tauNanos: Long = FOLLOW_MS * 1_000_000L) {
        var x = 0f; private set
        var y = 0f; private set
        var r = 0f; private set
        var ready = false; private set
        private var last = 0L

        fun update(tx: Float, ty: Float, tr: Float, now: Long) {
            if (!ready) { x = tx; y = ty; r = tr; last = now; ready = true; return }
            val dt = (now - last).coerceAtLeast(0L); last = now
            val a = (1.0 - exp(-dt.toDouble() / tauNanos)).toFloat()
            x = step(x, tx, a); y = step(y, ty, a); r = step(r, tr, a)
        }

        fun settled(tx: Float, ty: Float) = ready && x == tx && y == ty

        /** 拖动中：直接到手指的位置，不平滑。 */
        fun jump(tx: Float, ty: Float, tr: Float, now: Long) { x = tx; y = ty; r = tr; last = now; ready = true }

        private fun step(v: Float, t: Float, a: Float): Float {
            val n = v + (t - v) * a
            return if (abs(t - n) < 0.3f) t else n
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

    /** 椭圆轨道上角 [a] 处相对中心的位置；y 朝下为正（下半圈 = 离我们近的一侧）。 */
    fun pos(a: Float, semi: Float): FloatArray = floatArrayOf(cos(a) * semi, sin(a) * semi * TILT)

    /** 在前面（离我们近的半圈）。 */
    fun inFront(a: Float) = sin(a) >= 0f

    /**
     * 行星精灵：离精灵中心 [d] 格的方块的浓度。半径内实心（1），外面窄窄一圈过渡格（[EDGE_A]），再外面没有。
     * 形状只取决于整数格偏移，不随位置变 → 移动时边缘不闪。
     */
    fun sprite(d: Float, r: Float): Float = when {
        d <= r -> 1f
        d <= r + 0.35f -> EDGE_A
        else -> 0f
    }

    /**
     * 轨道虚点：沿椭圆每隔约 [spacing] 格取一点，贴到以中心为原点的整数 px 格子上并去重。
     * 返回 [x0, y0, x1, y1, ...]（相对中心，整数 px）。只在画面 / 格子 / LOGO 半径变了时算一次。
     */
    fun orbitDots(semi: Float, cell: Int, spacing: Float = 2f): IntArray {
        val b = semi * TILT
        // 椭圆周长（Ramanujan 近似）
        val h = ((semi - b) * (semi - b)) / ((semi + b) * (semi + b))
        val perim = PI.toFloat() * (semi + b) * (1f + 3f * h / (10f + sqrt(4f - 3f * h)))
        val n = max(8, (perim / (cell * spacing)).toInt())
        val seen = HashSet<Long>()
        val out = ArrayList<Int>(n * 2)
        val fine = n * 8
        var acc = 0f; var next = 0f
        var px = semi; var py = 0f
        for (i in 0..fine) {
            val t = (2.0 * PI * i / fine).toFloat()
            val x = cos(t) * semi; val y = sin(t) * b
            acc += hypot(x - px, y - py); px = x; py = y
            if (acc >= next) {
                next += perim / n
                val gx = (x / cell).roundToInt(); val gy = (y / cell).roundToInt()
                if (seen.add(gx.toLong() * 100_000L + gy)) { out += gx * cell; out += gy * cell }
            }
        }
        return out.toIntArray()
    }

    fun hash01(n: Int): Float = Math.floorMod(n * 1103515245 + 12345, 65536) / 65536f

    /** 第 [i] 颗星的闪烁亮度 0.6..1（各自的周期 3–7 秒与相位；第 3 包减小幅度）。 */
    fun twinkle(i: Int, elapsedNanos: Long): Float {
        val period = 3f + 4f * hash01(i * 31 + 7)
        val s = sin(2.0 * PI * (turn(elapsedNanos, period) + hash01(i * 17 + 3))).toFloat()
        return 0.6f + 0.4f * (0.5f + 0.5f * s) * (0.5f + 0.5f * s)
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

/**
 * 3.6.7 第 3 包：主页 LOGO 在根坐标里的位置，背景行星绕它转。
 * LOGO（ChatEmptyState 里的标志，含动态标志）在 onGloballyPositioned 里 [report]；从不清空——
 * LOGO 隐藏或进入聊天页时，背景保持最后一次的中心不跳，回到主页再平滑跟到新位置。
 */
internal object SolarAnchor {
    /** 根坐标里的中心与外接半径（px）。 */
    data class Spot(val x: Float, val y: Float, val r: Float)

    @Volatile var spot: Spot? = null
        private set

    fun report(x: Float, y: Float, r: Float) {
        val s = spot
        if (s != null && s.x == x && s.y == y && s.r == r) return
        spot = Spot(x, y, r)
    }

    /**
     * 背景画布里的目标中心：有 LOGO 位置就换算到画布坐标（减去画布在根坐标里的左上角 [originX]/[originY]），
     * 没有（还没进过主页）就用默认位置：横向居中、纵向 [SolarSystem.CENTER_Y]、半径 [defaultR]。
     */
    fun target(spot: Spot?, originX: Float, originY: Float, w: Float, h: Float, defaultR: Float): Spot =
        spot?.let { Spot(it.x - originX, it.y - originY, it.r) } ?: Spot(w / 2f, h * SolarSystem.CENTER_Y, defaultR)
}

/** 画面大小 / 格子 / LOGO 半径变了才重算的东西（轨道、星点位置），以及画布在根坐标里的位置。 */
private class SolarCache {
    var w = 0f; var h = 0f; var cell = 0; var logoR = -1
    var density = 0f
    var originX = 0f; var originY = 0f
    var semis = FloatArray(0)
    var orbits: List<IntArray> = emptyList()
    var stars = IntArray(0)

    fun ensure(w: Float, h: Float, cell: Int, logoR: Float) {
        val lr = logoR.roundToInt()
        if (w != this.w || h != this.h || cell != this.cell) {
            val n = SolarSystem.STARS
            stars = IntArray(n * 2)
            for (i in 0 until n) {
                stars[i * 2] = floor(SolarSystem.hash01(i * 97 + 13) * w / cell).toInt() * cell
                stars[i * 2 + 1] = floor(SolarSystem.hash01(i * 53 + 29) * h / cell).toInt() * cell
            }
        } else if (lr == this.logoR) return
        this.w = w; this.h = h; this.cell = cell; this.logoR = lr
        semis = SolarSystem.semis(w, lr.toFloat(), cell.toFloat())
        orbits = semis.map { SolarSystem.orbitDots(it, cell) }
    }
}

/**
 * [chat] = true：聊天页（有消息）——同一层留在消息列表下面，透明度 × [SolarSystem.CHAT_SCALE]、降到 [SolarSystem.CHAT_FPS]。
 * 主页和聊天页是同一个实例（ChatScreen 里同一位置），进出对话时接着转，不重来；浓度在两者之间用 [SolarSystem.Fade]
 * 缓动过渡约 700ms（过渡期间按主页帧率画，省电时 15 fps 也照样渐变）。
 * 轨道中心 = [SolarAnchor] 报来的 LOGO 中心（平滑跟随，LOGO 不在时保持）。
 */
@Composable
fun HomeSolar(
    modifier: Modifier = Modifier,
    chat: Boolean = false,
    /** 外观里存的位置（中心 y / 画面高，负数 = 跟 LOGO）。 */
    offsetY: Float = SolarSystem.OFFSET_DEFAULT,
    /** 主页长按拖动后松手：存新位置（[SolarSystem.OFFSET_DEFAULT] = 吸回 LOGO，跟随）。 */
    onOffsetY: (Float) -> Unit = {},
) {
    val c = Iris.colors
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // 松手到设置写回之间先用本地值，免得中心弹回旧位置再跳过来；设置一变（含「恢复默认位置」）就听设置的
    val pending = remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(offsetY) { pending.floatValue = Float.NaN }
    val offsetNow by rememberUpdatedState(if (pending.floatValue.isNaN()) offsetY else pending.floatValue)
    val saveOffset by rememberUpdatedState(onOffsetY)
    // 长按调整中：拖动的实际中心 y（画布坐标），NaN = 没在调
    val dragY = remember { mutableFloatStateOf(Float.NaN) }
    // 省电模式 / 动画缩放 0 / 视觉效果=省电 / 生成中：LocalDecorativeMotion=false（MainActivity 里含 powerSave 与
    // ValueAnimator.areAnimatorsEnabled()），这里只降到 15 fps，不停（游鱼就是在这里整个停住的）
    val low = !LocalDecorativeMotion.current
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = life.isAtLeast(Lifecycle.State.STARTED)
    val clock = remember { SolarSystem.Clock() }
    val elapsed = remember { mutableLongStateOf(0L) }
    val cache = remember { SolarCache() }
    val follow = remember { SolarSystem.Follow() }
    // 跟随后的中心 / 半径：只在绘制阶段读
    val cx = remember { mutableFloatStateOf(Float.NaN) }
    val cy = remember { mutableFloatStateOf(0f) }
    val cr = remember { mutableFloatStateOf(0f) }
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
                if (clock.frame(now, fps)) {
                    elapsed.longValue = clock.elapsed; level.floatValue = fade.value(now)
                    if (cache.w > 0f) {
                        val tg = SolarAnchor.target(SolarAnchor.spot, cache.originX, cache.originY, cache.w, cache.h,
                            SolarSystem.DEFAULT_LOGO_R_DP * cache.density)
                        // 横向始终跟 LOGO；纵向：调整中跟手指，调过用存的比例，否则对准 LOGO
                        val dy = dragY.floatValue
                        if (!dy.isNaN()) follow.jump(tg.x, dy, tg.r, now)
                        else follow.update(tg.x, SolarSystem.centerY(offsetNow, tg.y, cache.h), tg.r, now)
                        cx.floatValue = follow.x; cy.floatValue = follow.y; cr.floatValue = follow.r
                    }
                }
            }
        } finally {
            clock.pause() // 退后台 / 离开主页 / 换帧率：记下走到哪
        }
    }
    val dark = c.isDark
    val fg = if (dark) Color(0xFFE6E6E6) else Color(0xFF3A3A3A)
    val theme = if (dark) 1f else SolarSystem.LIGHT_SCALE
    // 独立图层：每帧只重画这一层，不连带消息列表重画；列表滚动也不重画这一层
    Canvas(
        modifier.fillMaxSize()
            .onGloballyPositioned { val p = it.positionInRoot(); cache.originX = p.x; cache.originY = p.y }
            // 主页（没消息）空白处长按 2 秒 → 上下拖动背景中心。这一层在 LOGO / 问候 / 上手卡片下面，
            // 点到 LOGO（连点彩蛋）、按钮的手势由它们自己接走，这里只收到真正空白处的按压；
            // 2 秒内手指一动（超过 touchSlop，如横滑开抽屉）或抬起就放弃，不吃掉任何事件；进入调整后才消费，抽屉不跟着动。
            .then(if (chat) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val slop = viewConfiguration.touchSlop
                    val ended = withTimeoutOrNull(SolarSystem.LONG_PRESS_MS) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                            if (!ch.pressed || ch.isConsumed || ev.changes.size > 1 ||
                                (ch.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                        }
                    }
                    if (ended != null || cache.h <= 0f) return@awaitEachGesture
                    val tg = SolarAnchor.target(SolarAnchor.spot, cache.originX, cache.originY, cache.w, cache.h,
                        SolarSystem.DEFAULT_LOGO_R_DP * cache.density)
                    val start = if (follow.ready) follow.y else SolarSystem.centerY(offsetNow, tg.y, cache.h)
                    val drag = SolarSystem.Drag(tg.y, start, cache.h, cache.density)
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    dragY.floatValue = drag.y
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            val moved = ch.position.y - ch.previousPosition.y
                            ch.consume()
                            if (!ch.pressed) break
                            if (drag.move(moved)) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            dragY.floatValue = drag.y
                        }
                    } finally {
                        val v = drag.result()
                        pending.floatValue = v
                        dragY.floatValue = Float.NaN
                        saveOffset(v) // 松手保存（吸在 LOGO 上 = 默认，跟随 LOGO）
                    }
                }
            })
            .graphicsLayer(),
    ) {
        val t = elapsed.longValue // 只在绘制阶段读：每帧只重画，不重组
        val k = theme * level.floatValue // 主页 1 ↔ 聊天页 CHAT_SCALE，渐变中
        cache.density = density
        val cell = SolarSystem.cellPx(density)
        var ox = cx.floatValue; var oy = cy.floatValue; var lr = cr.floatValue
        if (ox.isNaN()) { // 帧循环还没跑过：直接用当前目标
            val tg = SolarAnchor.target(SolarAnchor.spot, cache.originX, cache.originY, size.width, size.height,
                SolarSystem.DEFAULT_LOGO_R_DP * density)
            ox = tg.x; oy = tg.y; lr = tg.r
        }
        cache.ensure(size.width, size.height, cell, lr)
        val glow = if (dragY.floatValue.isNaN()) 1f else SolarSystem.ADJUST_GLOW // 调整中轨道稍亮
        drawSolar(t, cell, cache, fg, k, ox.roundToInt(), oy.roundToInt(), glow)
    }
}

/** 实心方块：左上角、边长都是整数 px（不落在半像素上，不糊）。 */
private fun DrawScope.square(fg: Color, cx: Int, cy: Int, s: Int, alpha: Float) {
    if (alpha <= 0.004f) return
    val h = s / 2
    drawRect(fg.copy(alpha = alpha.coerceIn(0f, 1f)), Offset((cx - h).toFloat(), (cy - h).toFloat()), Size(s.toFloat(), s.toFloat()))
}

private fun DrawScope.drawSolar(t: Long, cell: Int, cache: SolarCache, fg: Color, k: Float, ox: Int, oy: Int, glow: Float = 1f) {
    val dot = SolarSystem.dotPx(cell)
    // 星点（固定在屏幕格子上，最外圈轨道里面不放，免得乱）
    val starS = SolarSystem.dotPx(cell, SolarSystem.STAR_DOT)
    val st = cache.stars
    val outer = cache.semis.lastOrNull() ?: 0f
    for (i in 0 until st.size / 2) {
        val x = st[i * 2]; val y = st[i * 2 + 1]
        val dx = (x - ox) / outer; val dy = (y - oy) / (outer * SolarSystem.TILT)
        if (dx * dx + dy * dy < 1.15f) continue
        square(fg, x, y, starS, SolarSystem.STAR_A * k * SolarSystem.twinkle(i, t))
    }
    val semis = cache.semis
    // 行星本帧的位置（px）与让开半径：轨道虚点不画在行星上，免得半透明方块叠在一起发糊
    val np = SolarSystem.PLANETS.size
    val ppx = FloatArray(np); val ppy = FloatArray(np); val pr2 = FloatArray(np)
    for ((i, p) in SolarSystem.PLANETS.withIndex()) {
        val q = SolarSystem.pos(SolarSystem.angle(t, p.periodSec, p.phase), semis.getOrElse(i) { p.orbit * size.width })
        ppx[i] = ox + q[0]; ppy[i] = oy + q[1]
        val rr = (p.radius + if (p.ring) p.radius + 1f else 1f) * cell
        pr2[i] = rr * rr
    }
    // 轨道虚点
    val orbS = SolarSystem.dotPx(cell, SolarSystem.ORBIT_DOT)
    for (dots in cache.orbits) {
        var i = 0
        while (i < dots.size) {
            val x = ox + dots[i]; val y = oy + dots[i + 1]; i += 2
            var under = false
            for (j in 0 until np) { val dx = x - ppx[j]; val dy = (y - ppy[j]) * if (j == np - 1) 2f else 1f; if (dx * dx + dy * dy < pr2[j]) { under = true; break } }
            if (!under) square(fg, x, y, orbS, SolarSystem.ORBIT_A * k * glow)
        }
    }
    // 后半圈先画、前半圈后画（行星彼此遮挡的前后关系）；LOGO 在背景上面，不再画太阳
    for (back in listOf(true, false)) {
        for ((i, p) in SolarSystem.PLANETS.withIndex()) {
            val a = SolarSystem.angle(t, p.periodSec, p.phase)
            if (SolarSystem.inFront(a) == back) continue
            drawPlanet(p, a, t, ox, oy, semis.getOrElse(i) { p.orbit * size.width }, cell, dot, fg, k)
        }
    }
}

private fun DrawScope.drawPlanet(
    p: SolarSystem.Planet, a: Float, t: Long, ox: Int, oy: Int, semi: Float, cell: Int, dot: Int, fg: Color, k: Float,
) {
    val q = SolarSystem.pos(a, semi)
    // 行星整体按 1px 取整平移：帧间位移平滑；精灵内部的方块在整数格偏移上，各自锐利
    val px = (ox + q[0]).roundToInt(); val py = (oy + q[1]).roundToInt()
    // 朝中心（LOGO）的一侧稍亮
    val ld = max(1e-3f, hypot(q[0], q[1]))
    val lx = -q[0] / ld; val ly = -q[1] / ld
    val alpha = SolarSystem.PLANET_A * k * p.shade
    val r = p.radius

    if (p.ring) drawRing(p, px, py, cell, dot, alpha, back = true, fg = fg)
    val n = (r + 1f).toInt()
    for (iy in -n..n) for (ix in -n..n) {
        val cov = SolarSystem.sprite(hypot(ix.toFloat(), iy.toFloat()), r)
        if (cov <= 0f) continue
        val lit = ((ix * lx + iy * ly) / max(r, 0.5f) * 0.5f + 0.5f).coerceIn(0f, 1f)
        square(fg, px + ix * cell, py + iy * cell, dot, alpha * cov * (0.8f + 0.2f * lit))
    }
    if (p.ring) drawRing(p, px, py, cell, dot, alpha, back = false, fg = fg)
    if (p.moon) {
        val ma = SolarSystem.angle(t, SolarSystem.MOON_PERIOD_SEC, 0f)
        val mx = px + (cos(ma) * SolarSystem.MOON_DIST * cell).roundToInt()
        val my = py + (sin(ma) * SolarSystem.MOON_DIST * cell * SolarSystem.TILT).roundToInt()
        for (iy in -1..1) for (ix in -1..1) {
            val cov = SolarSystem.sprite(hypot(ix.toFloat(), iy.toFloat()), SolarSystem.MOON_R)
            if (cov <= 0f) continue
            val x = mx + ix * cell; val y = my + iy * cell
            // 不和行星的方块叠在一起（叠了就糊）：离行星中心不到 行星半径 + 过渡格 + 半格 的不画
            if (hypot((x - px).toFloat() / cell, (y - py).toFloat() / cell) < r + 1.05f) continue
            square(fg, x, y, dot, alpha * 0.8f * cov)
        }
    }
}

/** 行星环：扁椭圆（精灵内整数格），后半圈先画、前半圈压在行星上。 */
private fun DrawScope.drawRing(
    p: SolarSystem.Planet, px: Int, py: Int, cell: Int, dot: Int, alpha: Float, back: Boolean, fg: Color,
) {
    val ra = p.radius * 2.0f; val rb = p.radius * 0.6f
    val n = (ra + 1f).toInt()
    for (iy in -2..2) for (ix in -n..n) {
        val dx = ix.toFloat(); val dy = iy.toFloat()
        if ((dy < 0f) != back || (dy == 0f && back)) continue
        val e = sqrt((dx / ra) * (dx / ra) + (dy / rb) * (dy / rb))
        if (abs(e - 1f) * ra > 0.6f) continue
        if (hypot(dx, dy) <= p.radius + 0.35f) continue // 行星本身的格子
        square(fg, px + ix * cell, py + iy * cell, dot, alpha * 0.7f)
    }
}
