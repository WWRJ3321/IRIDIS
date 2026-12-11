package com.iris.localai.ui.chat

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.iris.localai.ui.splash.IridisBrand
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.SoftNeutral

/**
 * 3.5.1 侧边栏「便当格」（Bento Grid，RJ 12-10 草图 + 12-09 参考图）：浅灰底、白色圆角格子、无描边、极淡阴影，
 * 每格只讲一件事。从上到下：
 *  1. 左「监控」卡（本应用 CPU、内存、模型 / 生成 / API 状态；略宽）+ 右卡（上「搜索对话」、下「新对话」两条）——3.5.1 第 2 包左右互换；
 *     原「我」格（上下文 · 记忆 · 知识库）入口在「设置 › 上下文 · 记忆 · 知识库」；
 *  2. 大卡：聊天记录（点开 / 长按多选 / 拖动排序 / 分享 / 重命名 / 置顶 / 删除 / 回收站，行为与 3.5.0 一致）；
 *  3. 底卡：横排 4 个工具方块（生图、工具箱、文件、设置）；多选时同一位置换成 置顶 / 分享 / 重命名 / 删除。
 * 「本地 API」从侧栏移到「设置 › 本地 API」（设置页一直有这一项，带运行状态）；API 运行时「设置」方块带绿点。
 * 强调色只用在「监控」格和「新对话」的小图标上，一律纯色（3.5.1 第 2 包 RJ：渐变显塑料）：默认配色浅色 #5B6FF5、夜间同色系 #4C5FE6（白字 5.1:1）。
 * 颜色跟主题走：默认配色（中性灰底）浅色用 #F4F4F5 底 + 白卡；夜间用当前风格的深色底 + 深灰卡；
 * 樱花 / 薄荷等带色配色沿用该配色自己的底色和卡片色，强调色用该配色自己的强调色（纯色）。
 * 纯常量与纯函数放这里（单测直接测，不依赖 Compose 运行环境）。
 */
internal object DrawerBento {
    /** 外卡圆角（dp）。 */
    const val OUTER_RADIUS_DP = 24
    /** 外卡内边距（dp）；内部条 / 方块圆角 = 外圆角 − 内边距，保持同心。 */
    const val INNER_PAD_DP = 8
    val INNER_RADIUS_DP: Int get() = concentric(OUTER_RADIUS_DP, INNER_PAD_DP)
    /** 格子之间、格子到抽屉边缘的间距（dp）。 */
    const val GAP_DP = 12
    /** 左上卡里两条的高度与间距（dp）。 */
    const val BAR_HEIGHT_DP = 44
    const val BAR_GAP_DP = 6
    /** 第一行高度 = 两条 + 间距 + 上下内边距。 */
    val TOP_ROW_DP: Int get() = INNER_PAD_DP * 2 + BAR_HEIGHT_DP * 2 + BAR_GAP_DP
    /** 第一行两张卡的宽度比例：监控卡略宽（3.5.1 第 2 包 RJ「稍微放大」）。 */
    const val MONITOR_WEIGHT = 1.15f
    const val SEARCH_WEIGHT = 1f
    /** 第一行从左到右。 */
    enum class TopCard { MONITOR, SEARCH }
    val TOP_ORDER: List<TopCard> get() = listOf(TopCard.MONITOR, TopCard.SEARCH)
    fun weight(t: TopCard): Float = if (t == TopCard.MONITOR) MONITOR_WEIGHT else SEARCH_WEIGHT
    /** 304 dp 抽屉里某张卡的宽度（dp，单测 / 示意用）。 */
    fun topWidthDp(t: TopCard, drawerDp: Int = 304): Float =
        (drawerDp - 3 * GAP_DP) * weight(t) / (MONITOR_WEIGHT + SEARCH_WEIGHT)
    /** 聊天记录卡标题行高度（dp）；多选栏叠在同一位置，进出多选不跳。 */
    const val HISTORY_HEADER_DP = 44
    /** 工具方块个数。 */
    const val TOOL_COUNT = 4

    /** 默认配色浅色底 #F4F4F5、白卡。 */
    const val PAGE_LIGHT = 0xFFF4F4F5L
    const val CARD_LIGHT = 0xFFFFFFFFL
    /** 极淡阴影（只在浅色）。 */
    const val SHADOW_DP = 10
    const val SHADOW_ALPHA = 0.05f

    /** 品牌主色（纯色）；夜间用同色系加深一档，白字对比度 ≥ 4.5。 */
    const val ACCENT_LIGHT = IridisBrand.MARK
    const val ACCENT_DARK = 0xFF4C5FE6L

    fun concentric(outer: Int, pad: Int): Int = (outer - pad).coerceAtLeast(0)

    /** 抽屉底色：默认配色（中性）浅色 → #F4F4F5；其余（夜间、带色配色）→ 主题自己的页面底色。 */
    fun pageArgb(dark: Boolean, themeBackground: Long): Long =
        if (!dark && SoftNeutral.isNeutral(themeBackground)) PAGE_LIGHT else (themeBackground or 0xFF000000L)

    /** 格子底色：默认配色浅色白卡；其余用主题卡片色（不透明）。 */
    fun cardArgb(dark: Boolean, themeBackground: Long, themeSurface: Long): Long =
        if (!dark && SoftNeutral.isNeutral(themeBackground)) CARD_LIGHT else (themeSurface or 0xFF000000L)

    /** 默认配色的强调色（浅 / 深两档 HyperBlue）；简约风格会把带色配色的底色也换成中性灰，所以按强调色认默认配色。 */
    val DEFAULT_ACCENTS = setOf(0xFF0D84FFL, 0xFF3482FFL)
    /** 强调纯色：默认配色用品牌主色（夜间同色系加深）；樱花等带色配色用它自己的强调色。不再用渐变。 */
    fun accentSolid(accent: Long, dark: Boolean): Long =
        if ((accent or 0xFF000000L) in DEFAULT_ACCENTS) (if (dark) ACCENT_DARK else ACCENT_LIGHT)
        else (accent or 0xFF000000L)

    /** WCAG 对比度（单测查白字）。 */
    fun contrast(a: Long, b: Long): Double {
        fun lum(c: Long): Double {
            fun ch(s: Int): Double { val v = ((c shr s) and 0xFF) / 255.0; return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
        }
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    fun mixWhite(argb: Long, t: Float): Long {
        fun ch(s: Int) = ((argb shr s) and 0xFF).toFloat()
        fun m(v: Float) = (v + (255f - v) * t).toInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (m(ch(16)) shl 16) or (m(ch(8)) shl 8) or m(ch(0))
    }

    /** 底卡 4 个工具（按重要度从左到右）。 */
    enum class Tool { IMAGEGEN, TOOLBOX, FILES, SETTINGS }
    val TOOLS: List<Tool> get() = Tool.entries

    /** 方块 → 回调。API 运行状态挂在「设置」方块上（本地 API 在设置里）。 */
    fun action(t: Tool, onImageGen: () -> Unit, onToolbox: () -> Unit, onFiles: () -> Unit, onSettings: () -> Unit): () -> Unit =
        when (t) { Tool.IMAGEGEN -> onImageGen; Tool.TOOLBOX -> onToolbox; Tool.FILES -> onFiles; Tool.SETTINGS -> onSettings }
    fun badge(t: Tool, apiRunning: Boolean): Boolean = t == Tool.SETTINGS && apiRunning

    /** 多选时底卡的 4 个操作（同一位置替换工具方块）。 */
    enum class Select { PIN, SHARE, RENAME, DELETE }
    val SELECTS: List<Select> get() = Select.entries
    /** 重命名只对单选可用，其余至少选一条。 */
    fun enabled(a: Select, count: Int): Boolean = if (a == Select.RENAME) count == 1 else count > 0
}

/** 当前主题下的便当格颜色。 */
@Immutable
internal class BentoColors(val page: Color, val card: Color, val tile: Color, val accent: Color, val shadow: Boolean)

@Composable
internal fun bentoColors(): BentoColors {
    val c = Iris.colors
    val bg = c.background.copy(alpha = 1f).toArgb().toLong() and 0xFFFFFFFFL
    val sf = c.surface.copy(alpha = 1f).toArgb().toLong() and 0xFFFFFFFFL
    val ac = c.accent.toArgb().toLong() and 0xFFFFFFFFL
    return remember(c) {
        val dark = c.isDark
        val page = Color(DrawerBento.pageArgb(dark, bg))
        BentoColors(
            page = page,
            card = Color(DrawerBento.cardArgb(dark, bg, sf)),
            // 内部条 / 方块：浅色同底色灰；夜间与带色配色用主题的次级底色（不透明）
            tile = if (!dark && SoftNeutral.isNeutral(bg)) page else c.surfaceVariant.copy(alpha = 1f),
            accent = Color(DrawerBento.accentSolid(ac, dark)),
            shadow = !dark,
        )
    }
}

internal val BentoOuterShape = RoundedCornerShape(DrawerBento.OUTER_RADIUS_DP.dp)
internal val BentoInnerShape = RoundedCornerShape(DrawerBento.INNER_RADIUS_DP.dp)

/** 一格：圆角、无描边、浅色下极淡阴影。 */
internal fun Modifier.bentoCard(b: BentoColors, fill: Color? = null): Modifier {
    val sc = Color.Black.copy(alpha = DrawerBento.SHADOW_ALPHA)
    return (if (b.shadow) shadow(DrawerBento.SHADOW_DP.dp, BentoOuterShape, clip = false, ambientColor = sc, spotColor = sc) else this)
        .clip(BentoOuterShape)
        .then(if (fill != null) Modifier.background(fill) else Modifier.background(b.card))
}

/**
 * 3.3.6b 的点按判定，抽成修饰符给便当格里所有可点的格子 / 条 / 方块用：抽屉开合动画没停稳时，
 * 它的拖动手势会抢走普通 clickable 的点击，这里在 Initial 阶段只看不消费，自己判定点按（[DrawerNavTap]）。
 */
internal fun Modifier.drawerTap(
    interaction: MutableInteractionSource,
    label: String,
    enabled: Boolean = true,
    state: String? = null,
    onClick: () -> Unit,
): Modifier = this
    .then(if (!enabled) Modifier else Modifier.pointerInput(interaction) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val press = PressInteraction.Press(down.position)
            interaction.tryEmit(press)
            val slop = viewConfiguration.touchSlop
            var tapped = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                val moved = (ch.position - down.position).getDistance()
                val inBounds = ch.position.x >= 0f && ch.position.y >= 0f && ch.position.x <= size.width && ch.position.y <= size.height
                if (!ch.pressed) { tapped = DrawerNavTap.isTap(moved, slop, released = true, inBounds = inBounds); break }
                if (moved > slop || !inBounds) break
            }
            if (tapped) { interaction.tryEmit(PressInteraction.Release(press)); onClick() }
            else interaction.tryEmit(PressInteraction.Cancel(press))
        }
    })
    .semantics(mergeDescendants = true) {
        role = Role.Button
        if (enabled) onClick(label = label) { onClick(); true }
        if (state != null) stateDescription = state
    }

/** 按压水波纹（与 [drawerTap] 共享 interaction）。 */
@Composable
internal fun Modifier.drawerPress(interaction: MutableInteractionSource): Modifier =
    indication(interaction, LocalIndication.current)

/** 记住最新回调的 interaction + 点按（供 Composable 内用）。 */
@Composable
internal fun rememberTap(onClick: () -> Unit): Pair<MutableInteractionSource, () -> Unit> {
    val i = remember { MutableInteractionSource() }
    val latest by rememberUpdatedState(onClick)
    return i to { latest() }
}
