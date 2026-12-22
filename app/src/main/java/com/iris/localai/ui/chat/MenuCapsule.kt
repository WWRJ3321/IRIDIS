package com.iris.localai.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.glassSurface
import com.iris.localai.ui.components.largeSurface
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.components.pressTint
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.feedback.rememberIrisFeedback
import com.iris.localai.ui.components.GlassTokens
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.AccentFill
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisElevation
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt

/**
 * 3.5.2（I-048）：☰ 下拉胶囊的界面状态。[open] = 胶囊在；[holding] = 手指还按在 ☰ 上（按住下拖模式）；
 * [hovered] = 手指正停在哪一行（-1 = 没有）。各行的根坐标边界由胶囊自己登记，按钮的手势读它判断高亮。
 */
internal class MenuCapsuleState {
    var open by mutableStateOf(false)
    var holding by mutableStateOf(false)
    var hovered by mutableIntStateOf(-1)
    var everHovered = false
    /** ☰ 按钮在根坐标里的位置（胶囊从这里掉下来）。 */
    var anchor by mutableStateOf(Rect.Zero)
    /** 竖条内容实测高度（像素）；展开动画按常量算出的最终高度插值，实测更高时取实测。 */
    var contentH by mutableIntStateOf(0)
    /** 1dp 的像素数（按钮手势里登记，胶囊还没组合时也能算最终布局）。 */
    internal var dp = 0f
    /** 竖条左边最小值（浮层根左边 + 半个页边距，浮层登记）。 */
    internal var minLeft = 0f
    var entries: List<MenuCapsule.Entry> = emptyList()

    /** 4.0.0 Beta4 第 6 包：竖条展开完成后的左边 / 顶边（根坐标），由常量现算，不等动画、不等测量。 */
    fun finalLeft(): Float = (anchor.center.x - MenuCapsule.WIDTH_DP * dp / 2f).coerceAtLeast(minLeft)
    fun finalTop(): Float = anchor.bottom + MenuCapsule.GAP_DP * dp

    fun openHolding() { open = true; holding = true; hovered = -1; everHovered = false }
    fun close() { open = false; holding = false; hovered = -1; everHovered = false }

    /** 手指（根坐标）移到这里：返回新的高亮行（变了才变）。 */
    fun hover(p: Offset): Int {
        // 4.0.0 Beta4 第 6 包：按最终行布局命中（展开途中就能滑选），左右各放宽 16dp
        val h = MenuCapsule.hitLayout(p.x, p.y, finalLeft(), finalTop(), dp, entries)
        if (h >= 0) everHovered = true
        hovered = h
        return h
    }
}

/**
 * ☰ 按钮（外观同 [com.iris.localai.ui.components.FloatingIconButton]）：点一下 = [onTap]（开侧边栏）；
 * 长按、或按住往下拖超过 touchSlop = 掉出胶囊（震一下），手指不松继续往下滑，滑过哪项高亮（轻震）、松手执行。
 */
@Composable
internal fun MenuCapsuleButton(
    state: MenuCapsuleState,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onTap: () -> Unit,
    onPick: (MenuCapsule.Entry) -> Unit,
) {
    val c = Iris.colors
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberIrisFeedback()
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tap by rememberUpdatedState(onTap)
    val pick by rememberUpdatedState(onPick)
    val longLabel = I18n.s(R.string.cap352_title)
    Box(
        modifier
            .size(size)
            .onGloballyPositioned { coords[0] = it; state.anchor = it.boundsInRoot() }
            .pressScale(interaction, GlassTokens.PRESS_SCALE)
            .glassSurface(CircleShape)
            .pressTint(interaction, CircleShape)
            .semantics {
                role = Role.Button
                onClick(label = contentDescription) { tap(); true }
                onLongClick(label = longLabel) { state.open = true; state.holding = false; true }
            }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                // 4.0.0 Beta4 第 6 包：按住 250ms 就开（原系统长按超时）；往下拖半个 touchSlop 就拉出
                val lpt = MenuCapsule.LONG_PRESS_MS
                val dragSlop = MenuCapsule.dragSlop(slop)
                state.dp = 1.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val p = PressInteraction.Press(down.position)
                    interaction.tryEmit(p)
                    // 0 = 点按，1 = 放弃，2 = 往下拖出胶囊；null = 长按到时
                    val early = withTimeoutOrNull(lpt) {
                        var r = -1
                        while (r < 0) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            r = when {
                                ch == null -> 1
                                !ch.pressed -> { ch.consume(); 0 }
                                else -> {
                                    val d = ch.position - down.position
                                    when {
                                        MenuCapsule.opensByDrag(d.x, d.y, dragSlop) -> { ch.consume(); 2 }
                                        MenuCapsule.opensHistory(d.x, d.y, slop) -> { ch.consume(); 3 }
                                        MenuCapsule.abandons(d.x, d.y, slop) -> 1
                                        else -> -1
                                    }
                                }
                            }
                        }
                        r
                    }
                    when (early) {
                        0 -> { interaction.tryEmit(PressInteraction.Release(p)); tap(); return@awaitEachGesture }
                        1 -> { interaction.tryEmit(PressInteraction.Cancel(p)); return@awaitEachGesture }
                        // 3.5.7：往右拖 = 开聊天记录（同点一下）
                        3 -> { interaction.tryEmit(PressInteraction.Cancel(p)); haptic.perform(FeedbackEvent.TICK); tap(); return@awaitEachGesture }
                    }
                    interaction.tryEmit(PressInteraction.Cancel(p))
                    haptic.perform(FeedbackEvent.LONG_PRESS)
                    state.openHolding()
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            val cd = coords[0]
                            if (cd != null && cd.isAttached) {
                                val before = state.hovered
                                val now = state.hover(cd.localToRoot(ch.position))
                                if (now != before && now >= 0) haptic.perform(FeedbackEvent.TICK)
                            }
                            if (!ch.pressed) {
                                val h = state.hovered
                                when (MenuCapsule.onRelease(h, state.everHovered)) {
                                    MenuCapsule.Release.EXECUTE -> { val e = state.entries.getOrNull(h); state.close(); if (e != null) pick(e) }
                                    MenuCapsule.Release.CLOSE -> state.close()
                                    MenuCapsule.Release.STAY_OPEN -> { state.holding = false; state.hovered = -1 }
                                }
                                break
                            }
                        }
                    } finally {
                        // 手势被系统取消：留在点选模式
                        if (state.holding) { state.holding = false; state.hovered = -1 }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Menu, contentDescription, tint = c.text, modifier = Modifier.size(iconSize))
    }
}

/**
 * 胶囊浮层（根 Box 覆盖层，盖住整个对话页）：背后轻压暗、点外面收起；胶囊从 ☰ 下方弹性展开（关动画时直接出现）。
 * 颜色跟当前日夜 / 风格 / 配色：底 = 侧栏便当格卡片色，高亮 = 当前主题主色（[AccentFill]，白字够清楚）。
 */
@Composable
internal fun MenuCapsuleOverlay(
    state: MenuCapsuleState,
    entries: List<MenuCapsule.Entry>,
    incognito: Boolean,
    onPick: (MenuCapsule.Entry) -> Unit,
) {
    state.entries = entries
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    val bento = bentoColors()
    val accent = Color(AccentFill.onWhite(bento.accent.toArgb().toLong() and 0xFFFFFFFFL))
    val p = remember { Animatable(0f) }
    LaunchedEffect(state.open, reduce) {
        val target = if (state.open) 1f else 0f
        // 4.0.0 Beta4 第 6 包（RJ「动画怪」）：不再弹性回弹；展开 180ms 减速、收起 120ms 加速，尺寸不超过终点
        if (reduce) p.snapTo(target)
        else p.animateTo(
            target,
            if (state.open) tween(MenuCapsule.OPEN_MS, easing = Easing { MenuCapsule.openEase(it) })
            else tween(MenuCapsule.CLOSE_MS, easing = Easing { MenuCapsule.closeEase(it) }),
        )
    }
    androidx.activity.compose.BackHandler(enabled = state.open) { state.close() }
    // 3.6.7（审查 14：展开动画每帧重组 + 重测量）：组合里只看「显不显示」，动画值只在布局 / 绘制阶段读
    val visible by remember(state) { androidx.compose.runtime.derivedStateOf { state.open || p.value > 0f } }
    if (!visible) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widthPx = with(density) { MenuCapsule.WIDTH_DP.dp.toPx() }
    val marginPx = with(density) { IrisDimens.screenMargin.toPx() }
    state.dp = density.density
    val fullHPx = with(density) { MenuCapsule.contentHeightDp(entries).dp.toPx() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        // 背后轻压暗 + 点外面收起（只在打开时接触摸）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = p.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (c.isDark) MenuCapsule.DIM_DARK else MenuCapsule.DIM_LIGHT))
                .then(
                    if (state.open && !state.holding) Modifier.pointerInput(Unit) {
                        awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume(); state.close() }
                    } else Modifier,
                ),
        )
        // 3.5.5：窄条对准 ☰ 正下方（居中）；4.0.0 Beta4 第 6 包：和手势命中共用同一套最终位置
        state.minLeft = origin.x + marginPx * 0.5f
        val leftRoot = state.finalLeft()
        val topRoot = state.finalTop()
        // 3.6.3（RJ 12-14「应该像模型那些胶囊一样延展出来，而不是凭空出现」）：
        // 不再整块缩放淡入，而是从 ☰ 按钮本身「长」出来——位置、宽高、圆角都从按钮插值到竖条，内容裁在里面（4.0.0 Beta4 第 6 包起不再渐显，见下）。
        val radiusFull = with(density) { MenuCapsule.RADIUS_DP.dp.toPx() }
        // 位置、宽高、圆角都按当前动画值现算（只在 offset / layout / 画外框时读，不触发重组）
        fun geom(): CapsuleGeom {
            val v = p.value
            val lin = v.coerceIn(0f, 1f)
            val an = state.anchor
            // 最终高度由常量算（第一帧就对，不再先按按钮 ×4 猜）
            val fullH = maxOf(fullHPx, state.contentH.toFloat())
            val btnR = minOf(an.width, an.height) / 2f
            return CapsuleGeom(
                left = an.left + (leftRoot - an.left) * lin,
                top = an.top + (topRoot - an.top) * lin,
                w = (an.width + (widthPx - an.width) * v).coerceAtLeast(1f),
                h = (an.height + (fullH - an.height) * v).coerceAtLeast(1f),
                radius = btnR + (radiusFull - btnR) * lin,
            )
        }
        val shape = remember(state, leftRoot, topRoot, widthPx, radiusFull) { CapsuleShape { geom().radius } }
        Box(
            Modifier
                .offset { val g = geom(); IntOffset((g.left - origin.x).toInt(), (g.top - origin.y).toInt()) }
                .layout { m, _ ->
                    val g = geom()
                    val w = kotlin.math.ceil(g.w).toInt().coerceAtLeast(1); val h = kotlin.math.ceil(g.h).toInt().coerceAtLeast(1)
                    val pl = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                    layout(w, h) { pl.place(0, 0) }
                }
                .largeSurface(shape, IrisElevation.menu)
                .background(bento.card, shape)
                .clip(shape),
        ) {
        // 4.0.0 Beta4 第 6 包（RJ「动画怪、先出一块白」）：图标一开始就在、不再后 70% 才淡入；
        // 内容钉在最终位置不动，外框长大时像帘子一样从上往下把它露出来（外框 clip 负责裁）。
        Column(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset { val g = geom(); IntOffset((leftRoot - g.left).roundToInt(), (topRoot - g.top).roundToInt()) }
                .width(MenuCapsule.WIDTH_DP.dp)
                .onSizeChanged { state.contentH = it.height }
                .padding(MenuCapsule.PAD_DP.dp),
        ) {
            entries.forEachIndexed { i, e ->
                if (MenuCapsule.dividerBefore(entries, i)) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = MenuCapsule.DIVIDER_PAD_DP.dp).height(MenuCapsule.DIVIDER_LINE_DP.dp).background(c.outline.copy(alpha = 0.5f)))
                }
                CapsuleRow(
                    e, incognito, highlighted = state.hovered == i, accent = accent,
                    modifier = Modifier,
                    onClick = { if (state.open && !state.holding && e.enabled) { state.close(); onPick(e) } },
                )
            }
        }
        }
    }
}

/** 3.6.7：胶囊这一帧的几何（根坐标、像素）。 */
private class CapsuleGeom(val left: Float, val top: Float, val w: Float, val h: Float, val radius: Float)

/** 3.6.7：圆角跟着展开动画变的外框；圆角在画外框时现取（尺寸每帧在变，外框随之重算），不用每帧新建 Shape。 */
private class CapsuleShape(private val radius: () -> Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val r = radius().coerceIn(0f, minOf(size.width, size.height) / 2f)
        return androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r, r)))
    }
}

@Composable
private fun CapsuleRow(
    e: MenuCapsule.Entry,
    incognito: Boolean,
    highlighted: Boolean,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = Iris.colors
    val (icon, label) = when (e.kind) {
        MenuCapsule.Kind.INCOGNITO -> Icons.Outlined.VisibilityOff to I18n.s(if (incognito) R.string.cap352_incog_off else R.string.cap352_incog_on)
        MenuCapsule.Kind.EXPORT -> Icons.Outlined.IosShare to I18n.s(R.string.cap352_export)
        MenuCapsule.Kind.CHAT_FILES -> Icons.Outlined.AttachFile to I18n.s(R.string.b370_files_entry)
        MenuCapsule.Kind.RENAME -> Icons.Outlined.DriveFileRenameOutline to I18n.s(R.string.cap352_rename)
        MenuCapsule.Kind.DELETE -> Icons.Outlined.DeleteOutline to I18n.s(R.string.cap352_delete)
        // 3.5.7：工具图标 / 名称与侧栏便当格同一套（IrisIcons + DrawerNavText），风格一致
        MenuCapsule.Kind.IMAGE_GEN -> com.iris.localai.ui.icons.IrisIcons.Image to DrawerNavText.IMAGEGEN
        MenuCapsule.Kind.TOOLBOX -> com.iris.localai.ui.icons.IrisIcons.Tool to DrawerNavText.TOOLBOX
        MenuCapsule.Kind.FILES -> com.iris.localai.ui.icons.IrisIcons.Folder to DrawerNavText.FILES
        MenuCapsule.Kind.SETTINGS -> com.iris.localai.ui.icons.IrisIcons.Settings to DrawerNavText.SETTINGS
    }
    val base = when {
        !e.enabled -> c.textTertiary.copy(alpha = 0.5f)
        e.kind == MenuCapsule.Kind.DELETE -> c.danger
        e.kind == MenuCapsule.Kind.INCOGNITO && incognito -> accent
        else -> c.text
    }
    val fg = if (highlighted) Color.White else base
    Row(
        modifier
            .fillMaxWidth()
            .height(MenuCapsule.ROW_DP.dp)
            .clip(RoundedCornerShape((MenuCapsule.ROW_DP / 2).dp))
            .background(if (highlighted) (if (e.kind == MenuCapsule.Kind.DELETE) c.danger else accent) else Color.Transparent)
            .clickable(enabled = e.enabled, onClick = onClick)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        // 3.5.5（RJ）：只留图标，一条窄条
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
    }
}

/**
 * 无痕模式时顶栏下方的标识。4.0.0 Beta4 第 6 包（RJ「太显眼、盖住消息」）：从实心强调色大胶囊
 * 「无痕模式 · 不保存记录」改成一枚安静的半透明玻璃小胶囊：灰色 14dp 图标 +「无痕」，高约 22dp；
 * 完整说明留给读屏（contentDescription）。点一下仍关闭无痕（同样的确认逻辑）。
 */
@Composable
internal fun IncognitoBadge(modifier: Modifier = Modifier, onClose: () -> Unit) {
    val c = Iris.colors
    val full = I18n.s(R.string.cap352_badge)
    Row(
        modifier
            .height(IncognitoBadgeSpec.HEIGHT_DP.dp)
            .glassSurface(CircleShape, elevation = 0.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = I18n.s(R.string.cap352_incog_off), role = Role.Button, onClick = onClose)
            .semantics { contentDescription = full }
            .padding(horizontal = IncognitoBadgeSpec.PAD_H_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.VisibilityOff, null, tint = c.textSecondary, modifier = Modifier.size(IncognitoBadgeSpec.ICON_DP.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            I18n.s(R.string.b408_incog_short), style = IrisType.micro, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
