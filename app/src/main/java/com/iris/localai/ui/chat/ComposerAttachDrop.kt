package com.iris.localai.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.iris.localai.ui.components.glassSurface
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisElevation
import com.iris.localai.ui.theme.LocalReduceMotion

/**
 * 3.7.6 第 4 包（RJ 17:30「附件那个框从 ＋ 号那里变形，像滴出来的，像苹果一样」）：
 * ＋ 的附件菜单从 ＋ 本身长出来——一开始就是 ＋ 那颗圆，弹簧（Bouncy）带着它往上长成圆角面板，
 * 宽、高、圆角一起变，菜单项在后半程淡入；收起按原路缩回 ＋（Smooth，不过冲）。和顶栏「模型 / 角色」同一种变形思路。
 * 位置：弹层的左下角对齐 ＋ 的左下角（anchor），面板在 ＋ 正上方，留 [DropMenuGeometry.GAP_DP]。
 */
@Composable
internal fun AttachDropMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    /** ＋ 按钮自己的大小（调用处 onSizeChanged 量）。 */
    anchor: IntSize,
    rows: Int,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val p = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            shown = true
            if (reduce) p.snapTo(1f) else p.animateTo(1f, IrisMotion.Bouncy.float())
        } else if (shown) {
            if (reduce) p.snapTo(0f) else p.animateTo(0f, IrisMotion.Smooth.float())
            shown = false
        }
    }
    if (!shown) return
    val c = Iris.colors
    val density = LocalDensity.current
    val panelW = DropMenuGeometry.PANEL_W_DP.dp
    val panelH = DropMenuGeometry.panelHeightDp(rows).dp
    val gap = DropMenuGeometry.GAP_DP.dp
    val provider = remember(density) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
                IntOffset(anchorBounds.left, anchorBounds.bottom - popupContentSize.height)
        }
    }
    // 第 5 包（RJ 17:59 录屏）：弹层不抢焦点——打字时点 ＋，键盘和展开的工具排都留着，菜单直接从 ＋ 长出来；
    // 原来抢焦点会把键盘收掉、工具排先冻住、菜单关了再塌一下，跳两次。点外面照样关，返回键也关。
    androidx.activity.compose.BackHandler(enabled = expanded) { onDismiss() }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = false, dismissOnClickOutside = true)) {
        with(density) {
            val plusW = anchor.width.toFloat().coerceAtLeast(1f)
            val plusH = anchor.height.toFloat().coerceAtLeast(1f)
            val boxH = panelH.toPx() + gap.toPx() + plusH
            Box(
                Modifier.requiredSize(panelW.coerceAtLeast(plusW.toDp()), boxH.toDp())
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            ) {
                val g = DropMenuGeometry.frame(p.value, plusW, plusH, panelW.toPx(), panelH.toPx(), boxH, 20.dp.toPx())
                val shape = RoundedCornerShape(g.corner.toDp())
                Box(
                    Modifier
                        .offset { IntOffset(0, g.top.toInt()) }
                        .size(g.width.toDp(), g.height.toDp())
                        // 收到快回 ＋ 时整块先淡掉，不留一块白方块（RJ 17:59）
                        .graphicsLayer { alpha = DropMenuGeometry.bodyAlpha(p.value) }
                        .glassSurface(shape, IrisElevation.menu, strong = true)
                        .border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), shape)
                        .clip(shape)
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Column(
                        Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).width(panelW)
                            .padding(vertical = DropMenuGeometry.V_PAD_DP.dp)
                            .graphicsLayer { alpha = DropMenuGeometry.itemsAlpha(p.value) },
                        content = content,
                    )
                }
            }
        }
    }
}

/** 纯几何（单测 V3070601Test）：progress 0 = ＋ 那颗圆，1 = ＋ 上方的面板；超过 1（弹簧过冲）也不会出负尺寸。 */
internal object DropMenuGeometry {
    const val PANEL_W_DP = 176
    const val ROW_DP = 44
    const val V_PAD_DP = 6
    const val GAP_DP = 8

    /** 面板本体：p ≤ 0.12 全透明，到 0.4 全显（收起时在缩回 ＋ 之前就淡掉）。 */
    fun bodyAlpha(p: Float): Float = ((p - 0.12f) / 0.28f).coerceIn(0f, 1f)
    /** 菜单项：后半程才出现，收起时最先消失。 */
    fun itemsAlpha(p: Float): Float = ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)

    fun panelHeightDp(rows: Int): Int = rows * ROW_DP + 2 * V_PAD_DP

    data class Frame(val top: Float, val width: Float, val height: Float, val corner: Float)

    fun frame(p: Float, plusW: Float, plusH: Float, panelW: Float, panelH: Float, boxH: Float, endCorner: Float): Frame {
        // 底边：从 ＋ 的底边（boxH）收到面板底边（panelH）；顶边：从 ＋ 的顶边（boxH − plusH）升到 0。
        val bottom = boxH + (panelH - boxH) * p
        val top = ((boxH - plusH) * (1f - p)).coerceAtLeast(0f) // 弹簧过冲时顶边不出弹层
        val h = (bottom - top).coerceAtLeast(1f)
        val w = (plusW + (panelW - plusW) * p).coerceAtLeast(1f)
        val corner = (plusH / 2f + (endCorner - plusH / 2f) * p.coerceIn(0f, 1f)).coerceIn(0f, minOf(w, h) / 2f)
        return Frame(top, w, h, corner)
    }
}
