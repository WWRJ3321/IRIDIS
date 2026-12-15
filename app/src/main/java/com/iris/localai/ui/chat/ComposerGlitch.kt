package com.iris.localai.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.flow.first
import kotlin.math.max
import kotlin.math.min

/**
 * 3.5.5（I-057，RJ 12-13）：「故障输入」效果，先只用在语音输入出字上（测试版）。
 * 3.6.2 起是「解码」式：新字先是乱跳的主题色符号，约 0.65 秒内从左到右解成正常的字。系统关动画时不做。
 * 纯逻辑在 [GlitchInput]（单测）。
 */
internal object GlitchInput {
    /** 3.6.5（RJ 12-15「刷新过高、没有模糊、加粒子聚合」）：650 → 900ms，给粒子聚拢和由糊变清留时间。 */
    const val DURATION_MS = 900L
    /** 一次最多只特效这么多字（长句一次出来时只做末尾一段，免得整框乱闪）。 */
    const val MAX_CHARS = 14
    /** 语音结束后这么久内的外部改字（转写最终结果）也算语音出字。 */
    const val AFTER_RECORDING_MS = 1500L

    /** 新出来的字的范围：旧文本和新文本的公共前缀之后到新文本末尾；没有新字（删字 / 不变）→ null。 */
    fun newRange(old: String, new: String): IntRange? {
        var i = 0
        val n = min(old.length, new.length)
        while (i < n && old[i] == new[i]) i++
        if (new.length <= i) return null
        val start = max(i, new.length - MAX_CHARS)
        return start until new.length
    }

    /** 真字的不透明度：前 40% 完全隐藏（只看到点阵），之后渐显。 */
    fun glyphAlpha(p: Float): Float = ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)

    /** 点阵 / 斜线块 / 标签的不透明度：前半保持，后半淡出。 */
    fun overlayAlpha(p: Float): Float = if (p < 0.5f) 1f else ((1f - p) / 0.5f).coerceIn(0f, 1f)

    /** 坐标标签文字。 */
    fun label(x: Int, y: Int): String = "x: $x y: $y"

    /** 某个字这一帧画成什么：0 点阵，1 斜线块，2 空心框。按种子和帧号换，造出「抖」。 */
    fun cellKind(seed: Int, index: Int, frame: Int): Int = Math.floorMod(seed * 31 + index * 7 + frame / 3, 3)

    /** 这一帧的横向抖动（像素），在 ±[amp] 之间，后半程收敛到 0。 */
    fun jitter(seed: Int, index: Int, frame: Int, p: Float, amp: Float): Float {
        val r = Math.floorMod(seed * 131 + index * 17 + frame * 13, 7) - 3
        return r / 3f * amp * (1f - p).coerceIn(0f, 1f)
    }

    /**
     * 3.5.6（审查 4）：语音窗口按「停止时刻」算，不按重组时间：录音中，或停下后 [AFTER_RECORDING_MS] 内的改字都算语音出字。
     * [update] 可以重复调（录音状态变化时、每次改字前都调一次），先调哪个都一样。
     */
    class VoiceWindow {
        var recording = false; private set
        var stoppedAt = 0L; private set
        /** 返回 true = 这次是「新开始一次听写」。 */
        fun update(rec: Boolean, now: Long): Boolean {
            val started = rec && !recording
            if (recording && !rec) stoppedAt = now
            if (rec) stoppedAt = 0L
            recording = rec
            return started
        }
        fun counts(now: Long): Boolean = recording || (stoppedAt > 0L && now - stoppedAt <= AFTER_RECORDING_MS)
    }

    /** 进度 0..1；[t0] 在未来（时钟回拨）也按 0 算，超过 [DURATION_MS] 一律 1。 */
    fun progress(now: Long, t0: Long): Float = ((now - t0).toFloat() / DURATION_MS).coerceIn(0f, 1f)

    /**
     * 3.6.2（RJ 12-13「故障输入效果不是很好」）：改成「解码」式——新字先是乱跳的符号（主题色），
     * 从左到右一个个「解」成真字（颜色由主题色过渡到正文色）。不再画点阵 / 斜线块 / 坐标标签 / 追踪线。
     */
    const val SCRAMBLE = "01#%&*+=<>/?!@\$アイウエオカキクケコサシスセソ"

    /** 段内第 [k] 个字（共 [n] 个）开始变成真字的进度：0.3 起，最后一个在 0.75。 */
    fun resolveAt(k: Int, n: Int): Float = 0.3f + 0.35f * k / max(1, n - 1).toFloat()

    /** 真字的显现程度 0..1（解码后 0.15 的进度内渐显）。 */
    fun realAlpha(p: Float, k: Int, n: Int): Float = ((p - resolveAt(k, n)) / REVEAL).coerceIn(0f, 1f)
    /** 3.6.5：由糊变清的那段进度（原 0.15，加长才看得出模糊）。 */
    const val REVEAL = 0.25f

    /**
     * 这一刻这个位置显示的乱码符号。3.6.5：按时间换（每 [SCRAMBLE_MS] 换一次），不再按帧——
     * 原来每 2 帧一换，120Hz 屏上一秒跳 60 次，RJ 嫌刷新太高。[tick] 用 [scrambleTick] 算。
     */
    fun scramble(seed: Int, index: Int, tick: Int): Char = SCRAMBLE[Math.floorMod(seed * 31 + index * 7 + tick * 13, SCRAMBLE.length)]
    const val SCRAMBLE_MS = 120L
    fun scrambleTick(now: Long, t0: Long): Int = (max(0L, now - t0) / SCRAMBLE_MS).toInt()

    /** 3.6.5 模糊：最糊时的半径（像素，按字号比例），解出时降到 0。 */
    const val BLUR_MAX = 0.28f
    fun blurRadius(ra: Float, fontPx: Float): Float = BLUR_MAX * fontPx * (1f - ra).coerceIn(0f, 1f)

    /**
     * 3.6.5 粒子聚合：每个新字一团小点，从四周散开的位置聚拢到字形上，字由糊变清时点淡掉（像微信语音转文字）。
     * [gather] = 聚拢进度 0..1：在该字开始解码前 [GATHER] 的进度里完成。
     */
    const val GATHER = 0.32f
    const val PARTICLES = 22
    fun gather(p: Float, k: Int, n: Int): Float {
        val end = resolveAt(k, n); val start = max(0f, end - GATHER)
        return ((p - start) / max(1e-3f, end - start)).coerceIn(0f, 1f)
    }
    fun easeOut(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }
    /** 第 [j] 个粒子起点相对字中心的方向和距离（距离按字高的 0.6～1.5 倍），种子定死，同一个字每帧一样。 */
    fun scatter(seed: Int, index: Int, j: Int): Pair<Float, Float> {
        val h = (seed * 73856093) xor (index * 19349663) xor (j * 83492791)
        val ang = Math.floorMod(h, 3600) / 3600f * (2 * Math.PI).toFloat()
        val dist = 0.6f + Math.floorMod(h ushr 7, 900) / 1000f
        return Pair(kotlin.math.cos(ang) * dist, kotlin.math.sin(ang) * dist)
    }
    /** 粒子不透明度：聚拢开头快速出现，字变清时淡掉。 */
    fun particleAlpha(g: Float, ra: Float): Float = (g / 0.2f).coerceIn(0f, 1f) * (1f - ra).coerceIn(0f, 1f)

    /**
     * 3.6.4（RJ 12-14「这两种效果微调融合一下」）：以 3.6.2 的「解码」为主，只借 3.6.3 的「追踪」点缀——
     * 最新一段外面一圈很淡的细框、角上小号「x: y:」坐标、从上一段连过来的一根细追踪线；都很淡，随解码淡出。
     * 不再用实心块盖字（3.6.3 字会被盖成空格）。
     */
    const val TRACE_ALPHA = 0.45f
    /** 点缀的不透明度：出现快（前 10%），解完前淡掉（0.7 起）。 */
    fun traceAlpha(p: Float): Float = TRACE_ALPHA * (p / 0.1f).coerceIn(0f, 1f) * ((0.9f - p) / 0.2f).coerceIn(0f, 1f)

    /** 3.5.6（审查 3）：单字重画用的纯文字（去掉变换里加的透明 span，否则画出来还是透明的）。 */
    fun plainChar(text: CharSequence, i: Int): String = text.subSequence(i, i + 1).toString()
}

internal class GlitchState {
    /** [from] = 追踪线起点（上一次出字的中心），出字时定下、整段特效期间都画（3.5.6 审查 5）。 */
    data class Burst(val start: Int, val end: Int, val t0: Long, val seed: Int, val from: Offset? = null)
    val bursts = mutableStateListOf<Burst>()
    var layout: TextLayoutResult? by mutableStateOf(null)
    var now by mutableLongStateOf(0L)
    var frame = 0
    /** 上一次出字的位置（画追踪线）。 */
    var last: Offset? = null
    /**
     * 3.6.4（RJ 录屏「你好啊有什么      你」）：变换里当前藏住的范围。BasicTextField 只在 text 或变换对象变了才重算变换，
     * 段结束后透明 span 会残留到下次重组，字就成了空格。浮层把这些「藏着却已不在特效里」的字照常画回来兜底。
     */
    var hidden: List<IntRange> = emptyList()
    fun progress(b: Burst): Float = GlitchInput.progress(now, b.t0)
    /** 墙钟兜底：过期的段不管帧循环有没有跑到都不再藏字 / 画块。 */
    fun live(): List<Burst> { val t = System.currentTimeMillis(); return bursts.filter { GlitchInput.progress(t, it.t0) < 1f } }
    fun prune(t: Long) { bursts.removeAll { GlitchInput.progress(t, it.t0) >= 1f } }
    fun active(): Boolean = bursts.isNotEmpty()
    /** 新一次听写 / 清空输入框：追踪线不再从旧位置拉过来。 */
    fun reset() { last = null; bursts.clear() }
    /** 让外层在段增减时重组，换一个新的变换对象（否则 BasicTextField 不重算，透明 span 残留）。 */
    val revision: Int get() = bursts.size
}

/** 记住故障状态：[text] 每次被外部（语音）改出新字就起一次特效。[typed] = 用户自己敲出来的最新文本（不触发）。 */
@Composable
internal fun rememberGlitch(text: String, typed: String?, voice: Boolean, enabled: Boolean): GlitchState {
    val g = remember { GlitchState() }
    var prev by remember { mutableStateOf(text) }
    val win = remember { GlitchInput.VoiceWindow() }
    val voiceNow by rememberUpdatedState(voice)
    LaunchedEffect(voice) { if (win.update(voice, System.currentTimeMillis())) g.reset() }
    LaunchedEffect(text) {
        val old = prev; prev = text
        val now = System.currentTimeMillis()
        if (win.update(voiceNow, now)) g.reset()
        if (text.isEmpty()) { g.reset(); return@LaunchedEffect }
        if (!enabled || text == typed || !win.counts(now)) return@LaunchedEffect
        val r = GlitchInput.newRange(old, text) ?: return@LaunchedEffect
        // 之前的特效里还没定形、却已被改掉的字直接丢掉
        g.bursts.removeAll { it.end > text.length }
        g.bursts += GlitchState.Burst(r.first, r.last + 1, now, (text.length * 7919 + r.first) and 0xFFFF, from = g.last)
    }
    // 3.5.7：帧循环常驻。旧写法按 active() 当 key 重启，若同一帧里「最后一段刚结束 → 新一段又进来」，
    // key 没变、循环却已退出，新字就永远停在点阵 / 方块（RJ 12-13 录屏）。
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.snapshotFlow { g.bursts.isNotEmpty() }.first { it }
            while (g.active()) {
                withFrameNanos { }
                g.now = System.currentTimeMillis(); g.frame++
                g.prune(g.now)
            }
        }
    }
    return g
}

/** 新字按进度渐显（前段透明，让点阵占位）。 */
internal fun glitchTransformation(g: GlitchState): VisualTransformation = VisualTransformation { text ->
    val live = g.live()
    if (live.isEmpty()) { g.hidden = emptyList(); return@VisualTransformation TransformedText(text, OffsetMapping.Identity) }
    val b = AnnotatedString.Builder(text)
    val hid = ArrayList<IntRange>()
    for (burst in live) {
        val s = burst.start.coerceIn(0, text.length); val e = burst.end.coerceIn(s, text.length)
        if (e > s) { b.addStyle(SpanStyle(color = Color.Transparent), s, e); hid += s until e }
    }
    g.hidden = hid
    TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
}

/**
 * 在输入框文字层上画「解码」：未解出的字是主题色乱码（底下一层很淡的主题色格子），按顺序解成真字；
 * 最新一段末尾有一根闪动的主题色光标，下面一条细线随解码往右缩短。真字在 [glitchTransformation] 里先藏住，这里按进度画回来。
 */
@Composable
internal fun Modifier.glitchOverlay(g: GlitchState, ink: Color, accent: Color): Modifier {
    // 3.6.4（审查 13）：默认缓存只有 8 条，一段 14 个字每帧都在失效
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val labelStyle = TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    return this.drawWithContent {
        drawContent()
        val layout = g.layout ?: return@drawWithContent
        val nowT = g.now // 读一下，让每帧重画
        val live = g.live()
        val fontPx = layout.layoutInput.style.fontSize.let { if (it.isSp) it.toPx() else 16.dp.toPx() }
        val len = layout.layoutInput.text.length
        val style = layout.layoutInput.style
        // 兜底：变换还藏着、但已不在任何进行中特效里的字，照常画出来（不留空格）
        for (h in g.hidden) for (i in h) {
            if (i >= len || live.any { i >= it.start && i < it.end }) continue
            val r = layout.getBoundingBox(i)
            if (r.width <= 0f) continue
            drawText(measurer.measure(GlitchInput.plainChar(layout.layoutInput.text, i), style), color = ink, topLeft = Offset(r.left, r.top))
        }
        if (live.isEmpty()) return@drawWithContent
        val newest = live.last()
        for (burst in live) {
            val p = g.progress(burst)
            val tick = GlitchInput.scrambleTick(nowT, burst.t0)
            val end = min(burst.end, len)
            val n = end - burst.start
            if (n <= 0) continue
            var box: Rect? = null
            var pendingLeft = Float.NaN
            for (i in burst.start until end) {
                val r = layout.getBoundingBox(i)
                if (r.width <= 0f) continue
                box = box?.let { Rect(min(it.left, r.left), min(it.top, r.top), max(it.right, r.right), max(it.bottom, r.bottom)) } ?: r
                val k = i - burst.start
                val ra = GlitchInput.realAlpha(p, k, n)
                val ch = GlitchInput.plainChar(layout.layoutInput.text, i)
                val baseline = layout.getLineBaseline(layout.getLineForOffset(i))
                // 3.6.5 粒子聚合：点从四周聚到字形上
                val gp = GlitchInput.gather(p, k, n)
                val pa = GlitchInput.particleAlpha(gp, ra)
                if (pa > 0.01f) {
                    val dots = GlyphDots.of(ch)
                    val sz = r.height * 0.87f
                    val e = GlitchInput.easeOut(gp)
                    val dotR = max(1.2f, fontPx * 0.06f)
                    val cnt = min(GlitchInput.PARTICLES, dots.size / 2)
                    for (j in 0 until cnt) {
                        val tx = r.center.x + (dots[j * 2] - 0.5f) * sz
                        val ty = r.center.y + (dots[j * 2 + 1] - 0.5f) * sz
                        val (sx, sy) = GlitchInput.scatter(burst.seed, i, j)
                        val x = tx + sx * r.height * (1f - e); val y = ty + sy * r.height * (1f - e)
                        drawCircle(accent.copy(alpha = 0.85f * pa), dotR * (1.6f - 0.6f * e), Offset(x, y))
                    }
                }
                if (ra < 1f) {
                    if (pendingLeft.isNaN()) pendingLeft = r.left
                    val sa = (1f - ra) * gp
                    if (sa > 0.01f) {
                        val dx = GlitchInput.jitter(burst.seed, i, tick, ra, r.width * 0.06f)
                        val sym = GlitchInput.scramble(burst.seed, i, tick).toString()
                        blurText(sym, r.left + dx, baseline, fontPx, GlitchInput.blurRadius(0f, fontPx), accent.copy(alpha = 0.55f * sa), center = r.width)
                    }
                }
                if (ra > 0f) {
                    // 3.6.5 模糊：真字由糊变清
                    blurText(ch, r.left, baseline, fontPx, GlitchInput.blurRadius(ra, fontPx), androidx.compose.ui.graphics.lerp(accent, ink, ra).copy(alpha = ra), center = 0f)
                }
            }
            val bx = box ?: continue
            if (burst !== newest || p >= 1f) continue
            val oa = GlitchInput.overlayAlpha(p)
            // 3.6.4 融合：追踪点缀（淡、细、随解码消失）
            val ta = GlitchInput.traceAlpha(p)
            if (ta > 0.01f) {
                val f = Rect(bx.left - 3f, bx.top - 2f, bx.right + 3f, bx.bottom + 2f)
                drawRect(accent.copy(alpha = ta), f.topLeft, f.size, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                val tag = measurer.measure(GlitchInput.label(f.left.toInt(), f.top.toInt()), labelStyle)
                if (f.top - tag.size.height >= 0f) drawText(tag, color = accent.copy(alpha = ta), topLeft = Offset(f.left, f.top - tag.size.height))
                burst.from?.let { from -> drawLine(accent.copy(alpha = ta * 0.8f), from, Offset(f.left, f.center.y), strokeWidth = 1f) }
            }
            g.last = Offset(bx.right, bx.center.y)
            // 未解出部分下面的细线（随解码往右缩短）
            if (!pendingLeft.isNaN()) drawLine(accent.copy(alpha = 0.7f), Offset(pendingLeft, bx.bottom - 1f), Offset(bx.right, bx.bottom - 1f), strokeWidth = 2f)
            // 末尾闪动的光标
            if ((nowT / 400L) % 2L == 0L) drawRect(accent.copy(alpha = 0.9f * oa), Offset(bx.right + 2f, bx.top + bx.height * 0.15f), Size(3f, bx.height * 0.7f))
        }
    }
}

/** 3.6.5：用系统字体画一个带模糊的字（BlurMaskFilter，API 28+ 硬件加速支持）。[center] > 0 时在该宽度里居中。 */
private val blurPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
private val blurCache = HashMap<Int, android.graphics.BlurMaskFilter>()
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.blurText(s: String, x: Float, baseline: Float, sizePx: Float, radius: Float, color: Color, center: Float) {
    if (color.alpha <= 0.01f) return
    drawIntoCanvas { c ->
        val p = blurPaint
        p.textSize = sizePx
        p.typeface = android.graphics.Typeface.DEFAULT
        p.color = color.toArgb()
        val q = (radius * 2f).toInt() // 半像素一档，缓存滤镜
        p.maskFilter = if (q <= 0) null else blurCache.getOrPut(q) { android.graphics.BlurMaskFilter(q / 2f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
        val dx = if (center > 0f) (center - p.measureText(s)) / 2f else 0f
        c.nativeCanvas.drawText(s, x + dx, baseline, p)
    }
}

/** 3.6.5 粒子聚合用：把一个字画到 32×32 的小图上，取笔画上的点（0..1 坐标），按字缓存。 */
internal object GlyphDots {
    private const val N = 32
    private val cache = object : LinkedHashMap<String, FloatArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > 256
    }
    fun of(s: String): FloatArray = cache.getOrPut(s) { sample(s) }
    private fun sample(s: String): FloatArray {
        if (s.isBlank()) return FloatArray(0)
        val bmp = android.graphics.Bitmap.createBitmap(N, N, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = N * 0.85f; textAlign = android.graphics.Paint.Align.CENTER; color = android.graphics.Color.BLACK }
        val fm = p.fontMetrics
        c.drawText(s, N / 2f, N / 2f - (fm.ascent + fm.descent) / 2f, p)
        val px = IntArray(N * N); bmp.getPixels(px, 0, N, 0, 0, N, N); bmp.recycle()
        val pts = ArrayList<Int>()
        for (i in px.indices) if ((px[i] ushr 24) > 128) pts += i
        if (pts.isEmpty()) return FloatArray(0)
        val want = min(GlitchInput.PARTICLES, pts.size)
        val out = FloatArray(want * 2)
        for (j in 0 until want) {
            val idx = pts[(j * pts.size / want + (j * 7) % max(1, pts.size / want)).coerceAtMost(pts.size - 1)]
            out[j * 2] = (idx % N + 0.5f) / N; out[j * 2 + 1] = (idx / N + 0.5f) / N
        }
        return out
    }
}
