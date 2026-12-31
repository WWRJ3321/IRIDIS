package com.iris.localai.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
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
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisElevation
import com.iris.localai.ui.theme.LocalReduceMotion

/**
 * ＋ 的附件菜单。
 * 3.7.6 第 6 包（RJ 18:02「还不如普通的，从空白处出现」、18:04「菜单要在输入框上面，不要跟它重叠」）：
 * 不再从 ＋ 里变形长出来；菜单就在整个输入框卡片的上边缘外面（留 [DropMenuGeometry.GAP_DP]），左边和 ＋ 对齐，
 * 淡入 + 从 0.94 轻轻放大到 1（从左下角），不弹；收起反过来更快一点。
 * 不抢焦点（第 5 包）：打字时点 ＋，键盘和工具排都留着；点外面 / 返回键关。
 */
@Composable
internal fun AttachDropMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    /** ＋ 顶边到输入框卡片顶边的距离（px，≥ 0）：菜单要整个落在卡片上面。 */
    liftPx: Int,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val p = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            shown = true
            if (reduce) p.snapTo(1f) else p.animateTo(1f, tween(DropMenuGeometry.ENTER_MS))
        } else if (shown) {
            if (reduce) p.snapTo(0f) else p.animateTo(0f, tween(DropMenuGeometry.EXIT_MS))
            shown = false
        }
    }
    if (!shown) return
    val c = Iris.colors
    val density = LocalDensity.current
    val lift by rememberUpdatedState(liftPx.coerceAtLeast(0))
    val gapPx = with(density) { DropMenuGeometry.GAP_DP.dp.roundToPx() }
    val provider = remember(gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
                IntOffset(anchorBounds.left, DropMenuGeometry.menuTop(anchorBounds.top, lift, gapPx, popupContentSize.height))
        }
    }
    androidx.activity.compose.BackHandler(enabled = expanded) { onDismiss() }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = false, dismissOnClickOutside = true)) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .graphicsLayer {
                    val v = p.value
                    alpha = v
                    val s = DropMenuGeometry.scale(v)
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(0f, 1f)
                }
                .width(DropMenuGeometry.PANEL_W_DP.dp)
                .glassSurface(shape, IrisElevation.menu, strong = true)
                .then(if (com.iris.localai.ui.components.softStyle()) Modifier else Modifier.border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), shape)) // Beta6（U2）：柔光自带描边
                .clip(shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(vertical = DropMenuGeometry.V_PAD_DP.dp),
            content = content,
        )
    }
}

/** 纯几何（单测 V3070601Test）。 */
internal object DropMenuGeometry {
    const val PANEL_W_DP = 176
    const val V_PAD_DP = 6
    const val GAP_DP = 8
    const val ENTER_MS = 160
    const val EXIT_MS = 110

    /** 菜单底边 = 输入框卡片顶边 − 间距；卡片顶边 = ＋ 顶边 − lift。 */
    fun menuTop(plusTop: Int, liftPx: Int, gapPx: Int, menuH: Int): Int = plusTop - liftPx.coerceAtLeast(0) - gapPx - menuH

    fun scale(p: Float): Float = 0.94f + 0.06f * p.coerceIn(0f, 1f)
}
