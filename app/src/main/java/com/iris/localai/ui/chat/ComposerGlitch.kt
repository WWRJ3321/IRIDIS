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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlin.math.max
import kotlin.math.min

/**
 * 3.5.5（I-057，RJ 12-13）：「故障输入」效果，先只用在语音输入出字上（测试版）。
 * 参考 ff-tracking 那种画面：新出来的字先是 LED 点阵 + 斜线块在原地抖，旁边挂坐标标签「x: … y: …」，
 * 前后两次出字之间拉一条细追踪线，约 0.65 秒后定形成正常的字。系统关动画时不做。
 * 纯逻辑在 [GlitchInput]（单测）。
 */
internal object GlitchInput {
    const val DURATION_MS = 650L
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
 * 在输入框文字层上画故障：点阵 / 斜线块 / 空心框、坐标标签、追踪线。挂在 decorationBox 里包住 inner() 的 Box 上，
 * 坐标和 [GlitchState.layout] 一致。真字在 [glitchTransformation] 里先藏住，这里按进度把它画回来。
 */
@Composable
internal fun Modifier.glitchOverlay(g: GlitchState, ink: Color, accent: Color): Modifier {
    val measurer = rememberTextMeasurer()
    val tagStyle = remember(ink) { TextStyle(fontFamily = FontFamily.Monospace, fontSize = 8.sp, color = ink.copy(alpha = 0.75f)) }
    return this.drawWithContent {
        drawContent()
        val layout = g.layout ?: return@drawWithContent
        @Suppress("UNUSED_VARIABLE") val tick = g.now // 读一下，让每帧重画
        val live = g.live()
        if (live.isEmpty()) return@drawWithContent
        val len = layout.layoutInput.text.length
        val newest = live.last()
        for (burst in live) {
            val p = g.progress(burst)
            val oa = GlitchInput.overlayAlpha(p)
            val ga = GlitchInput.glyphAlpha(p)
            var box: Rect? = null
            for (i in burst.start until min(burst.end, len)) {
                val r = layout.getBoundingBox(i)
                if (r.width <= 0f) continue
                box = box?.let { Rect(min(it.left, r.left), min(it.top, r.top), max(it.right, r.right), max(it.bottom, r.bottom)) } ?: r
                val dx = GlitchInput.jitter(burst.seed, i, g.frame, p, r.width * 0.35f)
                val cell = r.translate(dx, 0f)
                // 真字：按进度画回来（单字渲染，跟原字同位置同样式）
                if (ga > 0f) {
                    val res = measurer.measure(GlitchInput.plainChar(layout.layoutInput.text, i), layout.layoutInput.style)
                    drawText(res, color = ink.copy(alpha = ga), topLeft = Offset(r.left, r.top))
                }
                if (oa <= 0f) continue
                clipRect(cell.left, cell.top, cell.right, cell.bottom) {
                    when (GlitchInput.cellKind(burst.seed, i, g.frame)) {
                        0 -> { // LED 点阵
                            val step = max(2.5f, cell.width / 6f)
                            var y = cell.top + step / 2
                            var row = 0
                            while (y < cell.bottom) {
                                var x = cell.left + step / 2; var col = 0
                                while (x < cell.right) {
                                    if (Math.floorMod(burst.seed + row * 5 + col * 3 + g.frame / 2, 4) != 0)
                                        drawCircle(ink.copy(alpha = 0.85f * oa), radius = step * 0.28f, center = Offset(x, y))
                                    x += step; col++
                                }
                                y += step; row++
                            }
                        }
                        1 -> { // 斜线填充块
                            drawRect(accent.copy(alpha = 0.18f * oa), cell.topLeft, cell.size)
                            val gap = max(3f, cell.width / 4f)
                            var x = cell.left - cell.height
                            while (x < cell.right) {
                                drawLine(ink.copy(alpha = 0.8f * oa), Offset(x, cell.bottom), Offset(x + cell.height, cell.top), strokeWidth = 1.2f)
                                x += gap
                            }
                        }
                        else -> drawRect(ink.copy(alpha = 0.9f * oa), cell.topLeft, cell.size, style = Stroke(1.2f))
                    }
                }
            }
            val bx = box ?: continue
            if (oa <= 0f) continue
            // 3.5.7：几段同时在场时只给最新一段挂标签和追踪线，免得标签叠成一串、线横穿已定形的字
            if (burst !== newest) continue
            // 外框 + 坐标标签
            drawRect(accent.copy(alpha = 0.9f * oa), bx.topLeft, Size(bx.width, bx.height), style = Stroke(1f))
            val tag = measurer.measure(GlitchInput.label(bx.left.toInt(), bx.top.toInt()), tagStyle)
            val ty = if (bx.top - tag.size.height - 2f >= 0f) bx.top - tag.size.height - 2f else bx.bottom + 2f
            drawText(tag, topLeft = Offset(bx.left, ty), alpha = oa)
            // 追踪线：从这段出字时记下的上一次出字处连过来（整段特效期间都在，随 overlay 淡出）
            // 3.5.7：锚在字框左下角（贴着行底走），不再从字中间横穿，看着像删除线
            val c = Offset(bx.left, bx.bottom - 1f)
            burst.from?.let { from -> if (from != c) drawLine(accent.copy(alpha = 0.55f * oa), from, c, strokeWidth = 1f) }
            g.last = c
        }
    }
}
