@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.iris.localai.ui.chat

import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.glass.glass
import com.iris.localai.ui.theme.IrisType

/**
 * 3.5.4 第 2 包（RJ 12-12 22:29 / 22:32）：附件抽屉。
 * 输入框背后右上露一个「^」小耳朵；点一下或往上拉，抽出一排 拍照 / 相册 / 文件；再点或往下拉收回。
 * 耳朵那一排左边叠放状态胶囊和上下文胶囊（[start]），右边专门给耳朵。
 * 抽屉底边藏在输入框后面 [TUCK_DP]（像文件夹的标签），输入框画在它上面。
 */
internal object AttachTrayStyle {
    const val TAB_W_DP = 52
    const val TAB_H_DP = 24
    /** 抽屉顶上可点收回的那一条。 */
    const val HANDLE_DP = 26
    const val ROW_MIN_DP = 28
    const val TUCK_DP = 18
    /** 卡片比输入框左右各窄一点，底角整个藏在输入框后面。 */
    const val INSET_DP = 10
    /** 耳朵离输入框右边（避开输入框的大圆角）。 */
    const val TAB_END_DP = 24
    const val PANEL_ITEM_DP = 64

    /** 一次拖动结束：上拉超过阈值 → 打开，下拉超过 → 关上，其余不变（负数 = 往上）。 */
    fun afterDrag(open: Boolean, totalDy: Float, thresholdPx: Float): Boolean = when {
        totalDy <= -thresholdPx -> true
        totalDy >= thresholdPx -> false
        else -> open
    }

    /**
     * RJ 23:55：按住就跟手。松手时 [frac]（0 关 1 开）+ 速度（每秒多少个「整块高度」，正 = 往上开）决定停哪边：
     * 甩得快看方向，慢慢放看过没过一半。
     */
    const val FLING_FRAC_PER_S = 1.5f
    fun settle(frac: Float, velocity: Float): Boolean = when {
        velocity >= FLING_FRAC_PER_S -> true
        velocity <= -FLING_FRAC_PER_S -> false
        else -> frac >= 0.5f
    }

    /** 3.5.6（审查 2）：卡片不给读屏 / 不可点：完全收起，或已关且没在拖。 */
    fun panelHidden(open: Boolean, frac: Float, dragging: Boolean): Boolean = frac <= 0f || (!open && !dragging)

    /** 3.5.6（审查 8）：耳朵移出读屏树：抽屉开着，或已拉过一半（耳朵这时也点不了）。 */
    fun earHidden(open: Boolean, frac: Float): Boolean = open || frac >= 0.5f
}

@Composable
internal fun AttachTray(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    backdrop: com.iris.localai.ui.glass.GlassBackdrop,
    start: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null, // 3.7.8：右边胶囊（上下文占用），没有耳朵时才放
    modifier: Modifier = Modifier,
    /** 长按「拍照」/「相册」（3.6.2 起：点按 = 系统，长按 = IRIDIS 自带）。 */
    onTakePhotoLong: (() -> Unit)? = null,
    onPickPhotosLong: (() -> Unit)? = null,
    /** 3.6.5：新输入框用工具行里的「＋」开抽屉，不再露背后的小耳朵。 */
    showEar: Boolean = true,
) {
    val c = Iris.colors
    val density = LocalDensity.current
    val tuckPx = with(density) { AttachTrayStyle.TUCK_DP.dp.roundToPx() }
    val edge = c.outline.copy(alpha = 0.55f)
    // RJ 23:55：抽屉跟手。0 = 收起，1 = 打开；按住耳朵或卡片上下拖，卡片实时跟着手指走，松手再弹到位
    // 3.5.4（RJ 00:19 闪退）：弹簧会冲过头到 0 以下，高度变负数→毛玻璃层 Size(… x -1) 崩溃；锁死在 0..1
    val frac = remember { Animatable(if (open) 1f else 0f).apply { updateBounds(0f, 1f) } }
    var panelH by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val openNow by rememberUpdatedState(open)
    val onChange by rememberUpdatedState(onOpenChange)
    val settleSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    LaunchedEffect(open) { if (!dragging) frac.animateTo(if (open) 1f else 0f, settleSpec) }
    val dragToggle = Modifier.pointerInput(Unit) {
        val tracker = VelocityTracker()
        var pos = 0f
        detectVerticalDragGestures(
            onDragStart = { dragging = true; tracker.resetTracking(); pos = 0f },
            onDragEnd = {
                val h = panelH.coerceAtLeast(1).toFloat()
                val v = -tracker.calculateVelocity().y / h
                val target = AttachTrayStyle.settle(frac.value, v)
                dragging = false
                scope.launch { frac.animateTo(if (target) 1f else 0f, settleSpec, initialVelocity = v) }
                if (target != openNow) onChange(target)
            },
            onDragCancel = {
                dragging = false
                scope.launch { frac.animateTo(if (openNow) 1f else 0f, settleSpec) }
            },
        ) { ch, dy ->
            ch.consume()
            pos += dy
            tracker.addPosition(ch.uptimeMillis, androidx.compose.ui.geometry.Offset(0f, pos))
            val h = panelH.coerceAtLeast(1).toFloat()
            scope.launch { frac.snapTo((frac.value - dy / h).coerceIn(0f, 1f)) }
        }
    }
    val f = frac.value.coerceIn(0f, 1f)
    Column(
        Modifier
            .fillMaxWidth()
            // 底边 [TUCK_DP] 不占高度：伸到下面的输入框后面（输入框后画，盖在上面），像从输入框背后升起来
            .layout { m, cs ->
                val p = m.measure(cs)
                layout(p.width, (p.height - tuckPx).coerceAtLeast(0)) { p.place(0, 0) }
            },
    ) {
        // 耳朵这一排（RJ 22:37）：左边叠状态胶囊（上）和上下文胶囊（下），右边专门给耳朵
        Box(Modifier.fillMaxWidth().heightIn(min = AttachTrayStyle.ROW_MIN_DP.dp)) {
            Row(Modifier.fillMaxWidth().align(Alignment.BottomStart), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).padding(bottom = (AttachTrayStyle.TUCK_DP + 8).dp), contentAlignment = Alignment.BottomStart) { start?.invoke() }
                if (end != null && !showEar) Box(Modifier.padding(bottom = (AttachTrayStyle.TUCK_DP + 8).dp), contentAlignment = Alignment.BottomEnd) { end() }
                else Spacer(Modifier.width((AttachTrayStyle.TAB_W_DP + AttachTrayStyle.TAB_END_DP + 8).dp))
            }
            // 关着时只露耳朵；打开后耳朵退下去，由卡片顶上的小横条接手（不再是两块拼起来）
            // 关着时只露耳朵；拉开时耳朵跟着往下沉、变淡，由卡片顶上的横条接手（一直挂着，拖到一半也不断手）
            // 3.5.6（审查 8）：抽屉打开（或拉过一半）时耳朵退场，移出读屏树，由卡片顶上的收回条接手
            if (showEar) Box(
                Modifier.align(Alignment.BottomEnd).padding(end = AttachTrayStyle.TAB_END_DP.dp)
                    .then(if (AttachTrayStyle.earHidden(open, f)) Modifier.clearAndSetSemantics { } else Modifier)
                    .graphicsLayer {
                        alpha = (1f - f * 2.5f).coerceIn(0f, 1f)
                        translationY = f * (AttachTrayStyle.TAB_H_DP + AttachTrayStyle.TUCK_DP).dp.toPx()
                    },
            ) {
                val tabShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                Box(
                    modifier
                        .width(AttachTrayStyle.TAB_W_DP.dp)
                        .height((AttachTrayStyle.TAB_H_DP + AttachTrayStyle.TUCK_DP).dp)
                        .glass(backdrop, tabShape)
                        .border(1.dp, edge, tabShape)
                        .clip(tabShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = ComposerText.ATTACH
                            stateDescription = I18n.s(if (open) R.string.chat_9db7a8 else R.string.chat_9c5850)
                        }
                        .then(dragToggle)
                        .clickable(enabled = f < 0.5f) { onOpenChange(true) },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, tint = c.textSecondary, modifier = Modifier.padding(top = 1.dp).size(20.dp))
                }
            }
        }
        // RJ 23:20 / 23:55：整块卡片从输入框背后往上推出来，位置 = 手指 / 动画给的 [f]；占位高度同步长，卡片贴着输入框上沿走
        // 一直量着高度（关着时不画），这样第一次从关着往上拉就能按真实高度跟手
        run {
            Box(
                // 3.5.6（审查 2）：裁到露出的高度（clip 同时挡住范围外的点按），收起时整块移出读屏树
                Modifier.fillMaxWidth().graphicsLayer { alpha = if (f > 0f) 1f else 0f; clip = true }
                    .then(if (AttachTrayStyle.panelHidden(open, f, dragging)) Modifier.clearAndSetSemantics { } else Modifier)
                    .onSizeChanged { ComposerTray.shownPx.intValue = it.height }
                    .layout { m, cs ->
                    val p = m.measure(cs)
                    if (p.height != panelH) panelH = p.height
                    val shown = (p.height * f).toInt().coerceIn(0, p.height)
                    layout(p.width, shown) { p.place(0, 0) }
                },
            ) {
            val panelShape = IrisRadius.composerShape
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AttachTrayStyle.INSET_DP.dp)
                    .glass(backdrop, panelShape)
                    .border(1.dp, edge, panelShape)
                    .clip(panelShape)
                    .then(dragToggle)
                    .padding(start = IrisSpace.S, end = IrisSpace.S, top = 2.dp, bottom = (AttachTrayStyle.TUCK_DP + 4).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 顶上一整条都能点收回：中间小横条，右边「⌄」正好在耳朵原来的位置（RJ 23:50 嫌不顺手：耳朵一开就没了，找不到关的地方）
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(AttachTrayStyle.HANDLE_DP.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = I18n.s(R.string.chat_9db7a8)) { onOpenChange(false) },
                ) {
                    // 3.6.3（RJ 12-14「附件展开栏上有两个指示标，只留一个箭头」）：去掉中间小横条，只留「⌄」
                    Icon(
                        Icons.Rounded.KeyboardArrowDown, null, tint = c.textSecondary,
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .padding(end = (AttachTrayStyle.TAB_END_DP - AttachTrayStyle.INSET_DP - IrisSpace.S.value.toInt() + (AttachTrayStyle.TAB_W_DP - 22) / 2).coerceAtLeast(0).dp)
                            .size(22.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(IrisSpace.S)) {
                    val live = f > 0f
                    TrayItem(ComposerText.TAKE_PHOTO, IrisIcons.Camera, onTakePhoto, Modifier.weight(1f), live, onLongClick = onTakePhotoLong)
                    TrayItem(ComposerText.ATTACH_PHOTOS, IrisIcons.Image, onPickPhotos, Modifier.weight(1f), live, onLongClick = onPickPhotosLong)
                    TrayItem(ComposerText.ATTACH_FILES, IrisIcons.Folder, onPickFiles, Modifier.weight(1f), live)
                }
            }
            }
        }
    }
}

@Composable
private fun TrayItem(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true, onLongClick: (() -> Unit)? = null) {
    val c = Iris.colors
    val haptic = com.iris.localai.ui.feedback.rememberIrisFeedback()
    Column(
        modifier
            .heightIn(min = AttachTrayStyle.PANEL_ITEM_DP.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                enabled = enabled, onClick = onClick,
                onLongClickLabel = if (onLongClick != null) I18n.s(R.string.b362_use_inapp) else null,
                onLongClick = onLongClick?.let { l -> { haptic.perform(com.iris.localai.ui.feedback.FeedbackEvent.LONG_PRESS); l() } },
            )
            .padding(vertical = IrisSpace.XS),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.text, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = IrisType.labelSmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 点消息区 / 发送时收起附件抽屉（和粘贴浮条一样）。 */
internal object ComposerTray {
    @Volatile var close: (() -> Unit)? = null
    /** RJ 23:56：抽屉此刻露出的高度（px）。空白页的标志和问候按「输入框减去它」居中，抽屉拉开时不再跟着跳。 */
    val shownPx = androidx.compose.runtime.mutableIntStateOf(0)
    fun dismiss() { close?.invoke() }
}
