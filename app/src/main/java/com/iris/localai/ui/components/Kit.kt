package com.iris.localai.ui.components

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.LocalSolidBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisElevation
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.softShadow
import com.iris.localai.ui.theme.clipDraw
import com.iris.localai.ui.icons.IrisIcons

/*
 * design kit (Kimi-like): floating round buttons and pills with one soft shadow, 20 dp
 * cards, a top bar without a flat full-width strip. Screens compose these instead of styling
 * surfaces themselves.
 */

/** A round floating glass button holding one icon; presses scale to 0.96. */
@Composable
fun FloatingIconButton(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = IrisDimens.floatingButton,
    enabled: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = IrisDimens.iconMedium,
    onClick: () -> Unit,
) {
    val c = Iris.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(interaction, GlassTokens.PRESS_SCALE)
            .glassSurface(CircleShape)
            .pressTint(interaction, CircleShape)
            .clickable(interaction, null, enabled = enabled, role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription, tint = if (enabled) c.text else c.textTertiary,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** A fully rounded floating glass pill; clickable (press scale 0.96) when [onClick] is set. */
@Composable
fun IrisPill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    height: androidx.compose.ui.unit.Dp = IrisDimens.floatingButton,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(height)
            .then(if (onClick != null) Modifier.pressScale(interaction, GlassTokens.PRESS_SCALE) else Modifier)
            .glassSurface(IrisRadius.full)
            .then(if (onClick != null) Modifier.pressTint(interaction, IrisRadius.full).clickable(interaction, null, onClickLabel = onClickLabel, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * press feedback for rounded glass controls without a ripple (the default indication drew
 * a square highlight on the pill): a slight content-colour tint drawn in the control's own shape.
 */
@Composable
fun Modifier.pressTint(interaction: androidx.compose.foundation.interaction.InteractionSource, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val tintColor = Iris.colors.text
    val pressed by interaction.collectIsPressedAsState()
    val a by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.07f else 0f, IrisMotion.Quick.float(), label = "pressTint")
    return this.drawWithContent {
        drawContent()
        if (a > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), tintColor.copy(alpha = a))
    }
}

/** A rounded card resting on the page: 20 dp continuous corners, soft shadow in light theme. */
@Composable
fun IrisCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Iris.colors
    // 柔光: solid neutral card — opaque, no shadow, 0.5 dp low-contrast hairline.
    val soft = softStyle()
    Column(
        modifier
            .fillMaxWidth()
            .softShadow(if (c.isDark || soft) IrisElevation.none else IrisElevation.card, IrisRadius.largeShape, c.isDark)
            // clip drawing only. A real clip makes Compose hit-test every touch against the
            // continuous-corner path (Path.op with a 0.01 px probe); past ~8192 px down a tall card
            // that probe vanishes in float precision and taps are dropped (MCP tools after #20).
            .background(c.surfaceElevated, IrisRadius.largeShape)
            .clipDraw(IrisRadius.largeShape)
            // 3.4.0：暗色下卡片也描一道细边，和页面底色分得开
            .then(if (soft || c.isDark) Modifier.border(MatteGlass.HAIRLINE_DP.dp, MatteGlass.hairline(c.isDark), IrisRadius.largeShape) else Modifier),
        content = content,
    )
}

/**
 * Secondary-page top bar: a floating round glass back button, a centred title ([titleModifier]
 * lets the scaffold fade it in as the large title scrolls away) and the page's actions grouped in
 * one glass pill (drawn only when there are actions; a lone icon is a 44 dp circle). The title
 * sits in a matching glass pill (2.2.11). A light background fade sits behind them (2.2.13).
 */
@Composable
fun IrisTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    stripAlpha: () -> Float = { 0f },
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Iris.colors
    // no background band behind the bar (no strip / scrim): only the floating glass back
    // button, the title and the glass action pill sit over the content. [stripAlpha] is ignored.
    // the centred title sits in a frosted glass pill (same height / glass as the back circle)
    // so content scrolling underneath never collides with the title text. Its side inset follows
    // the wider of the back circle and the action pill, keeping the three groups symmetric.
    val density = androidx.compose.ui.platform.LocalDensity.current
    var actionsWidth by remember { mutableStateOf(0.dp) }
    val sideInset = maxOf(IrisDimens.floatingButton, actionsWidth) + IrisDimens.space8
    Box(modifier.fillMaxWidth()) {
        // light top fade (page background → transparent, status bar + ~56 dp) so content that
        // scrolls under the back button and title pill reads as fading out instead of colliding with them.
        // 纯色背景: a plain bar in the page colour instead of the fade.
        // 柔光 has no blur, so the fade let scrolled text show through the title — solid
        // opaque bar there too (as 2.4.6 looked, where the glass blur hid it).
        // 3.0.1 r3 简约: the back circle and title pill are opaque, so no band under them — only the
        // status bar is covered (plus a short fade); content scrolls freely between the pills.
        // 3.0.1 r4 简约曾完全不画遮罩；3.2.3 vc330 改成实心顶栏 + 底边渐隐；
        // 3.2.5：用户觉得那层白色遮罩奇怪，简约恢复为不画任何遮罩，只有返回键和标题胶囊浮在内容上。
        // 4.0.0 Beta6（U2）：柔光加一层极淡的顶部羽化——只盖状态栏 + [SoftTopFadeSpec.EXTRA_DP]，页面底色由实到透明，
        // 内容滚到返回键和标题胶囊之间不再硬切穿过；不是 3.2.x 那种整条白色遮罩。
        if (softStyle()) SoftTopFade(c.background)
        else if (LocalSolidBackground.current) Box(Modifier.matchParentSize().background(c.background))
        else Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to c.background.copy(alpha = 0.92f), 0.55f to c.background.copy(alpha = 0.6f), 1f to c.background.copy(alpha = 0f),
                ),
            ),
        )
        // 3.5.5：标题胶囊在模型加载时自己展开显示进度（TitleLoadPill），可以向下长高，所以栏改成最小高度、顶对齐。
        val barPad = (IrisDimens.topBarHeight + IrisDimens.space8 - IrisDimens.floatingButton) / 2
        Box(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = IrisDimens.topBarHeight + IrisDimens.space8).padding(horizontal = IrisDimens.space16),
            contentAlignment = Alignment.TopCenter,
        ) {
            TitleLoadPill(title, Modifier.padding(top = barPad).padding(horizontal = sideInset).then(titleModifier))
            Row(Modifier.fillMaxWidth().padding(top = barPad), verticalAlignment = Alignment.CenterVertically) {
                FloatingIconButton(IrisIcons.ArrowLeft, I18n.s(R.string.components_5f4112), onClick = onBack)
                Spacer(Modifier.weight(1f))
                var hasActions by remember { mutableStateOf(false) }
                CompositionLocalProvider(LocalPressableIconSize provides IrisDimens.floatingButton) {
                    Row(
                        Modifier
                            .then(
                                if (hasActions) Modifier.height(IrisDimens.floatingButton).widthIn(min = IrisDimens.floatingButton)
                                    .glassSurface(IrisRadius.full) else Modifier,
                            )
                            .onSizeChanged {
                                hasActions = it.width > 0 && it.height > 0
                                actionsWidth = with(density) { it.width.toDp() }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        content = actions,
                    )
                }
            }
        }
    }
}

/** 4.0.0 Beta6（U2）：柔光顶栏下的羽化（纯常量，单测）。 */
object SoftTopFadeSpec {
    /** 状态栏以下再延伸这么多（dp）。 */
    const val EXTRA_DP = 24
    /** 最上沿的不透明度。 */
    const val TOP_ALPHA = 0.92f
}

@Composable
private fun SoftTopFade(page: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier.fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to page.copy(alpha = SoftTopFadeSpec.TOP_ALPHA), 0.6f to page.copy(alpha = 0.55f), 1f to page.copy(alpha = 0f),
                ),
            )
            .statusBarsPadding()
            .height(SoftTopFadeSpec.EXTRA_DP.dp),
    )
}
