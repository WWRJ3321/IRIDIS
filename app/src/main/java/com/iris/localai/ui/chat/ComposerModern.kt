package com.iris.localai.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.iris.localai.R
import com.iris.localai.I18n
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.motion.motionSpec

/**
 * 3.6.5（RJ 12-15 选方案 E）：新输入框。文字区在上、工具一排在下：
 * ＋（附件抽屉）· 细分隔 · 智能体 / 思考 / 技能（平时只有线条图标，开着时展开成主色小胶囊，名字用点阵字写出）· 右边语音 / 发送。
 * 纯函数部分单测覆盖；外观 ›「经典输入框」可换回旧样子。
 */
object ComposerModernStyle {
    const val ROW_H_DP = 40
    const val ICON_DP = 22
    const val CHIP_ICON_DP = 18
    /** 点阵字：每个「像素」的边长和点的直径（dp）。 */
    const val DOT_CELL_DP = 1.6f
    const val DOT_DP = 1.25f
    /** 点阵字取样高度（像素行数），中文 11–12 行刚好认得出。 */
    const val DOT_ROWS = 12
    const val ON_BG_ALPHA = 0.16f
    const val ON_EDGE_ALPHA = 0.42f

    /** 工具行要放哪些按钮：按自定布局的顺序取智能体 / 技能 / 思考，语音单独放右边，其它不要。 */
    fun tools(layout: com.iris.localai.data.HomeLayout): List<com.iris.localai.data.HomeItem> {
        val order = listOf(com.iris.localai.data.HomeLayout.Row.UPPER, com.iris.localai.data.HomeLayout.Row.LOWER)
            .flatMap { layout.start(it) + layout.end(it) }
        val want = setOf(com.iris.localai.data.HomeItem.AGENT, com.iris.localai.data.HomeItem.THINK, com.iris.localai.data.HomeItem.SKILLS)
        val picked = order.filter { it in want }
        return picked + (listOf(com.iris.localai.data.HomeItem.AGENT, com.iris.localai.data.HomeItem.THINK, com.iris.localai.data.HomeItem.SKILLS) - picked.toSet())
    }

    /** 文字转点阵（行 × 列，true = 亮）。[sample] 由调用方给出灰度取样（安卓上用 Bitmap，单测里用假数据）。 */
    fun mask(w: Int, h: Int, sample: (x: Int, y: Int) -> Int, threshold: Int = 96): List<BooleanArray> =
        List(h) { y -> BooleanArray(w) { x -> sample(x, y) >= threshold } }
}

/** 点阵小字：文字先按 [ComposerModernStyle.DOT_ROWS] 行高画进小位图，再一格一个圆点画出来。 */
@Composable
internal fun DotText(text: String, color: Color, modifier: Modifier = Modifier) {
    val rows = ComposerModernStyle.DOT_ROWS
    val mask = remember(text) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = rows.toFloat(); this.color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val w = kotlin.math.ceil(paint.measureText(text)).toInt().coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(w, rows, android.graphics.Bitmap.Config.ALPHA_8)
        android.graphics.Canvas(bmp).drawText(text, 0f, rows - paint.descent() * 0.6f, paint)
        val m = ComposerModernStyle.mask(w, rows, { x, y -> android.graphics.Color.alpha(bmp.getPixel(x, y)) })
        bmp.recycle()
        m
    }
    val cols = mask.firstOrNull()?.size ?: 0
    val d = LocalDensity.current
    val cell = ComposerModernStyle.DOT_CELL_DP.dp
    Canvas(
        modifier
            .width(cell * cols)
            .height(cell * rows)
            .semantics { contentDescription = text },
    ) {
        val c = with(d) { cell.toPx() }
        val r = with(d) { ComposerModernStyle.DOT_DP.dp.toPx() } / 2f
        for (y in mask.indices) {
            val row = mask[y]
            for (x in row.indices) if (row[x]) drawCircle(color, r, Offset(x * c + c / 2f, y * c + c / 2f))
        }
    }
}

/**
 * 工具行里的一个模式按钮。关着：只有线条图标；开着：主色淡底胶囊 + 图标 + 点阵名字。
 * [enabled] = false 时变灰，点了走 [onDisabledClick]（比如模型不会思考）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModeChip(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    toggle: Boolean = true,
    onDisabledClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val c = Iris.colors
    val shown = on && enabled
    val tint by animateColorAsState(
        when { !enabled -> c.textTertiary; shown -> c.accent; else -> c.textSecondary },
        motionSpec(IrisMotion.Color), label = "modeTint",
    )
    val bg by animateColorAsState(if (shown) c.accent.copy(alpha = ComposerModernStyle.ON_BG_ALPHA) else Color.Transparent, motionSpec(IrisMotion.Color), label = "modeBg")
    val edge by animateColorAsState(if (shown) c.accent.copy(alpha = ComposerModernStyle.ON_EDGE_ALPHA) else Color.Transparent, motionSpec(IrisMotion.Color), label = "modeEdge")
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        modifier
            .height(ComposerModernStyle.ROW_H_DP.dp)
            .widthIn(min = ComposerModernStyle.ROW_H_DP.dp)
            .pressScale(interaction, 0.94f)
            .clip(IrisRadius.pillShape)
            .background(bg)
            .border(1.dp, edge, IrisRadius.pillShape)
            .semantics {
                contentDescription = label
                if (toggle) {
                    role = Role.Switch
                    stateDescription = if (shown) I18n.s(R.string.chat_9db7a8) else if (enabled) I18n.s(R.string.chat_9c5850) else I18n.s(R.string.chat_d1e4a7)
                } else role = Role.Button
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled || onDisabledClick != null,
                onLongClick = onLongClick?.let { l -> { if (enabled) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); l() } else onDisabledClick?.invoke() } },
                onClick = { if (enabled) onClick() else onDisabledClick?.invoke() },
            )
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size((if (shown) ComposerModernStyle.CHIP_ICON_DP else ComposerModernStyle.ICON_DP).dp))
        AnimatedVisibility(
            visible = shown,
            enter = expandHorizontally(IrisMotion.Snappy.size(), expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(IrisMotion.Snappy.size(), shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(6.dp))
                DotText(label, c.accent)
                Spacer(Modifier.width(2.dp))
            }
        }
    }
}

/** 思考：点 = 开关，长按 = 低 / 中 / 高。 */
@Composable
internal fun ThinkModeChip(
    label: String,
    thinking: Boolean,
    level: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    onDisabledClick: () -> Unit,
    onPick: (Int) -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        ModeChip(icon, label, thinking, onClick, enabled = enabled, onDisabledClick = onDisabledClick, onLongClick = { menu = true })
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val cur = ThinkLevelBar.current(thinking, level)
            ThinkLevelBar.labels().forEachIndexed { i, name ->
                val lv = i + 1
                DropdownMenuItem(
                    text = { Text(name, style = IrisType.body, color = if (lv == cur) Iris.colors.accent else Iris.colors.text) },
                    onClick = { menu = false; onPick(lv) },
                )
            }
        }
    }
}

/** ＋：打开附件抽屉（拍照 / 相册 / 文件）。 */
@Composable
internal fun AttachPlus(onClick: () -> Unit, modifier: Modifier = Modifier) =
    ModeChip(com.iris.localai.ui.icons.IrisIcons.Plus, ComposerText.ATTACH, on = false, onClick = onClick, toggle = false, modifier = modifier)

/** ＋ 和模式按钮之间的细分隔。 */
@Composable
internal fun ToolDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(18.dp).background(Iris.colors.outline.copy(alpha = 0.6f)))
}
