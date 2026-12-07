package com.iris.localai.ui.chat

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.SheetHeader
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.chatScaled

/**
 * 3.3.5 「选择文本」全屏页（消息 ⋯ / 长按菜单进入）。
 *
 * 为什么不用 SelectionContainer：对话列表里每条消息各有一个 SelectionContainer，选择柄拖动的位置是按消息自身坐标
 * 累加的，列表滚动后选择不会跟着延伸；选择柄又画在独立的 Popup 窗口里，外层拿不到手指位置，所以在列表里做不了
 * 「拖到边缘自动滚动」。Compose 1.7 还把 emoji 当成「非单词字符」，长按 emoji 选不中。
 * 这里用自己的选择：长按选一个词（emoji 也算一个），按住继续拖或拖两端的选择柄扩选；手指停在上 / 下边缘时
 * 每帧自动滚动，并按手指所在位置重新计算选区（手指不动也会继续扩选）。纯逻辑在 [TextPick]（V3030501Test）。
 */
object TextPick {
    /** 边缘自动滚动区（dp）与最大速度（dp / 帧）。 */
    const val EDGE_DP = 56f
    const val MAX_SPEED_DP = 18f
    /** 选择柄触控半径（dp）。 */
    const val HANDLE_TOUCH_DP = 28f

    /** [offset] 处的「词」：字母 / 数字 / 汉字连成的词、或一个 emoji（含组合序列）；空白处选一个字符。 */
    fun wordRange(text: String, offset: Int): IntRange {
        if (text.isEmpty()) return IntRange.EMPTY
        val o = offset.coerceIn(0, text.length - 1)
        val words = java.text.BreakIterator.getWordInstance()
        words.setText(text)
        var end = words.following(o)
        if (end == java.text.BreakIterator.DONE) end = text.length
        var start = words.previous()
        if (start == java.text.BreakIterator.DONE) start = 0
        if (start > o || end <= o) { start = o; end = o + 1 }
        val seg = text.substring(start, end)
        // 空白 / 很长的一段标点：只选手指下那一个字（按字形簇，emoji 不拆开）
        if (seg.isBlank() || seg.length > 64) return graphemeAt(text, o)
        return start until end
    }

    /** [o] 所在的一个字形簇（emoji 的代理对、变体选择符、ZWJ 序列不拆开）。 */
    fun graphemeAt(text: String, o: Int): IntRange {
        val chars = java.text.BreakIterator.getCharacterInstance()
        chars.setText(text)
        var end = chars.following(o.coerceIn(0, text.length - 1))
        if (end == java.text.BreakIterator.DONE) end = text.length
        var start = chars.previous()
        if (start == java.text.BreakIterator.DONE) start = 0
        return start until end
    }

    /** 长按后继续拖：以长按选中的 [anchor] 为基准，向 [m] 延伸。返回 [start, end)。 */
    fun extend(anchor: IntRange, m: Int): Pair<Int, Int> =
        if (m >= anchor.first) anchor.first to maxOf(anchor.last + 1, m) else m to anchor.last + 1

    /** 拖起始柄 / 结束柄（至少保留 1 个字符）。 */
    fun moveStart(m: Int, end: Int): Pair<Int, Int> = m.coerceIn(0, maxOf(0, end - 1)) to end
    fun moveEnd(start: Int, m: Int, len: Int): Pair<Int, Int> = start to m.coerceIn(minOf(len, start + 1), len)

    /** 手指在 [y]（视口高 [h]）时每帧滚动多少（负 = 向上）：越靠边越快，[edge] 以外为 0。 */
    fun edgeSpeed(y: Float, h: Float, edge: Float, max: Float): Float {
        if (h <= 0f || edge <= 0f) return 0f
        return when {
            y < edge -> -max * ((edge - y) / edge).coerceIn(0f, 1f)
            y > h - edge -> max * ((y - (h - edge)) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }
}

private enum class DragKind { NONE, WORD, START, END }

@Composable
internal fun SelectTextPage(text: String, actions: SelectionActions?, onClose: () -> Unit) {
    val c = Iris.colors
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var sel by remember(text) { mutableStateOf<Pair<Int, Int>?>(null) }
    var drag by remember { mutableStateOf(DragKind.NONE) }
    var anchor by remember { mutableStateOf(IntRange.EMPTY) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var fingerX by remember { mutableFloatStateOf(0f) }
    var viewH by remember { mutableFloatStateOf(0f) }
    val padPx = with(density) { IrisSpace.L.toPx() }
    val edgePx = with(density) { TextPick.EDGE_DP.dp.toPx() }
    val maxSpeedPx = with(density) { TextPick.MAX_SPEED_DP.dp.toPx() }
    val handleTouchPx = with(density) { TextPick.HANDLE_TOUCH_DP.dp.toPx() }
    val handleR = with(density) { 7.dp.toPx() }
    val accent = c.accent

    // 视口坐标 → 文字下标（文字顶部 = 留白 - 已滚动距离）
    fun offsetAt(x: Float, y: Float): Int? {
        val l = layout ?: return null
        val ty = (y - padPx + scroll.value).coerceIn(0f, l.size.height.toFloat() - 1f)
        return l.getOffsetForPosition(Offset(x - padPx, ty))
    }
    fun update(x: Float, y: Float) {
        val m = offsetAt(x, y) ?: return
        val cur = sel
        sel = when (drag) {
            DragKind.WORD -> TextPick.extend(anchor, m)
            DragKind.START -> if (cur != null) TextPick.moveStart(m, cur.second) else null
            DragKind.END -> if (cur != null) TextPick.moveEnd(cur.first, m, text.length) else null
            DragKind.NONE -> cur
        }
    }
    fun handlePos(i: Int): Offset? {
        val l = layout ?: return null
        val r = l.getCursorRect(i.coerceIn(0, text.length))
        return Offset(r.left + padPx, r.bottom + padPx - scroll.value)
    }

    // 拖到上 / 下边缘：每帧滚一点，并按手指位置重算选区（手指不动也继续扩选）。
    LaunchedEffect(drag) {
        if (drag == DragKind.NONE) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val v = TextPick.edgeSpeed(fingerY, viewH, edgePx, maxSpeedPx)
            if (v != 0f) {
                val before = scroll.value
                scroll.dispatchRawDelta(v)
                if (scroll.value != before) update(fingerX, fingerY)
            }
        }
    }

    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding()) {
        SheetHeader(I18n.s(R.string.sel335_title)) {
            PressableIcon(IrisIcons.Close, I18n.s(R.string.ui_b15d91), size = 40.dp, iconSize = IrisDimens.iconMedium, tint = c.text, onClick = onClose)
        }
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .onSizeChanged { viewH = it.height.toFloat() }
                .pointerInput(text) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val cur = sel
                        // 1) 按在选择柄上：直接拖柄
                        val onHandle = cur?.let { (s, e) ->
                            val hs = handlePos(s); val he = handlePos(e)
                            when {
                                he != null && (down.position - he).getDistance() <= handleTouchPx -> DragKind.END
                                hs != null && (down.position - hs).getDistance() <= handleTouchPx -> DragKind.START
                                else -> null
                            }
                        }
                        var kind = onHandle
                        if (kind == null) {
                            // 2) 等长按；期间一动就交给滚动（不消费事件）
                            var moved = false
                            var up = false
                            withTimeoutOrNull(longPressMs) {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                    if (ch == null || !ch.pressed) { up = true; break }
                                    if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) { moved = true; break }
                                }
                            }
                            if (up && !moved) { sel = null; return@awaitEachGesture } // 轻点：取消选择
                            if (moved || up) return@awaitEachGesture
                            val o = offsetAt(down.position.x, down.position.y) ?: return@awaitEachGesture
                            anchor = TextPick.wordRange(text, o)
                            if (anchor.isEmpty()) return@awaitEachGesture
                            sel = anchor.first to anchor.last + 1
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            kind = DragKind.WORD
                        }
                        down.consume()
                        fingerX = down.position.x; fingerY = down.position.y
                        drag = kind
                        try {
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch: PointerInputChange = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) { ch.consume(); break }
                                if (ch.positionChange() != Offset.Zero) {
                                    fingerX = ch.position.x; fingerY = ch.position.y
                                    update(fingerX, fingerY)
                                }
                                ch.consume()
                            }
                        } finally {
                            drag = DragKind.NONE
                        }
                    }
                },
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(IrisSpace.L)) {
                Text(
                    text, style = IrisType.message.chatScaled(), color = c.text,
                    onTextLayout = { layout = it },
                    modifier = Modifier.fillMaxWidth().drawBehind {
                        val s = sel ?: return@drawBehind
                        val l = layout ?: return@drawBehind
                        drawPath(l.getPathForRange(s.first, s.second), accent.copy(alpha = 0.28f))
                    },
                )
            }
            // 选择柄：画在同一窗口里（拖动由上面的手势处理）
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val s = sel ?: return@Canvas
                scroll.value // 滚动时重画
                for (p in listOfNotNull(handlePos(s.first), handlePos(s.second))) {
                    if (p.y < -handleR || p.y > size.height + handleR) continue
                    drawCircle(accent, radius = handleR, center = Offset(p.x, p.y + handleR))
                    drawRect(accent, topLeft = Offset(p.x - 1.dp.toPx(), p.y - 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(2.dp.toPx(), 2.dp.toPx() + handleR))
                }
            }
        }
        // 底部操作条：有选区时出现
        val s = sel
        if (s != null && drag == DragKind.NONE) {
            val picked = text.substring(s.first.coerceIn(0, text.length), s.second.coerceIn(0, text.length))
            val items = buildList {
                add(BarItem(I18n.s(R.string.sel27_copy)) { clipboard.setText(AnnotatedString(picked)); sel = null })
                add(BarItem(I18n.s(R.string.sel27_all)) { sel = 0 to text.length })
                if (actions != null) add(BarItem(I18n.s(R.string.sel27_quote)) { actions.onQuote(picked); onClose() })
                add(BarItem(I18n.s(R.string.sel27_share)) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, picked)
                    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
            Box(Modifier.fillMaxWidth().padding(bottom = IrisSpace.S), contentAlignment = Alignment.Center) { SelectionBar(items) }
        }
    }
}
