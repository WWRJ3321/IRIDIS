package com.iris.localai.ui.chat

import com.iris.localai.ui.theme.accentFill
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.theme.IrisDarkColors
import com.iris.localai.ui.theme.IrisLightColors
import com.iris.localai.ui.theme.IrisSpace
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.localai.engine.resources.ResourceTier
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.motion.motionSpec
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType

/**
 * the composer's speed choice. Display names only — each one IS an existing resource tier
 * (the `resourceTier` setting, the same one the model sheet's 资源档位 and 设置 › 性能与资源 edit),
 * so all three stay in sync. [ResourceTier]'s own label / short / hint are unchanged (logs,
 * telemetry and the 1.7.6 tests use them).
 */
enum class SpeedLevel(val label: String, val tier: ResourceTier) {
    LOW(I18n.s(R.string.chat_af7e96), ResourceTier.LOW),       // 省电
    FAST(I18n.s(R.string.chat_8f1208), ResourceTier.MEDIUM),   // 中
    MAX(I18n.s(R.string.chat_64fe2c), ResourceTier.HIGH);      // 高

    companion object {
        /** Tier ordinal (as stored in settings) → speed. Out-of-range ordinals follow [ResourceTier.of]. */
        fun ofTier(ordinal: Int): SpeedLevel = ofTier(ResourceTier.of(ordinal))
        fun ofTier(tier: ResourceTier): SpeedLevel = entries.first { it.tier == tier }
        /** Labels in tier order (index i = tier ordinal i), for TierSlider / SegmentedRow. */
        val labels: List<String> get() = ResourceTier.entries.map { ofTier(it).label }
    }

    /** The tier ordinal to store in settings. */
    val tierOrdinal: Int get() = tier.ordinal
}

/**
 * pill toggles under the text field (HyperOS / iOS). On = HyperOS blue with white text,
 * off = grey; 32 dp high (3.1.2). Pure values so they can be unit-tested.
 */
object ComposerPillStyle {
    const val HEIGHT_DP = 36f
    const val DISABLED_ALPHA = 0.4f
    /** the small 「智能体」 pill in the card's top-left corner (same colours, smaller). */
    const val COMPACT_HEIGHT_DP = 32f
    /** 3.6.5 新输入框只有图标的圆钮（看得见的大小）。 */
    const val ICON_ONLY_DP = 38f
    /** 4.0.0 Beta6（U8）：输入框按钮的可点区域至少这么大（看得见的圆钮 / 胶囊仍是原尺寸）。 */
    const val TOUCH_DP = 44f
    const val ICON_ONLY_ICON_DP = 20f
    const val COMPACT_MIN_WIDTH_DP = 48f
    const val COMPACT_H_PADDING_DP = 12f
    // 3.1.2：输入框下方四个按钮（智能体、技能、速度、思考）统一尺寸——智能体 / 技能放大，速度 / 思考缩小。
    /** 速度、思考 pill 实际高度（[HEIGHT_DP] 保留作语音胶囊的参照）。 */
    const val PILL_HEIGHT_DP = 32f
    const val PILL_H_PADDING_DP = 12f
    const val PILL_MIN_WIDTH_DP = 48f
    const val COMPACT_ICON_DP = 15f
    const val PILL_ICON_DP = 15f
    const val COMPACT_FONT_SP = 13f
    const val PILL_FONT_SP = 13f
    /** 「+」附件按钮（3.1.2 放大：28 → 34 dp，图标 22 → 26 dp）。 */
    const val PLUS_SIZE_DP = 32f
    const val PLUS_ICON_DP = 24f
    // 取自主题令牌（不再写死颜色）；界面上由调用方传入当前主题的 accent / surfaceVariant / text。
    val ON_LIGHT = IrisLightColors.accent
    val ON_DARK = IrisDarkColors.accent
    val ON_TEXT = IrisLightColors.onAccent
    val OFF_LIGHT = IrisLightColors.surfaceVariant
    val OFF_DARK = IrisDarkColors.surfaceVariant
    val OFF_TEXT_LIGHT = IrisLightColors.text
    val OFF_TEXT_DARK = IrisDarkColors.text

    /** on = the theme's brand accent (was hard-coded blue while the send button followed the theme). */
    fun background(on: Boolean, dark: Boolean, accent: Color? = null, off: Color? = null): Color = when {
        on -> accent ?: if (dark) ON_DARK else ON_LIGHT
        else -> off ?: if (dark) OFF_DARK else OFF_LIGHT
    }


    fun content(on: Boolean, dark: Boolean, onAccent: Color? = null, offText: Color? = null): Color =
        if (on) (onAccent ?: ON_TEXT) else offText ?: if (dark) OFF_TEXT_DARK else OFF_TEXT_LIGHT
}

/**
 * One composer pill. [selected] = on (blue). [enabled] = false greys it out but it stays tappable
 * when [onDisabledClick] is given, so a tap can explain why (e.g. the model has no thinking).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ComposerPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    toggle: Boolean = true,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onDisabledClick: (() -> Unit)? = null,
    /** 智能体 / 技能 variant (3.1.2: same size as 速度 / 思考). */
    compact: Boolean = false,
    /** taps handled by the caller's own gesture (思考 long-press bar). */
    customGesture: Boolean = false,
    /** long-press (思考 opens its 低 中 高 bar); taps still go through the normal click. */
    onLongClick: (() -> Unit)? = null,
    /** 3.2.0: colour overrides (速度 is tinted by level instead of on / off). */
    bg: Color? = null,
    fg: Color? = null,
    /** 3.6.5 新输入框：false = 只显示图标的圆钮（关着的模式），开着时再展开出文字。 */
    showText: Boolean = true,
    /** 读屏用的名字（只显示图标时用）。 */
    label: String? = null,
) {
    val c = Iris.colors
    val dark = c.isDark
    val on = selected && enabled
    val interaction = remember { MutableInteractionSource() }
    val bgC by animateColorAsState(bg ?: ComposerPillStyle.background(on, dark, Iris.colors.accentFill, Iris.colors.surfaceVariant), motionSpec(IrisMotion.Color), label = "pillBg")
    val fgC by animateColorAsState(fg ?: ComposerPillStyle.content(on, dark, Iris.colors.onAccent, Iris.colors.text), motionSpec(IrisMotion.Color), label = "pillFg")
    val a = if (enabled) 1f else ComposerPillStyle.DISABLED_ALPHA
    val clickable = (enabled || onDisabledClick != null) && !customGesture
    val reduce = com.iris.localai.ui.theme.LocalReduceMotion.current
    // 4.0.0 Beta6（U8）：外层是透明的 44 dp 可点区域，里面才是看得见的圆钮 / 胶囊（按下反馈画在胶囊上）；
    // 开关打开时由调用方让 [showText] 变 true，胶囊平滑展开出文字。
    Box(
        modifier
            .heightIn(min = ComposerPillStyle.TOUCH_DP.dp)
            .widthIn(min = ComposerPillStyle.TOUCH_DP.dp)
            .semantics {
                if (toggle) {
                    role = Role.Switch
                    stateDescription = if (on) I18n.s(R.string.chat_9db7a8) else if (enabled) I18n.s(R.string.chat_9c5850) else I18n.s(R.string.chat_d1e4a7)
                }
                if (!showText) contentDescription = label ?: text
            }
            .then(
                if (onLongClick != null) Modifier.combinedClickable(
                    enabled = clickable,
                    interactionSource = interaction,
                    indication = null,
                    onLongClick = { if (enabled) onLongClick() else onDisabledClick?.invoke() },
                    onClick = { if (enabled) onClick() else onDisabledClick?.invoke() },
                ) else Modifier.clickable(
                    enabled = clickable,
                    interactionSource = interaction,
                    indication = null,
                    onClick = { if (enabled) onClick() else onDisabledClick?.invoke() },
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
    Row(
        Modifier
            .then(if (reduce) Modifier else Modifier.animateContentSize(IrisMotion.Snappy.size()))
            .then(
                if (showText) Modifier
                    .height((if (compact) ComposerPillStyle.COMPACT_HEIGHT_DP else ComposerPillStyle.PILL_HEIGHT_DP).dp)
                    .widthIn(min = (if (compact) ComposerPillStyle.COMPACT_MIN_WIDTH_DP else ComposerPillStyle.PILL_MIN_WIDTH_DP).dp)
                else Modifier.size(ComposerPillStyle.ICON_ONLY_DP.dp) // 3.6.5 第三包：新输入框圆钮大一点
            )
            .pressScale(interaction, 0.95f)
            .clip(IrisRadius.pillShape)
            .drawBehind { drawRect(bgC.copy(alpha = bgC.alpha * a)) }
            .indication(interaction, LocalIndication.current)
            .padding(horizontal = if (showText) (if (compact) ComposerPillStyle.COMPACT_H_PADDING_DP else ComposerPillStyle.PILL_H_PADDING_DP).dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) IrisSpace.XS else IrisSpace.XS, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, tint = fgC.copy(alpha = a), modifier = Modifier.size(if (!showText) ComposerPillStyle.ICON_ONLY_ICON_DP.dp else (if (compact) ComposerPillStyle.COMPACT_ICON_DP else ComposerPillStyle.PILL_ICON_DP).dp))
        if (showText) Text(text, style = IrisType.labelSmall.copy(fontSize = (if (compact) ComposerPillStyle.COMPACT_FONT_SP else ComposerPillStyle.PILL_FONT_SP).sp), color = fgC.copy(alpha = a), maxLines = 1)
        if (trailingIcon != null) Icon(trailingIcon, null, tint = fgC.copy(alpha = a * 0.7f), modifier = Modifier.size(ComposerPillStyle.PILL_ICON_DP.dp))
    }
    }
}
