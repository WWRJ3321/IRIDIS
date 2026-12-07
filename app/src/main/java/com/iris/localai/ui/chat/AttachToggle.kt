package com.iris.localai.ui.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.LocalReduceMotion

/**
 * 3.3.5 输入框附件按钮：点开后「+」变「−」，关上变回。「+」边转 90° 边淡出，「−」从 -90° 转正淡入，
 * 中途轻微模糊（只在 Android 12 / API 31+；更低版本只淡化）。模糊放在 graphicsLayer 里按进度改，不触发重组。Pure part tested (V3030501Test).
 */
object AttachToggleMotion {
    const val DURATION_MS = 220
    /** 过渡中间最模糊时的半径（dp），很轻。 */
    const val MAX_BLUR_DP = 2.5f

    fun plusAlpha(p: Float): Float = 1f - p.coerceIn(0f, 1f)
    fun minusAlpha(p: Float): Float = p.coerceIn(0f, 1f)
    fun plusRotation(p: Float): Float = 90f * p.coerceIn(0f, 1f)
    fun minusRotation(p: Float): Float = -90f * (1f - p.coerceIn(0f, 1f))

    /** 两端清晰、中间最糊：4p(1-p) × [MAX_BLUR_DP]。 */
    fun blurDp(p: Float): Float { val t = p.coerceIn(0f, 1f); return 4f * t * (1f - t) * MAX_BLUR_DP }

    /** 点外面关菜单的那一下不再立刻把它重新打开（[REOPEN_GUARD_MS] 内）。 */
    const val REOPEN_GUARD_MS = 250L
    fun nextOpen(open: Boolean, nowMs: Long, closedAtMs: Long): Boolean = when {
        open -> false
        closedAtMs > 0 && nowMs - closedAtMs in 0..REOPEN_GUARD_MS -> false
        else -> true
    }

    /** 模糊只在 API 31+（RenderEffect）。 */
    fun blurSupported(sdk: Int): Boolean = sdk >= 31
}

@Composable
internal fun AttachToggleButton(
    open: Boolean,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val reduce = LocalReduceMotion.current
    val progress by animateFloatAsState(
        if (open) 1f else 0f,
        if (reduce) snap() else tween(AttachToggleMotion.DURATION_MS, easing = FastOutSlowInEasing),
        label = "plusMinus",
    )
    val blurOk = remember { AttachToggleMotion.blurSupported(android.os.Build.VERSION.SDK_INT) }
    Box(
        modifier
            .size(size)
            .pressScale(interaction, IrisMotion.PRESS_SCALE_ICON)
            .clip(CircleShape)
            .clickable(
                role = Role.Button, onClickLabel = contentDescription,
                interactionSource = interaction, indication = LocalIndication.current, onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            IrisIcons.Plus, contentDescription, tint = tint,
            modifier = Modifier.size(iconSize).graphicsLayer {
                val p = progress
                alpha = AttachToggleMotion.plusAlpha(p)
                rotationZ = AttachToggleMotion.plusRotation(p)
                val r = Dp(AttachToggleMotion.blurDp(p)).toPx()
                renderEffect = if (blurOk && r > 0.3f) BlurEffect(r, r, TileMode.Decal) else null
            },
        )
        Icon(
            IrisIcons.Minus, null, tint = tint,
            modifier = Modifier.size(iconSize).graphicsLayer {
                val p = progress
                alpha = AttachToggleMotion.minusAlpha(p)
                rotationZ = AttachToggleMotion.minusRotation(p)
                val r = Dp(AttachToggleMotion.blurDp(p)).toPx()
                renderEffect = if (blurOk && r > 0.3f) BlurEffect(r, r, TileMode.Decal) else null
            },
        )
    }
}
