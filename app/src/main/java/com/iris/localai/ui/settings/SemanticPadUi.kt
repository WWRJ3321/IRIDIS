package com.iris.localai.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.SemanticPad
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 3.7.0 二维语义控制板（设置 › 生成，以及每个模型自己的参数页）：方形板上拖一个圆点，
 * 横轴 保守 ↔ 发散、竖轴 自然重复 ↔ 强防重复，一次改好下面列出的几项（映射见 [SemanticPad]）。
 * 点一下 = 圆点跳过去；双击 = 回中心（默认参数）。手动改过某一项 → 圆点变空心，角标显示「自定义」，再拖一下就回到板上。
 * 外观沿用设置卡片：surfaceVariant 底、细线十字、强调色圆点。
 */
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
    val shown = dragPoint ?: onBoard ?: SemanticPad.approx(params)
    val custom = dragPoint == null && onBoard == null
    fun f2(v: Float) = String.format(Locale.US, "%.2f", v)

    Column(modifier.fillMaxWidth().padding(IrisDimens.rowPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.s(R.string.b370_pad_title), style = IrisType.row, color = c.text, modifier = Modifier.weight(1f))
            Box(
                Modifier.clip(IrisRadius.pillShape)
                    .background(if (custom) c.surfaceVariant else c.accent.copy(alpha = 0.14f))
                    .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space4),
            ) {
                Text(
                    if (custom) I18n.s(R.string.b370_pad_custom) else I18n.s(R.string.b370_pad_badge, mask.count),
                    style = IrisType.labelSmall, color = if (custom) c.textSecondary else c.accent,
                )
            }
        }
        Spacer(Modifier.height(IrisDimens.space12))
        BoxWithConstraints(
            Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f).align(Alignment.CenterHorizontally)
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
                dragPoint = pt
                onChangeNow(p)
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(wPx, hPx) {
                        detectTapGestures(
                            onDoubleTap = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); dragPoint = null; onChangeNow(SemanticPad.CENTER) },
                            onTap = { o -> emit(o.x, o.y); dragPoint = null },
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
                            dragPoint = null
                        }
                    },
            ) {
                val line = c.outline.copy(alpha = 0.5f)
                Canvas(Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                    drawLine(line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = 1.dp.toPx())
                    drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
                    // 四分之一处淡虚线，方便估位置
                    for (f in listOf(0.25f, 0.75f)) {
                        drawLine(line.copy(alpha = 0.18f), Offset(size.width * f, 0f), Offset(size.width * f, size.height), strokeWidth = 1f, pathEffect = dash)
                        drawLine(line.copy(alpha = 0.18f), Offset(0f, size.height * f), Offset(size.width, size.height * f), strokeWidth = 1f, pathEffect = dash)
                    }
                }
                val lab = IrisType.labelSmall
                Text(I18n.s(R.string.b370_pad_strong), style = lab, color = c.textTertiary, modifier = Modifier.align(Alignment.TopCenter).padding(top = IrisDimens.space8))
                Text(I18n.s(R.string.b370_pad_natural), style = lab, color = c.textTertiary, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = IrisDimens.space8))
                Text(I18n.s(R.string.b370_pad_conservative), style = lab, color = c.textTertiary, modifier = Modifier.align(Alignment.CenterStart).padding(start = IrisDimens.space8, bottom = IrisDimens.space16 + IrisDimens.space4))
                Text(I18n.s(R.string.b370_pad_divergent), style = lab, color = c.textTertiary, modifier = Modifier.align(Alignment.CenterEnd).padding(end = IrisDimens.space8, bottom = IrisDimens.space16 + IrisDimens.space4))
                // 圆点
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
                        if (custom) drawCircle(c.accent, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
                        else drawCircle(c.surface, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(3.dp.toPx()))
                    }
                }
            }
        }
        Spacer(Modifier.height(IrisDimens.space12))
        Text(I18n.s(R.string.b370_pad_values), style = IrisType.label, color = c.textSecondary)
        Spacer(Modifier.height(IrisDimens.space8))
        val cells = buildList {
            add(I18n.s(R.string.settings_c9bf0b) to f2(params.temperature))
            add("Top-P" to f2(params.topP))
            add("Top-K" to (if (params.topK == 0) "—" else params.topK.toString()))
            if (mask.minP) add("Min-P" to f2(params.minP))
            if (mask.repeatPenalty) add(I18n.s(R.string.settings_43a45e) to f2(params.repeatPenalty))
            if (mask.repeatLastN) add(I18n.s(R.string.settings_e4596e) to params.repeatLastN.toString())
            if (mask.presence) add("Presence" to f2(params.presencePenalty))
        }
        cells.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = IrisDimens.space8), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                pair.forEach { (k, v) -> ValueCell(k, v, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(I18n.s(R.string.b370_pad_hint), style = IrisType.rowSummary, color = c.textTertiary)
    }
}

@Composable
private fun ValueCell(name: String, value: String, modifier: Modifier) {
    val c = Iris.colors
    Row(
        modifier.clip(IrisRadius.smallShape).background(c.surfaceVariant).padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = IrisType.secondary, color = c.textSecondary, maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, style = IrisType.secondary.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = c.text, maxLines = 1)
    }
}
