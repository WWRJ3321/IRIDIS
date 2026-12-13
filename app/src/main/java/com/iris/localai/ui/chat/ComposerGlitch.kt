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
import androidx.compose.ui.graphics.drawscope.clipRect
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

    /** 段内第 [k] 个字（共 [n] 个）开始变成真字的进度：0.35 起，最后一个在 0.75。 */
    fun resolveAt(k: Int, n: Int): Float = 0.35f + 0.4f * k / max(1, n - 1).toFloat()

    /**
     * 3.6.3（RJ 12-14「现在也不错但是没有当初那种感觉」，参考 ff-tracking 录屏）：回到「追踪」感——
     * 未定形的字是带细框的块：点阵字 / 斜线块 / 反白块三种轮换；最新的块挂「x: y:」坐标、拉出细追踪线；
     * 定形时先是 LED 点阵字带一点辉光，再慢慢变回正常字。
     */
    /** 点阵间距（像素）：约字高的 1/9，至少 3 px。 */
    fun dotPitch(lineHeight: Float): Float = max(3f, lineHeight / 9f)

    /** 定形后点阵纹理还剩多少（0 = 正常字）。 */
    fun dotAmount(ra: Float): Float = (1f - ra).coerceIn(0f, 1f)

    /** 真字的显现程度 0..1（解码后 0.15 的进度内渐显）。 */
    fun realAlpha(p: Float, k: Int, n: Int): Float = ((p - resolveAt(k, n)) / 0.15f).coerceIn(0f, 1f)

    /** 这一帧这个位置显示的乱码符号（每 2 帧换一个）。 */
    fun scramble(seed: Int, index: Int, frame: Int): Char = SCRAMBLE[Math.floorMod(seed * 31 + index * 7 + (frame / 2) * 13, SCRAMBLE.length)]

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
    fun progress(b: Burst): Float = GlitchInput.progress(now, b.t0)
    /** 墙钟兜底：过期的段不管帧循环有没有跑到都不再藏字 / 画块。 */
    fun live(): List<Burst> { val t = System.currentTimeMillis(); return bursts.filter { GlitchInput.progress(t, it.t0) < 1f } }
    fun prune(t: Long) { bursts.removeAll { GlitchInput.progress(t, it.t0) >= 1f } }
    fun active(): Boolean = bursts.isNotEmpty()
    /** 新一次听写 / 清空输入框：追踪线不再从旧位置拉过来。 */
    fun reset() { last = null; bursts.clear() }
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
    if (live.isEmpty()) return@VisualTransformation TransformedText(text, OffsetMapping.Identity)
    val b = AnnotatedString.Builder(text)
    for (burst in live) {
        val s = burst.start.coerceIn(0, text.length); val e = burst.end.coerceIn(s, text.length)
        if (e > s) b.addStyle(SpanStyle(color = Color.Transparent), s, e)
    }
    TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
}

/**
 * 在输入框文字层上画「追踪」故障：未定形的字是细框块（点阵字 / 斜线块 / 反白块轮换、带横向抖动），
 * 最新一段的块挂坐标标签并拉出细追踪线；按顺序定形成 LED 点阵字，再淡回正常字。真字在 [glitchTransformation] 里先藏住。
 */
@Composable
internal fun Modifier.glitchOverlay(g: GlitchState, ink: Color, accent: Color): Modifier {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    return this.drawWithContent {
        drawContent()
        val layout = g.layout ?: return@drawWithContent
        @Suppress("UNUSED_VARIABLE") val tick = g.now // 读一下，让每帧重画
        val live = g.live()
        if (live.isEmpty()) return@drawWithContent
        val len = layout.layoutInput.text.length
        val style = layout.layoutInput.style
        val newest = live.last()
        val hair = 1f
        fun layer(r: Rect, body: () -> Unit) {
            drawContext.canvas.saveLayer(r.inflate(2f), androidx.compose.ui.graphics.Paint())
            body()
            drawContext.canvas.restore()
        }
        /** 在层里把字挖成点阵：按间距擦掉横竖细线。 */
        fun dots(r: Rect, pitch: Float, amount: Float) {
            if (amount <= 0f) return
            val k = androidx.compose.ui.graphics.Color.Black.copy(alpha = amount)
            val w = pitch * 0.42f
            var y = r.top - (r.top % pitch); while (y < r.bottom) { drawLine(k, Offset(r.left - 2f, y), Offset(r.right + 2f, y), w, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut); y += pitch }
            var x = r.left - (r.left % pitch); while (x < r.right) { drawLine(k, Offset(x, r.top - 2f), Offset(x, r.bottom + 2f), w, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut); x += pitch }
        }
        fun hatch(r: Rect, color: Color, pitch: Float) {
            clipRect(r.left, r.top, r.right, r.bottom) {
                var x = r.left - r.height
                while (x < r.right) { drawLine(color, Offset(x, r.bottom), Offset(x + r.height, r.top), 1.2f); x += pitch }
            }
        }
        for (burst in live) {
            val p = g.progress(burst)
            val end = min(burst.end, len)
            val n = end - burst.start
            if (n <= 0) continue
            val oa = GlitchInput.overlayAlpha(p)
            var first: Rect? = null; var lastBox: Rect? = null
            for (i in burst.start until end) {
                val r0 = layout.getBoundingBox(i)
                if (r0.width <= 0f) continue
                val k = i - burst.start
                val ra = GlitchInput.realAlpha(p, k, n)
                val pitch = GlitchInput.dotPitch(r0.height)
                val ch = GlitchInput.plainChar(layout.layoutInput.text, i)
                if (ra < 1f) {
                    val dx = GlitchInput.jitter(burst.seed, i, g.frame, ra, r0.width * 0.12f)
                    val r = Rect(r0.left + dx - 1.5f, r0.top + r0.height * 0.08f, r0.right + dx + 1.5f, r0.bottom - r0.height * 0.08f)
                    if (first == null) first = r
                    lastBox = r
                    val a = 1f - ra
                    val glyph = measurer.measure(ch, style)
                    val gl = Offset(r0.left + dx, r0.top)
                    when (GlitchInput.cellKind(burst.seed, i, g.frame)) {
                        0 -> layer(r) { // 点阵字 + 淡淡的底格
                            drawRect(ink.copy(alpha = 0.10f * a), r.topLeft, r.size)
                            drawText(glyph, color = ink.copy(alpha = a), topLeft = gl)
                            dots(r, pitch, 1f)
                        }
                        1 -> hatch(r, ink.copy(alpha = 0.75f * a), pitch * 1.3f) // 斜线块
                        else -> layer(r) { // 反白块：亮块里把字挖空，再点阵化
                            drawRect(ink.copy(alpha = 0.85f * a), r.topLeft, r.size)
                            drawText(glyph, color = Color.Black, topLeft = gl, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
                            dots(r, pitch, 0.8f)
                        }
                    }
                    drawRect(ink.copy(alpha = 0.8f * a), r.topLeft, r.size, style = androidx.compose.ui.graphics.drawscope.Stroke(hair))
                }
                if (ra > 0f) {
                    // 定形：LED 点阵字（主题色辉光）→ 正常字
                    val res = measurer.measure(ch, style)
                    val d = GlitchInput.dotAmount(ra)
                    if (d > 0f) drawText(res, color = accent.copy(alpha = 0.35f * d * ra), topLeft = Offset(r0.left - 1.2f, r0.top))
                    layer(r0) {
                        drawText(res, color = androidx.compose.ui.graphics.lerp(accent, ink, 0.4f + 0.6f * ra).copy(alpha = ra), topLeft = Offset(r0.left, r0.top))
                        dots(r0, GlitchInput.dotPitch(r0.height), d * 0.9f)
                    }
                }
            }
            if (burst !== newest || p >= 1f || oa <= 0f) continue
            val f = first ?: continue
            val l = lastBox ?: f
            val line = ink.copy(alpha = 0.45f * oa)
            // 追踪线：从块的角拉向画面外（被输入框边裁掉，像录屏里那样「飞出去」），再从上一次出字处连过来
            drawLine(line, Offset(f.left, f.bottom), Offset(f.left - size.width, f.bottom + size.width * 0.35f), hair)
            drawLine(line, Offset(l.right, l.bottom), Offset(l.right + size.width * 0.4f, l.bottom + size.width), hair)
            burst.from?.let { drawLine(line, it, f.center, hair) }
            // 坐标标签：第一个块左上、最后一个块右下
            val la = ink.copy(alpha = 0.85f * oa)
            val t1 = measurer.measure(GlitchInput.label(f.left.toInt(), f.top.toInt()), labelStyle)
            drawText(t1, color = la, topLeft = Offset(f.left, f.top - t1.size.height))
            if (l !== f) {
                val t2 = measurer.measure(GlitchInput.label(l.right.toInt(), l.bottom.toInt()), labelStyle)
                drawText(t2, color = la, topLeft = Offset(l.right - t2.size.width, l.bottom))
            }
        }
        // 下一段的追踪线从这次出字的位置连过来
        layout.let { lay -> if (newest.end <= len && newest.end > 0) { val r = lay.getBoundingBox(newest.end - 1); if (r.width > 0f) g.last = r.center } }
    }
}
