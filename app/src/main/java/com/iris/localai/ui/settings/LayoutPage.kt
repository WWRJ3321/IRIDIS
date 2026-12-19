package com.iris.localai.ui.settings

import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.animation.core.animateFloatAsState
import com.iris.localai.ui.theme.glyph
import com.iris.localai.ui.components.glassSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlin.math.roundToInt

/** 3.0.0：布局编辑页拖动收尾的纯逻辑（单测）。 */
object LayoutDrag {
    /** 拖动中显示预览；松手后到设置写回前显示 [pending]；否则显示已保存的。 */
    fun shown(preview: HomeLayout?, pending: HomeLayout?, saved: HomeLayout): HomeLayout = preview ?: pending ?: saved
    /** 设置已写回到和 [pending] 一样。 */
    fun settled(pending: HomeLayout, saved: HomeLayout): Boolean = pending.encode() == saved.encode()
}

/** 3.0.0 Beta6 设置 › 主页布局：拖动按钮换格子。 */
object LayoutText {
    fun label(i: HomeItem): String = I18n.s(when (i) {
        HomeItem.MENU -> R.string.b6_item_menu
        HomeItem.MODEL -> R.string.b6_item_model
        HomeItem.CHARACTER -> R.string.b6_item_character
        HomeItem.NEW_CHAT -> R.string.b6_item_new
        HomeItem.AUTO_SPEAK -> R.string.autospeak_label
        HomeItem.AGENT -> R.string.b6_item_agent
        HomeItem.SKILLS -> R.string.b6_item_skills
        HomeItem.ATTACH -> R.string.b6_item_attach
        HomeItem.THINK -> R.string.b6_item_think
        HomeItem.SPEED -> R.string.b6_item_speed
        HomeItem.VOICE -> R.string.b6_item_voice
    })

    fun icon(i: HomeItem): ImageVector = when (i) {
        HomeItem.MENU -> Icons.Outlined.Menu
        HomeItem.MODEL -> IrisIcons.Cube
        HomeItem.CHARACTER -> IrisIcons.Person
        HomeItem.NEW_CHAT -> Icons.Outlined.EditNote
        HomeItem.AUTO_SPEAK -> IrisIcons.Speaker
        HomeItem.AGENT -> IrisIcons.Agent
        HomeItem.SKILLS -> IrisIcons.Skill
        HomeItem.ATTACH -> IrisIcons.Plus
        HomeItem.THINK -> IrisIcons.Think
        HomeItem.SPEED -> Icons.Rounded.Bolt
        HomeItem.VOICE -> IrisIcons.Voice
    }
}


/**
 * 3.0.0 Beta6 r2：编辑区就是一张缩小的主页——顶栏、聊天区、输入框，按钮长得和主页一样，
 * 左边一串靠左、右边一串靠右，没有空格子。拖动时其余按钮实时让位，松手即保存。
 * 手势挂在整个编辑区上（不挂在按钮上），按钮换排时手势不会断。
 */
@Composable
fun LayoutPage(vm: SettingsViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val saved = remember(s.homeLayout) { HomeLayout.parse(s.homeLayout) }
    val savedNow by rememberUpdatedState(saved)
    val c = Iris.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    // 3.0.0：rect 一律存 root 坐标；手势里用 down.position + 当时的 origin 比较（不再依赖组合时捕获的旧 origin）
    // 3.6.5 第五包：新输入框（默认）时预览也按新输入框画——文字区在上，＋ · 工具圆钮 · 语音在下
    val modern = !s.classicComposer
    val modernNow by rememberUpdatedState(modern)
    val rowRects = remember(modern) { mutableStateMapOf<HomeLayout.Row, Rect>() }
    val itemRects = remember(modern) { mutableStateMapOf<HomeItem, Rect>() }
    val itemRectsNow by rememberUpdatedState(itemRects)
    // 3.7.0：顶栏三区（左 / 中 / 右）各自现在的位置（中区空时是拖动中才出现的占位格）
    val zoneRects = remember(modern) { mutableStateMapOf<HomeLayout.Zone, Rect>() }
    val zoneRectsNow by rememberUpdatedState(zoneRects)
    val rowRectsNow by rememberUpdatedState(rowRects)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf<HomeItem?>(null) }
    var grabRect by remember { mutableStateOf(Rect.Zero) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var preview by remember { mutableStateOf<HomeLayout?>(null) }
    // 3.0.0：松手后保持新布局，直到设置真的写回（避免先闪回原位一帧）
    var pending by remember { mutableStateOf<HomeLayout?>(null) }
    var full by remember { mutableStateOf(false) }
    val shown = LayoutDrag.shown(preview, pending, saved)
    androidx.compose.runtime.LaunchedEffect(saved, pending) {
        val p = pending ?: return@LaunchedEffect
        if (LayoutDrag.settled(p, saved)) pending = null
        else { kotlinx.coroutines.delay(1500); pending = null }
    }

    fun target(item: HomeItem, p: Offset, base: HomeLayout): HomeLayout {
        val itemRects = itemRectsNow; val rowRects = rowRectsNow
        if (modernNow && com.iris.localai.ui.chat.ComposerModernStyle.isTool(item)) {
            // 新输入框：工具只有一排，按手指横向位置决定排第几
            val others = com.iris.localai.ui.chat.ComposerModernStyle.tools(savedNow).filter { it != item && itemRects[it] != null }
            val idx = others.count { o -> (itemRects[o]?.center?.x ?: Float.MAX_VALUE) < p.x }
            full = false
            return com.iris.localai.ui.chat.ComposerModernStyle.reorder(savedNow, item, idx)
        }
        if (item.group == HomeLayout.Group.TOP) {
            // 3.7.0：顶栏拖到离手指最近的区，再按横向位置排第几
            val z = zoneRectsNow
            val zone = com.iris.localai.data.TopZones.nearest(
                p.x, z[HomeLayout.Zone.START]?.let { it.left..it.right }, z[HomeLayout.Zone.CENTER]?.let { it.left..it.right },
                z[HomeLayout.Zone.END]?.let { it.left..it.right },
            )
            val inZone = base.zone(HomeLayout.Row.TOP, zone).filter { it != item }
            val pos = inZone.count { o -> (itemRects[o]?.center?.x ?: Float.MAX_VALUE) < p.x }
            full = false
            return savedNow.move(item, HomeLayout.Row.TOP, zone, pos)
        }
        val rows = HomeLayout.rowsOf(item.group).mapNotNull { r -> rowRects[r]?.let { r to it } }
        val (row, rr) = rows.minByOrNull { (_, rect) ->
            val dy = when { p.y < rect.top -> rect.top - p.y; p.y > rect.bottom -> p.y - rect.bottom; else -> 0f }; dy
        } ?: return base
        val end = p.x > rr.center.x
        val side = (if (end) base.end(row) else base.start(row)).filter { it != item }
        val pos = side.count { o -> (itemRects[o]?.center?.x ?: Float.MAX_VALUE) < p.x }
        val next = savedNow.move(item, row, end, pos)
        full = next === savedNow && savedNow.placeOf(item)?.row != row && savedNow.count(row) >= HomeLayout.cap(row)
        return next
    }

    fun save(next: HomeLayout) { vm.update { it.copy(homeLayout = next.encode()) } }

    SubpageScaffold(I18n.s(R.string.b6_layout), onBack) {
        ScrollBody {
            Text(
                I18n.s(if (full) R.string.b6r2_layout_full else R.string.b370_layout_hint),
                style = IrisType.secondary, color = if (full) c.danger else c.textSecondary, minLines = 2,
                modifier = Modifier.padding(horizontal = IrisDimens.pageGutter, vertical = IrisDimens.space8),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IrisDimens.pageGutter)
                    .clip(IrisRadius.largeShape)
                    .background(c.chatBackground)
                    .border(1.dp, c.outline.copy(alpha = 0.4f), IrisRadius.largeShape)
                    .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val hit = itemRectsNow.entries.firstOrNull { it.value.inflate(6f).contains(down.position + origin) }?.key
                                ?: return@awaitEachGesture
                            val slop = awaitTouchSlopOrCancellation(down.id) { ch, _ -> ch.consume() }
                                ?: return@awaitEachGesture
                            dragging = hit; grabRect = itemRectsNow[hit] ?: Rect.Zero
                            drag = slop.position - down.position; preview = savedNow; full = false
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val ok = drag(slop.id) { ch ->
                                drag += ch.positionChange(); ch.consume()
                                val next = target(hit, grabRect.center + drag, preview ?: savedNow)
                                if (next != preview) { preview = next; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            }
                            val end = preview
                            if (ok && end != null && end != savedNow) { pending = end; save(end) }
                            dragging = null; drag = Offset.Zero; preview = null; full = false
                        }
                    },
            ) {
                Column(Modifier.fillMaxWidth().padding(IrisDimens.space12)) { // 3.2.0 栅格：与主页同一套 4/8/12/16
                    TopEditRow(shown, dragging, Modifier.height(IrisDimens.topBarControl + 6.dp), rowRects, itemRects, zoneRects)
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        Text(I18n.s(R.string.b6_layout_chat), style = IrisType.secondary, color = c.textTertiary)
                    }
                    if (modern) ModernComposerPreview(shown, dragging, itemRects) else
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(IrisRadius.composerShape)
                            .background(c.surface)
                            .border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), IrisRadius.composerShape) // 和主页输入框同一条边
                            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space8),
                    ) {
                        EditRow(shown, HomeLayout.Row.UPPER, dragging, Modifier.height((com.iris.localai.ui.chat.ComposerPillStyle.COMPACT_HEIGHT_DP + 8f).dp), rowRects, itemRects)
                        // 3.5.4 第 2 包：和主页一样——下排按钮与文字区同一排（左按钮 · 文字区 · 右按钮）
                        EditRowInline(shown, dragging, rowRects, itemRects) {
                            Text(
                                I18n.s(R.string.b6_layout_input), style = IrisType.body, color = c.textTertiary, maxLines = 1,
                                modifier = Modifier.padding(horizontal = IrisDimens.space4),
                            )
                        }
                    }
                }
                // the button under the finger, floating above everything
                val d = dragging
                if (d != null) {
                    Box(
                        Modifier
                            .zIndex(3f)
                            .offset { val p = grabRect.topLeft - origin + drag; IntOffset(p.x.roundToInt(), p.y.roundToInt()) }
                            .size(with(density) { grabRect.width.toDp() }, with(density) { grabRect.height.toDp() })
                            .graphicsLayer { scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 12f; shape = CircleShape; clip = false },
                        contentAlignment = Alignment.Center,
                    ) { if (modern && d.group != HomeLayout.Group.TOP) MiniRound(d, lifted = true) else MiniButton(d, lifted = true) }
                }
            }
            Spacer(Modifier.height(IrisDimens.space16))
            IrisButton(
                I18n.s(R.string.b6_layout_reset), onClick = { save(HomeLayout.DEFAULT) },
                style = IrisButtonStyle.Tonal, enabled = !saved.isDefault,
                modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.pageGutter),
            )
        }
    }
}

/** one row like the home page: the left run, a gap, the right run. The dragged button leaves a faint hole. */
@Composable
private fun EditRow(
    layout: HomeLayout, row: HomeLayout.Row, dragging: HomeItem?, modifier: Modifier,
    rowRects: MutableMap<HomeLayout.Row, Rect>, itemRects: MutableMap<HomeItem, Rect>,
) {
    val c = Iris.colors
    Row(
        modifier.fillMaxWidth()
            .clip(com.iris.localai.ui.theme.IrisRadius.smallShape)
            .background(if (dragging != null && dragging.group == row.group) c.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent)
            .onGloballyPositioned { rowRects[row] = it.boundsInRoot() }
            .padding(horizontal = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val one: @Composable (HomeItem) -> Unit = { item ->
            key(item) {
                Box(
                    Modifier
                        .onGloballyPositioned { itemRects[item] = it.boundsInRoot() }
                        .graphicsLayer { alpha = if (item == dragging) 0.25f else 1f },
                ) { MiniButton(item, lifted = false) }
            }
        }
        // 3.2.3：左组、右组按原尺寸排；放不下时整行等比缩小（不再把中间的按钮压扁成「速」），两组之间固定留 8dp
        FitRow(
            start = { Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8), verticalAlignment = Alignment.CenterVertically) { layout.start(row).forEach { one(it) } } },
            end = { Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8), verticalAlignment = Alignment.CenterVertically) { layout.end(row).forEach { one(it) } } },
            hasEnd = layout.end(row).isNotEmpty(),
        )
    }
}

/**
 * 3.7.0：顶栏预览分 左 / 中 / 右 三区，摆法和主页 [com.iris.localai.ui.chat.TopBarZones] 同一套（[com.iris.localai.data.TopZones]）；
 * 放不下时整行等比缩小。拖顶栏按钮时中区若空，正中出现一个虚线占位格，可以拖进去。
 */
@Composable
private fun TopEditRow(
    layout: HomeLayout, dragging: HomeItem?, modifier: Modifier,
    rowRects: MutableMap<HomeLayout.Row, Rect>, itemRects: MutableMap<HomeItem, Rect>,
    zoneRects: MutableMap<HomeLayout.Zone, Rect>,
) {
    val c = Iris.colors
    val row = HomeLayout.Row.TOP
    val draggingTop = dragging != null && dragging.group == HomeLayout.Group.TOP
    val centerItems = layout.center(row)
    val showSlot = draggingTop && centerItems.isEmpty()
    val one: @Composable (HomeItem) -> Unit = { item ->
        key(item) {
            Box(
                Modifier
                    .onGloballyPositioned { itemRects[item] = it.boundsInRoot() }
                    .graphicsLayer { alpha = if (item == dragging) 0.25f else 1f },
            ) { MiniButton(item, lifted = false) }
        }
    }
    @Composable
    fun zone(z: HomeLayout.Zone, items: List<HomeItem>) {
        Row(
            Modifier.onGloballyPositioned { zoneRects[z] = it.boundsInRoot() },
            horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8), verticalAlignment = Alignment.CenterVertically,
        ) { items.forEach { one(it) } }
    }
    androidx.compose.runtime.SideEffect { if (!showSlot && centerItems.isEmpty()) zoneRects.remove(HomeLayout.Zone.CENTER) }
    Row(
        modifier.fillMaxWidth()
            .clip(com.iris.localai.ui.theme.IrisRadius.smallShape)
            .background(if (draggingTop) c.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent)
            .onGloballyPositioned { rowRects[row] = it.boundsInRoot() }
            .padding(horizontal = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FitRow3(
            start = { zone(HomeLayout.Zone.START, layout.start(row)) },
            center = {
                if (centerItems.isNotEmpty()) zone(HomeLayout.Zone.CENTER, centerItems)
                else if (showSlot) Box(
                    Modifier
                        .onGloballyPositioned { zoneRects[HomeLayout.Zone.CENTER] = it.boundsInRoot() }
                        .height(IrisDimens.topBarControl).width(IrisDimens.topBarControl + IrisDimens.space16)
                        .border(1.dp, c.accent.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(I18n.s(R.string.b370_layout_center), style = IrisType.labelSmall, color = c.accent, maxLines = 1) }
            },
            end = { zone(HomeLayout.Zone.END, layout.end(row)) },
            hasCenter = centerItems.isNotEmpty() || showSlot,
            hasEnd = layout.end(row).isNotEmpty(),
        )
    }
}

/** 左区 · 正中的中区 · 右区，原尺寸摆（同 [com.iris.localai.data.TopZones]）；放不下就整行等比缩小。 */
@Composable
private fun RowScope.FitRow3(start: @Composable () -> Unit, center: @Composable () -> Unit, end: @Composable () -> Unit, hasCenter: Boolean, hasEnd: Boolean) {
    val gapPx = with(LocalDensity.current) { IrisDimens.space8.roundToPx() }
    Layout(contents = listOf(start, center, end), modifier = Modifier.weight(1f)) { (s, ce, e), cs ->
        val free = cs.copy(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0)
        val ps = s.firstOrNull()?.measure(free)
        val pc = ce.firstOrNull()?.measure(free)
        val pe = e.firstOrNull()?.measure(free)
        val sw = ps?.width ?: 0; val cw = if (hasCenter) pc?.width ?: 0 else 0; val ew = if (hasEnd) pe?.width ?: 0 else 0
        val need = sw + cw + ew + gapPx * ((if (hasCenter) 2 else 0) + (if (hasEnd && !hasCenter) 1 else 0))
        val max = cs.maxWidth
        val k = if (need > max) max.toFloat() / need else 1f
        // 在缩放后的坐标里摆：宽度按 1/k 放大来算，摆完整体乘 k
        val vw = (max / k).roundToInt()
        val cx = com.iris.localai.data.TopZones.centerX(vw, cw, ew, gapPx, hasCenter, hasEnd).coerceAtLeast(if (hasCenter) sw + gapPx else 0)
        val h = maxOf(ps?.height ?: 0, pc?.height ?: 0, pe?.height ?: 0)
        val outH = (h * k).roundToInt().coerceAtLeast(cs.minHeight)
        layout(max, outH) {
            val cy = outH / 2
            val origin = TransformOrigin(0f, 0.5f)
            ps?.placeWithLayer(0, cy - ps.height / 2) { scaleX = k; scaleY = k; transformOrigin = origin }
            if (hasCenter) pc?.placeWithLayer((cx * k).roundToInt(), cy - pc.height / 2) { scaleX = k; scaleY = k; transformOrigin = origin }
            pe?.placeWithLayer(max - (ew * k).roundToInt(), cy - pe.height / 2) { scaleX = k; scaleY = k; transformOrigin = origin }
        }
    }
}

/** 3.5.4 第 2 包：下排预览——与主页同结构，文字区在中间占满，按钮贴底对齐。 */
@Composable
private fun EditRowInline(
    layout: HomeLayout, dragging: HomeItem?,
    rowRects: MutableMap<HomeLayout.Row, Rect>, itemRects: MutableMap<HomeItem, Rect>,
    field: @Composable () -> Unit,
) {
    val c = Iris.colors
    val row = HomeLayout.Row.LOWER
    Row(
        Modifier.fillMaxWidth().heightIn(min = com.iris.localai.ui.chat.ComposerInline.FIELD_MIN_DP.dp)
            .clip(com.iris.localai.ui.theme.IrisRadius.smallShape)
            .background(if (dragging != null && dragging.group == row.group) c.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent)
            .onGloballyPositioned { rowRects[row] = it.boundsInRoot() }
            .padding(horizontal = IrisDimens.space4, vertical = IrisDimens.space4),
        verticalAlignment = Alignment.Bottom,
    ) {
        val one: @Composable (HomeItem) -> Unit = { item ->
            key(item) {
                Box(
                    Modifier
                        .onGloballyPositioned { itemRects[item] = it.boundsInRoot() }
                        .graphicsLayer { alpha = if (item == dragging) 0.25f else 1f },
                ) { MiniButton(item, lifted = false) }
            }
        }
        layout.start(row).forEach { one(it); Spacer(Modifier.width(IrisDimens.space8)) }
        Box(Modifier.weight(1f).align(Alignment.Top).padding(top = IrisDimens.space8)) { field() }
        layout.end(row).forEach { Spacer(Modifier.width(IrisDimens.space8)); one(it) }
    }
}

/** left run + right run at natural size; right run pushed to the edge; if both don't fit, scale the whole row down. */
@Composable
private fun RowScope.FitRow(start: @Composable () -> Unit, end: @Composable () -> Unit, hasEnd: Boolean) {
    val gapPx = with(LocalDensity.current) { IrisDimens.space8.roundToPx() }
    Layout(contents = listOf(start, end), modifier = Modifier.weight(1f)) { (s, e), c ->
        val free = c.copy(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0)
        val ps = s.first().measure(free)
        val pe = e.first().measure(free)
        val gap = if (hasEnd) gapPx else 0
        val need = ps.width + gap + pe.width
        val max = c.maxWidth
        val k = if (need > max) max.toFloat() / need else 1f
        val h = maxOf(ps.height, pe.height)
        val outH = (h * k).roundToInt().coerceAtLeast(c.minHeight)
        layout(max, outH) {
            val cy = outH / 2
            val origin = TransformOrigin(0f, 0.5f)
            ps.placeWithLayer(0, cy - ps.height / 2) { scaleX = k; scaleY = k; transformOrigin = origin }
            val ex = if (k < 1f) ((ps.width + gap) * k).roundToInt() else max - pe.width
            pe.placeWithLayer(ex, cy - pe.height / 2) { scaleX = k; scaleY = k; transformOrigin = origin }
        }
    }
}

/**
 * a copy of the real button at the home page's own size and look (3.6.2 第二包，RJ「调布局时还是跟主页不一样」)：
 * 顶栏 = 46 dp 玻璃圆钮 / 玻璃胶囊（模型、角色没有下拉尖头，和主页 3.4.3 起一样）；
 * 输入框 = 32 dp 小胶囊（图标 15 dp、字 13 sp）；语音 = 72×40 主题色胶囊。尺寸都取主页用的同一组常量。
 */
@Composable
private fun MiniButton(item: HomeItem, lifted: Boolean) {
    val c = Iris.colors
    val top = item.group == HomeLayout.Group.TOP
    if (top) {
        val round = item == HomeItem.MENU || item == HomeItem.NEW_CHAT || item == HomeItem.ATTACH || item == HomeItem.AUTO_SPEAK
        val shape = CircleShape
        Box(
            Modifier
                .height(IrisDimens.topBarControl)
                .then(if (round) Modifier.width(IrisDimens.topBarControl) else Modifier)
                .glassSurface(shape, state = null)
                .then(if (lifted) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
                .padding(horizontal = if (round) 0.dp else IrisDimens.space12),
            contentAlignment = Alignment.Center,
        ) {
            if (round) Icon(LayoutText.icon(item), null, tint = c.text, modifier = Modifier.size(IrisDimens.topBarIcon))
            else Text(LayoutText.label(item), style = IrisType.pillTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Clip)
        }
        return
    }
    val voice = item == HomeItem.VOICE
    val P = com.iris.localai.ui.chat.ComposerPillStyle
    val shape = CircleShape
    Box(
        Modifier
            .then(
                if (voice) Modifier.size(com.iris.localai.ui.chat.VoiceCapsule.WIDTH_DP.dp, com.iris.localai.ui.chat.VoiceCapsule.HEIGHT_DP.dp)
                else Modifier.height(P.COMPACT_HEIGHT_DP.dp).widthIn(min = P.COMPACT_MIN_WIDTH_DP.dp)
            )
            .clip(shape)
            .background(if (voice) c.accent else if (lifted) c.surface else c.surfaceVariant)
            .then(if (lifted) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
            .padding(horizontal = if (voice) 0.dp else P.COMPACT_H_PADDING_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        val fg = if (voice) c.onAccent else c.text
        if (voice) Icon(LayoutText.icon(item), null, tint = fg, modifier = Modifier.size(22.dp))
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space4)) {
            Icon(LayoutText.icon(item), null, tint = fg, modifier = Modifier.size(P.COMPACT_ICON_DP.dp))
            Text(LayoutText.label(item), style = IrisType.labelSmall.copy(fontSize = P.COMPACT_FONT_SP.sp), color = fg, maxLines = 1, overflow = TextOverflow.Clip)
        }
    }
}

/** 3.6.5 第五包：新输入框的预览，和主页同结构——文字区（48 dp）在上，下面 ＋ · 工具圆钮（按布局顺序，可拖动换序）· 语音胶囊。 */
@Composable
private fun ModernComposerPreview(layout: HomeLayout, dragging: HomeItem?, itemRects: MutableMap<HomeItem, Rect>) {
    val c = Iris.colors
    Column(
        Modifier.fillMaxWidth()
            .clip(IrisRadius.composerShape)
            .background(c.surface)
            .border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), IrisRadius.composerShape)
            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space8),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = com.iris.localai.ui.chat.ComposerInline.FIELD_MIN_MODERN_DP.dp).padding(horizontal = IrisDimens.space4, vertical = IrisDimens.space8)) {
            Text(I18n.s(R.string.b6_layout_input), style = IrisType.body, color = c.textTertiary, maxLines = 1)
        }
        Row(
            Modifier.fillMaxWidth()
                .clip(IrisRadius.smallShape)
                .background(if (dragging != null && com.iris.localai.ui.chat.ComposerModernStyle.isTool(dragging)) c.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8),
        ) {
            MiniRound(HomeItem.ATTACH, lifted = false)
            com.iris.localai.ui.chat.ComposerModernStyle.tools(layout).forEach { item ->
                key(item) {
                    Box(
                        Modifier
                            .onGloballyPositioned { itemRects[item] = it.boundsInRoot() }
                            .graphicsLayer { alpha = if (item == dragging) 0.25f else 1f },
                    ) { MiniRound(item, lifted = false) }
                }
            }
            Spacer(Modifier.weight(1f))
            MiniButton(HomeItem.VOICE, lifted = false)
        }
    }
}

/** 新输入框的小圆钮：和主页 ComposerPill(showText = false) 同尺寸同色（38 dp、图标 20 dp、关着的底色）。 */
@Composable
private fun MiniRound(item: HomeItem, lifted: Boolean) {
    val c = Iris.colors
    val P = com.iris.localai.ui.chat.ComposerPillStyle
    Box(
        Modifier.size(P.ICON_ONLY_DP.dp)
            .clip(CircleShape)
            .background(if (lifted) c.surface else P.background(false, c.isDark, c.accent, c.surfaceVariant))
            .then(if (lifted) Modifier.border(1.5.dp, c.accent, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(LayoutText.icon(item), null, tint = P.content(false, c.isDark, c.onAccent, c.text), modifier = Modifier.size(P.ICON_ONLY_ICON_DP.dp))
    }
}
