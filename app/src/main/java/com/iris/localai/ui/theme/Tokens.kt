package com.iris.localai.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design tokens. Every screen pulls spacing, radii, type and motion from here so the app
 * reads as one product. Change a value here, not at the call site.
 */

/**
 * design scale — the only sizes screens may use (IrisDesignScale is unit-tested):
 *  · type 5 levels [IrisFontSize]: 28 / 20 / 16 / 14 / 12 sp
 *  · spacing [IrisSpace]: 4 / 8 / 12 / 16 / 24 dp
 *  · corners [IrisCorner]: 12 / 20 / 28 dp
 */
object IrisFontSize {
    val XL = 28.sp
    val L = 20.sp
    val M = 16.sp
    val S = 14.sp
    val XS = 12.sp
}

object IrisSpace {
    val XS = 4.dp
    val S = 8.dp
    val M = 12.dp
    val L = 16.dp
    val XL = 24.dp
}

object IrisCorner {
    val S = 12.dp
    val M = 20.dp
    val L = 28.dp
}

/**
 * 4.0.0 Beta6（U3）：线条粗细与布局间距分开。以前描边借用 [IrisDimens.space2]（= 4 dp 间距），进度环、单选圈、
 * 思考竖线都粗得发笨；描边一律从这里取。
 */
object IrisStroke {
    /** 发丝线：分割线、卡片描边。 */
    val Hairline = 0.5.dp
    /** 细线：次要描边。 */
    val Thin = 1.5.dp
    /** 标准线：单选圈、思考竖线、选中圈。 */
    val Medium = 2.dp
    /** 进度环。 */
    val Ring = 2.dp
}

/** the allowed values, for tests and the literal-normalising script. */
object IrisDesignScale {
    val FONT_SP = listOf(28f, 20f, 16f, 14f, 12f)
    val SPACE_DP = listOf(4f, 8f, 12f, 16f, 24f)
    val CORNER_DP = listOf(12f, 20f, 28f)
    /** Nearest allowed value (ties go to the smaller one). */
    fun nearest(v: Float, scale: List<Float>): Float = scale.sortedWith(compareBy<Float>({ kotlin.math.abs(it - v) }, { it })).first()
}

/** Spacing (2.5.0: every value on the 4 / 8 / 12 / 16 / 24 scale; legacy names kept as aliases). */
object IrisDimens {
    val screenMargin = IrisSpace.L
    /** was 2 dp; snapped to the 4 dp step. */
    val space2 = IrisSpace.XS
    val space4 = IrisSpace.XS
    /** was 6 dp. */
    val space6 = IrisSpace.S
    val space8 = IrisSpace.S
    val space12 = IrisSpace.M
    val space16 = IrisSpace.L
    /** was 20 dp. */
    val space20 = IrisSpace.XL
    val space24 = IrisSpace.XL
    /** was 32 dp; the largest gap is now 24 dp. */
    val space32 = IrisSpace.XL

    /** Horizontal inset of page content (titles, descriptions, groups' outer edge). */
    val pageGutter = IrisSpace.XL
    /** Horizontal inset of grouped cards from the screen edge. */
    val groupGutter = IrisSpace.L
    /** Inner horizontal padding of rows inside a group (1.8.0: 16 → 20, HyperOS). */
    val rowPadding = IrisSpace.L
    /** Vertical padding of a row (1.8.0: 12 → 15, generous HyperOS rows). */
    val rowVerticalPadding = IrisSpace.M
    val rowMinHeight = 56.dp
    /** Minimum accessible touch target. */
    val touchTarget = 48.dp

    val iconSmall = 16.dp
    val iconMedium = 20.dp
    val iconLarge = 22.dp

    val topBarHeight = 56.dp
    /** floating circular top-bar buttons and the chat model pill. */
    val floatingButton = 44.dp
    /** home top bar — round buttons and the model pill share one 48 dp height. */
    val topBarControl = 46.dp // 3.4.3：40 → 46（只用于对话页顶栏）
    /** 3.4.3：对话页顶栏圆钮图标 / 角色胶囊头像（随 46 dp 按 ×1.15 放大）。 */
    val topBarIcon = 23.dp
    val topBarAvatar = 32.dp
    /** Height reserved for the large page title under the top bar (HyperOS / iOS large title). */
    val largeTitleHeight = 64.dp
    val drawerWidth = 304.dp
    val messageMaxWidth = 840.dp
    val hairline = 0.5.dp
    /** the row above the composer holding the activity indicator and the context meter. */
    val activityRowHeight = 28.dp
}

/**
 * Corner radii. 1.8.0 (HyperOS 75% / iOS 25%): larger radii and continuous (smoothed) corners
 * via [SmoothRoundedShape]; the pill stays a true semicircle.
 */
object IrisRadius {
    /** Corner smoothing of every continuous shape (0 = plain circle, iOS ≈ 0.6). */
    const val SMOOTHING = 0.6f

    val small = IrisCorner.S
    /** was 16 dp; the scale is 12 / 20 / 28. */
    val medium = IrisCorner.S
    /** cards, grouped settings and floating menus (Kimi-like 20 dp; was 24). */
    val large = IrisCorner.M
    /** was 22 dp. */
    val bubble = IrisCorner.M
    val composer = IrisCorner.L
    /** was 30 dp. */
    val sheet = IrisCorner.L
    val dialog = IrisCorner.L

    /** 4.0.0 Beta6（U3 / U4）：徽章、行内代码的小圆角。 */
    val xs = 6.dp
    val xsShape = RoundedCornerShape(xs)

    val smallShape = smoothShape(small)
    val mediumShape = smoothShape(medium)
    val largeShape = smoothShape(large)
    val bubbleShape = smoothShape(bubble)
    val composerShape = smoothShape(composer)
    val dialogShape = smoothShape(dialog)
    val pillShape = RoundedCornerShape(50)
    /** alias of the radius scale 12 / 16 / 20 / full. */
    val full = pillShape
    /** About-page app icon (iOS icon ratio ≈ 22% of 72 dp). */
    val appIconShape = smoothShape(IrisCorner.M)
}

/**
 * elevation scale for the soft, low-contrast shadows of floating surfaces (top-bar buttons,
 * cards, menus). Use [com.iris.localai.ui.theme.softShadow] rather than raw `shadow(...)`.
 */
object IrisElevation {
    val none = 0.dp
    /** Cards resting on the page. */
    val card = 3.dp
    /** Floating top-bar buttons and pills. */
    val floating = 6.dp
    /** Menus and popovers. */
    val menu = 12.dp
}

/** fixed category colours for charts (storage breakdown etc.), the same in light and dark. */
object IrisChartColors {
    val violet = androidx.compose.ui.graphics.Color(0xFF8E7CF0)
    val teal = androidx.compose.ui.graphics.Color(0xFF30B0C7)
    val green = androidx.compose.ui.graphics.Color(0xFF5AC17A)
    val coral = androidx.compose.ui.graphics.Color(0xFFEF7C74)
    val grey = androidx.compose.ui.graphics.Color(0xFF9AA3AE)
    val orange = androidx.compose.ui.graphics.Color(0xFFFF8A3D)
}

/**
 * Type scale. Colour is applied at the call site from [Iris.colors].
 * HyperOS-sized rows (17 sp title / 14 sp summary), a bold large page title, and
 * SF-like weights (semibold titles, medium labels, slightly tightened large sizes).
 */
object IrisType {
    /** Large left-aligned page title that collapses into the top bar. */
    val largeTitle = TextStyle(fontSize = IrisFontSize.XL, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
    /** Empty-state headline, About title. */
    val display = TextStyle(fontSize = IrisFontSize.L, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
    /** Page and sheet titles (the collapsed, centred top-bar title). */
    val title = TextStyle(fontSize = IrisFontSize.L, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    /** Chat top bar model name. */
    val titleSmall = TextStyle(fontSize = IrisFontSize.M, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    /** Chat message text. */
    val message = TextStyle(fontSize = IrisFontSize.M, lineHeight = 25.sp)
    /** Primary text of a list row (HyperOS ≈ 17 sp). */
    val row = TextStyle(fontSize = IrisFontSize.M, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    /** Summary line under a row title (HyperOS ≈ 14 sp, grey). */
    val rowSummary = TextStyle(fontSize = IrisFontSize.S, lineHeight = 19.sp)
    /** Emphasised list text (model names, drawer). */
    val rowStrong = TextStyle(fontSize = IrisFontSize.M, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    /** 3.0.1: the current crumb of a breadcrumb — same size as the others, only heavier. */
    val crumbStrong = TextStyle(fontSize = IrisFontSize.S, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = IrisFontSize.M, lineHeight = 22.sp)
    /** Descriptions, secondary explanations, footnotes under groups. */
    val secondary = TextStyle(fontSize = IrisFontSize.S, lineHeight = 20.sp)
    val label = TextStyle(fontSize = IrisFontSize.S, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    val labelSmall = TextStyle(fontSize = IrisFontSize.XS, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    /** Small grey header above a group. */
    val sectionHeader = TextStyle(fontSize = IrisFontSize.S, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    /** Segmented control labels. */
    val segment = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    /** Subtitles under row titles, meta lines. */
    val caption = TextStyle(fontSize = IrisFontSize.XS, lineHeight = 17.sp)
    val micro = TextStyle(fontSize = IrisFontSize.XS, lineHeight = 14.sp)
    /** chat model pill — bold model name and the small engine/status line under it. */
    val pillTitle = TextStyle(fontSize = IrisFontSize.M, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold) // 3.4.3：14 → 16 sp（只用于对话页顶栏胶囊）
    /** compact menu rows (model menu). */
    val menuItem = TextStyle(fontSize = IrisFontSize.S, lineHeight = 19.sp)
    val menuItemSelected = TextStyle(fontSize = IrisFontSize.S, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    /** voice-mode spoken reply. */
    val voiceReply = TextStyle(fontSize = IrisFontSize.L, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
    /** Markdown inside replies — same body metrics as [message], so streaming plain text
     *  and the finished Markdown never change line height. */
    // 4.0.0 Beta6（U4）：标题字阶拉开——H1 22 / H2 19 / H3 17 sp（以前 H1 与 H2 同大、H3 与正文同大）。
    val mdH1 = TextStyle(fontSize = MdScale.H1_SP.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp)
    val mdH2 = TextStyle(fontSize = MdScale.H2_SP.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val mdH3 = TextStyle(fontSize = MdScale.H3_SP.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val mono = TextStyle(fontSize = IrisFontSize.S, lineHeight = 20.sp, fontFamily = FontFamily.Monospace)
    val monoSmall = TextStyle(fontSize = IrisFontSize.XS, lineHeight = 18.sp, fontFamily = FontFamily.Monospace)
}

/** 4.0.0 Beta6（U4）：回复里 Markdown 的字阶与块间距（纯常量，单测）。 */
object MdScale {
    const val H1_SP = 22f
    const val H2_SP = 19f
    const val H3_SP = 17f
    const val BODY_SP = 16f
    /** 段落 / 块之间。 */
    const val BLOCK_GAP_DP = 10f
    /** 代码块、表格、引用块上下多留的空。 */
    const val BLOCK_AIR_DP = 4f
    /** 标题上方：H1/H2、H3 及以下。 */
    const val HEAD_TOP_DP = 14f
    const val HEAD_TOP_SMALL_DP = 8f
}

/** True when the user turned animations off (developer options / accessibility "remove animations"). */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Reads the system animator switch once per theme composition. */
fun systemAnimationsDisabled(): Boolean = !ValueAnimator.areAnimatorsEnabled()

@Composable
fun reduceMotion(): Boolean = LocalReduceMotion.current
