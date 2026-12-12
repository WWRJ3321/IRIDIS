package com.iris.localai.ui.chat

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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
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
    const val TAB_W_DP = 44
    const val TAB_H_DP = 22
    const val ROW_MIN_DP = 28
    const val TUCK_DP = 18
    /** 卡片比输入框左右各窄一点，底角整个藏在输入框后面。 */
    const val INSET_DP = 10
    /** 耳朵离输入框右边（避开输入框的大圆角）。 */
    const val TAB_END_DP = 24
    const val PANEL_ITEM_DP = 72
    /** 拉动多少算「拉出 / 收回」。 */
    const val DRAG_DP = 16

    /** 一次拖动结束：上拉超过阈值 → 打开，下拉超过 → 关上，其余不变（负数 = 往上）。 */
    fun afterDrag(open: Boolean, totalDy: Float, thresholdPx: Float): Boolean = when {
        totalDy <= -thresholdPx -> true
        totalDy >= thresholdPx -> false
        else -> open
    }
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
    modifier: Modifier = Modifier,
) {
    val c = Iris.colors
    val density = LocalDensity.current
    val tuckPx = with(density) { AttachTrayStyle.TUCK_DP.dp.roundToPx() }
    val dragPx = with(density) { AttachTrayStyle.DRAG_DP.dp.toPx() }
    val edge = c.outline.copy(alpha = 0.55f)
    val dragToggle = Modifier.pointerInput(open) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = { val next = AttachTrayStyle.afterDrag(open, total, dragPx); if (next != open) onOpenChange(next) },
            onDragCancel = { total = 0f },
        ) { ch, dy -> total += dy; ch.consume() }
    }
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
                Spacer(Modifier.width((AttachTrayStyle.TAB_W_DP + AttachTrayStyle.TAB_END_DP + 8).dp))
            }
            // 关着时只露耳朵；打开后耳朵退下去，由卡片顶上的小横条接手（不再是两块拼起来）
            androidx.compose.animation.AnimatedVisibility(
                visible = !open,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = AttachTrayStyle.TAB_END_DP.dp),
                enter = androidx.compose.animation.slideInVertically(IrisMotion.Snappy.offset()) { it } + fadeIn(IrisMotion.enter()),
                exit = androidx.compose.animation.slideOutVertically(IrisMotion.Snappy.offset()) { it } + fadeOut(IrisMotion.standard()),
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
                            stateDescription = I18n.s(R.string.chat_9c5850)
                        }
                        .then(dragToggle)
                        .clickable { onOpenChange(true) },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, tint = c.textSecondary, modifier = Modifier.padding(top = 1.dp).size(20.dp))
                }
            }
        }
        AnimatedVisibility(
            visible = open,
            // RJ 23:20：整块卡片从输入框背后往上弹出来（平移），不是擦出来；占位高度同步长，卡片贴着输入框上沿走
            enter = expandVertically(IrisMotion.Snappy.size(), expandFrom = Alignment.Bottom) + androidx.compose.animation.slideInVertically(IrisMotion.Snappy.offset()) { it },
            exit = shrinkVertically(IrisMotion.Snappy.size(), shrinkTowards = Alignment.Bottom) + androidx.compose.animation.slideOutVertically(IrisMotion.Snappy.offset()) { it },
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
                    .padding(start = IrisSpace.S, end = IrisSpace.S, top = 6.dp, bottom = (AttachTrayStyle.TUCK_DP + 6).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 顶上小横条：点一下或往下拉收回
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClickLabel = I18n.s(R.string.chat_9db7a8)) { onOpenChange(false) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) { Box(Modifier.width(32.dp).height(4.dp).clip(RoundedCornerShape(50)).background(c.textTertiary.copy(alpha = 0.5f))) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(IrisSpace.S)) {
                    TrayItem(ComposerText.TAKE_PHOTO, IrisIcons.Camera, onTakePhoto, Modifier.weight(1f))
                    TrayItem(ComposerText.ATTACH_PHOTOS, IrisIcons.Image, onPickPhotos, Modifier.weight(1f))
                    TrayItem(ComposerText.ATTACH_FILES, IrisIcons.Folder, onPickFiles, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TrayItem(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    val c = Iris.colors
    Column(
        modifier
            .heightIn(min = AttachTrayStyle.PANEL_ITEM_DP.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = IrisSpace.XS),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.text, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = IrisType.labelSmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
