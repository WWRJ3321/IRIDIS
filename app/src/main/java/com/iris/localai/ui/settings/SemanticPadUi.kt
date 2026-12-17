package com.iris.localai.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.SemanticPad
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlin.math.roundToInt

/**
 * 3.7.0 二维语义控制板（设置 › 生成，以及每个模型自己的参数页，两处共用这一个组件）：扁的板上拖一个圆点，
 * 横轴 保守 ↔ 发散、竖轴 自然重复 ↔ 强防重复，一次改好温度等几项（映射见 [SemanticPad]）。
 * 点一下 = 圆点跳过去；双击 = 回中心（默认参数）。手动改过某一项 → 圆点变空心，标题右边一个小灰字「自定义」，再拖一下就回到板上。
 * 3.7.0 第二包（RJ 12-17「太乱」）：只留标题 + 板；去掉参数格子（「高级」里有）、底部说明、「拖一下调 N 项」胶囊、
 * 板内虚线网格；板高 = 宽 × [PAD_HEIGHT_RATIO]；只留很淡的十字中线，轴标签更小更淡、贴边。
 * 3.7.0 第三包（RJ 12-17「看不到参数」）：板下面两行紧凑小字读数（[PadReadout]）——第一行横轴（温度 · Top-P · Top-K · Min-P），
 * 第二行竖轴（重复惩罚 · 窗口 · Presence），拖动时实时变；和默认不同的数字用主题色，拖动时动到的那行稍微加深；
 * 每行前面一个更淡的小标签，放不下就省掉；窄屏按项换行，不截断。
 */
internal const val PAD_HEIGHT_RATIO = 0.65f

/** 3.7.0 第三包：板下读数的字号（约 13sp，次要文字色，没有格子 / 胶囊底）。 */
internal val PAD_READOUT_SP = 13.sp

@Composable
internal fun SemanticPadCard(
    params: SemanticPad.Params,
    mask: SemanticPad.Mask = SemanticPad.Mask(),
    onChange: (SemanticPad.Params) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Iris.colors
    val haptic = LocalHapticFeedback.current
    val onChangeNow by rememberUpdatedState(onChange)
    val onBoard = SemanticPad.invert(params, mask)
    // 拖动中先用手指位置（吸附后）画，松手后以设置写回的值为准
    var dragPoint by remember { mutableStateOf<SemanticPad.Point?>(null) }
    // 拖动中的参数（读数实时跟手，不等设置写回）和按下时的参数（判断哪一行在变）
    var dragParams by remember { mutableStateOf<SemanticPad.Params?>(null) }
    var dragStart by remember { mutableStateOf<SemanticPad.Params?>(null) }
    val paramsNow = dragParams ?: params
    val shown = dragPoint ?: onBoard ?: SemanticPad.approx(params)
    val custom = dragPoint == null && onBoard == null

    Column(modifier.fillMaxWidth().padding(IrisDimens.rowPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.s(R.string.b370_pad_title), style = IrisType.row, color = c.text, modifier = Modifier.weight(1f))
            if (custom) Text(I18n.s(R.string.b370_pad_custom), style = IrisType.caption, color = c.textTertiary)
        }
        Spacer(Modifier.height(IrisDimens.space12))
        BoxWithConstraints(
            Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f / PAD_HEIGHT_RATIO).align(Alignment.CenterHorizontally)
                .clip(IrisRadius.mediumShape)
                .background(c.surfaceVariant)
                .semantics { contentDescription = I18n.s(R.string.b370_pad_title) },
        ) {
            val density = LocalDensity.current
            val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
            fun emit(px: Float, py: Float) {
                val raw = SemanticPad.fromPx(px, py, wPx, hPx)
                val (pt, p) = SemanticPad.map(raw.x, raw.y)
                val before = dragPoint
                if (pt.x == 0f && pt.y == 0f && (before == null || before.x != 0f || before.y != 0f)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (dragStart == null) dragStart = dragParams ?: params
                dragPoint = pt
                dragParams = p
                onChangeNow(p)
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(wPx, hPx) {
                        detectTapGestures(
                            onDoubleTap = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); dragPoint = null; dragParams = null; dragStart = null; onChangeNow(SemanticPad.CENTER) },
                            onTap = { o -> emit(o.x, o.y); dragPoint = null; dragParams = null; dragStart = null },
                        )
                    }
                    .pointerInput(wPx, hPx) {
                        // 按住就跟手（立即吃掉事件，外面的页面不会跟着滚）
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var pos = down.position
                            var moved = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                                val d = ch.positionChange()
                                if (d != Offset.Zero) {
                                    pos += d; ch.consume()
                                    if (!moved) { moved = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                    emit(pos.x, pos.y)
                                }
                            }
                            dragPoint = null; dragParams = null; dragStart = null
                        }
                    },
            ) {
                // 只留很淡的十字中线（没有网格）；竖线上下给轴标签让出位置
                val line = c.outline.copy(alpha = 0.22f)
                val labelGap = 20.dp
                Canvas(Modifier.fillMaxSize()) {
                    val gap = labelGap.toPx()
                    drawLine(line, Offset(size.width / 2, gap), Offset(size.width / 2, size.height - gap), strokeWidth = 1.dp.toPx())
                    drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
                }
                val lab = IrisType.micro.copy(fontSize = 11.sp, lineHeight = 13.sp)
                val labColor = c.textTertiary.copy(alpha = 0.7f)
                val edge = IrisDimens.space4 + IrisDimens.space2
                Text(I18n.s(R.string.b370_pad_strong), style = lab, color = labColor, modifier = Modifier.align(Alignment.TopCenter).padding(top = edge))
                Text(I18n.s(R.string.b370_pad_natural), style = lab, color = labColor, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = edge))
                Text(I18n.s(R.string.b370_pad_conservative), style = lab, color = labColor, modifier = Modifier.align(Alignment.CenterStart).padding(start = edge, bottom = IrisDimens.space16))
                Text(I18n.s(R.string.b370_pad_divergent), style = lab, color = labColor, modifier = Modifier.align(Alignment.CenterEnd).padding(end = edge, bottom = IrisDimens.space16))
                // 圆点：在板上 = 实心强调色；自定义 = 空心（只有一圈强调色）
                val dot = 22.dp
                val dotPx = with(density) { dot.toPx() }
                val (px, py) = SemanticPad.toPx(shown, wPx, hPx)
                Box(
                    Modifier
                        .offset { IntOffset((px - dotPx / 2).roundToInt(), (py - dotPx / 2).roundToInt()) }
                        .size(dot)
                        .shadow(if (custom) 0.dp else 4.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(if (custom) c.surface else c.accent),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        if (custom) drawCircle(c.accent, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                        else drawCircle(c.surface, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(3.dp.toPx()))
                    }
                }
            }
        }
        Spacer(Modifier.height(IrisDimens.space8))
        val moved = dragStart?.let { SemanticPad.movedRows(it, paramsNow) } ?: listOf(false, false)
        PadReadout(SemanticPad.readout(paramsNow, mask), moved, Modifier.widthIn(max = 420.dp).align(Alignment.CenterHorizontally))
    }
}

private fun readingName(k: SemanticPad.Key): String = when (k) {
    SemanticPad.Key.TEMP -> I18n.s(R.string.b370_pad_k_temp)
    SemanticPad.Key.TOP_P -> "Top-P"
    SemanticPad.Key.TOP_K -> "Top-K"
    SemanticPad.Key.MIN_P -> "Min-P"
    SemanticPad.Key.REPEAT -> I18n.s(R.string.b370_pad_k_repeat)
    SemanticPad.Key.LAST_N -> I18n.s(R.string.b370_pad_k_window)
    SemanticPad.Key.PRESENCE -> "Presence"
}

/**
 * 板下两行读数：每项「名字 数值」不拆开，项与项之间「 · 」；放不下按项换行（不截断）。
 * 行首小标签（发散度 / 防重复）更淡，整行一行放不下时省掉。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PadReadout(rows: List<List<SemanticPad.Reading>>, moved: List<Boolean>, modifier: Modifier = Modifier) {
    val c = Iris.colors
    val style = IrisType.caption.copy(fontSize = PAD_READOUT_SP, lineHeight = 18.sp)
    val measurer = rememberTextMeasurer()
    val tags = listOf(I18n.s(R.string.b370_pad_row_x), I18n.s(R.string.b370_pad_row_y))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxW = constraints.maxWidth
        Column {
            rows.forEachIndexed { i, items ->
                if (items.isEmpty()) return@forEachIndexed
                val active = moved.getOrElse(i) { false }
                val nameColor = if (active) c.text.copy(alpha = 0.82f) else c.textSecondary
                val plain = if (active) c.text else c.textSecondary
                val tag = tags[i]
                val line = tag + "  " + items.joinToString(" · ") { readingName(it.key) + " " + it.value }
                val fits = measurer.measure(line, style, maxLines = 1, softWrap = false, constraints = Constraints()).size.width <= maxW
                FlowRow(horizontalArrangement = Arrangement.Start) {
                    if (fits) Text(tag + "  ", style = style, color = c.textTertiary.copy(alpha = 0.75f), maxLines = 1, softWrap = false)
                    items.forEachIndexed { j, r ->
                        Row {
                            if (j > 0) Text(" · ", style = style, color = c.textTertiary, maxLines = 1, softWrap = false)
                            Text(readingName(r.key) + " ", style = style, color = nameColor, maxLines = 1, softWrap = false)
                            Text(r.value, style = style, color = if (r.changed) c.accent else plain, maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (i == 0 && rows.getOrNull(1)?.isNotEmpty() == true) Spacer(Modifier.height(IrisDimens.space2))
            }
        }
    }
}
