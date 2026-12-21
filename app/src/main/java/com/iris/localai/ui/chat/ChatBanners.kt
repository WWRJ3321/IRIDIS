package com.iris.localai.ui.chat

import com.iris.localai.I18n
import com.iris.localai.engine.load.SlowLoadHint
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.glass.GlassBackdrop
import com.iris.localai.ui.motion.RollingText
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.util.diagnostics.Activity
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Eject
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.snap
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.iris.localai.R
import com.iris.localai.data.Role
import com.iris.localai.data.LocalModel
import com.iris.localai.ui.components.floatingSurface
import com.iris.localai.ui.components.glassSurface
import com.iris.localai.ui.components.glassBackdrop
import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.EngineState
import com.iris.localai.server.ApiService
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.pulse
import com.iris.localai.ui.glass.GlassStyle
import com.iris.localai.ui.glass.glass
import com.iris.localai.ui.glass.glassSource
import com.iris.localai.ui.glass.rememberGlassBackdrop
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.ui.motion.motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// split out of ChatScreen.kt unchanged — banners and the activity indicator over the chat.

/**
 * a GPU load past [com.iris.localai.engine.load.SlowLoadHint.NOTICE_SECS] explains the wait and
 * offers 「改用 CPU」 (applied by reloading as soon as the running load returns).
 */
@Composable
internal fun SlowLoadBanner(engine: EngineState, backdrop: GlassBackdrop, onUseCpu: () -> Unit) {
    val c = Iris.colors
    val loading = engine as? EngineState.Loading
    val secs = loadingSeconds(engine)
    val text = loading?.takeIf { it.applyingTier == null }?.let { SlowLoadHint.notice(it.backend, secs) }
    var lastText by remember { mutableStateOf(text) }
    if (text != null) lastText = text
    var dismissedFor by remember { mutableStateOf<Long?>(null) }
    val visible = text != null && dismissedFor != loading?.since
    AnimatedVisibility(visible = visible, enter = fadeIn(IrisMotion.enter()), exit = fadeOut(IrisMotion.standard())) {
        // 2.0.x: one compact card — text, 「改用 CPU」, and × (was two text buttons under the text).
        BannerCard(backdrop, Modifier.padding(bottom = IrisDimens.space8).fillMaxWidth()) {
            Text(lastText.orEmpty(), style = IrisType.secondary, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IrisButton(SlowLoadHint.ACTION, { dismissedFor = loading?.since; onUseCpu() }, style = IrisButtonStyle.Text, compact = true)
            PressableIcon(Icons.Outlined.Close, I18n.s(R.string.ui_b15d91), size = 40.dp, iconSize = IrisDimens.iconSmall, tint = c.textTertiary) { dismissedFor = loading?.since }
        }
    }
}

/**
 * 2.0.x: the one look of the cards that float above the composer (slow-load hint, notices):
 * frosted, continuous corners, hairline border, info icon, the same padding.
 */
@Composable
internal fun BannerCard(
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val c = Iris.colors
    val shape = IrisRadius.bubbleShape
    Row(
        modifier
            .glass(backdrop, shape, GlassStyle(tint = c.glassTintOpaque))
            .border(IrisDimens.hairline, c.outline.copy(alpha = 0.5f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick, onClickLabel = I18n.s(R.string.chat_c335e9)) else Modifier)
            .padding(start = IrisDimens.space12, end = IrisDimens.space12, top = IrisDimens.space8, bottom = IrisDimens.space8)
            .heightIn(min = IrisDimens.space32),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Info, null, tint = c.accent, modifier = Modifier.size(IrisDimens.iconSmall + 2.dp))
        Spacer(Modifier.size(IrisDimens.space8))
        content()
    }
}

/**
 * 1.10.9 / 1.10.10: one small line right above the composer saying what the model is doing
 * (加载 / 预填充 / 思考 / 编写工具调用 / 运行工具 / 生成回答) and for how long. The phase crossfades
 * in place (no slide, no size jump), the seconds roll like an odometer in tabular figures, and a
 * phase must hold for [ActivityText.DWELL_MS] before it replaces the shown one, so quick flips
 * never flicker. While a model loads it carries 「取消」.
 */
@Composable
internal fun ActivityIndicator(
    engine: EngineState, activity: Activity?, backdrop: GlassBackdrop, onCancelLoad: () -> Unit, modifier: Modifier = Modifier,
    /** 3.5.4 第 2 包：放在输入框右上的小胶囊——加载时只写「加载中…」，不放闲言碎语。 */
    compact: Boolean = false,
) {
    val c = Iris.colors
    val loading = engine as? EngineState.Loading
    val target: String? = when {
        loading != null -> if (loading.applyingTier != null) I18n.s(R.string.chat_213e62) else if (compact) I18n.s(R.string.mon351_loading) else loading.model.displayName // Beta3：去掉「正在加载」
        else -> activity?.label
    }
    val since = loading?.since ?: activity?.since ?: 0L
    // Debounced phase: the first one shows at once, later ones only once they held a moment.
    var shown by remember { mutableStateOf(target) }
    var shownSince by remember { mutableLongStateOf(since) }
    LaunchedEffect(target, since) {
        if (target != null && shown != null && target != shown) delay(Activity.DWELL_MS)
        shown = target; shownSince = since
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(shown != null) { while (shown != null) { now = System.currentTimeMillis(); delay(250) } }
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    val tnum = IrisType.caption.copy(fontFeatureSettings = "tnum")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(visible = shown != null, enter = fadeIn(IrisMotion.enter()), exit = fadeOut(IrisMotion.standard())) {
            Row(
                Modifier
                    // RJ 23:24：叠在输入框左上时用实底+细边（不透出后面的聊天文字），和上下文胶囊同高
                    .then(
                        if (compact) Modifier.clip(IrisRadius.pillShape).background(c.surface).border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), IrisRadius.pillShape)
                        else Modifier.glass(backdrop, IrisRadius.pillShape, GlassStyle(tint = Iris.colors.glassTintOpaque)),
                    )
                    .padding(start = IrisSpace.S, end = if (loading != null && loading.applyingTier == null) IrisSpace.XS else IrisSpace.S)
                    .heightIn(min = if (compact) TrayCapsule.HEIGHT_DP.dp else 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).pulse(true, min = 0.35f, periodMs = 1200).clip(CircleShape).background(c.accent))
                Spacer(Modifier.size(8.dp))
                androidx.compose.animation.AnimatedContent(
                    targetState = last.orEmpty(),
                    transitionSpec = { fadeIn(IrisMotion.enter()) togetherWith fadeOut(IrisMotion.standard()) using androidx.compose.animation.SizeTransform(clip = false) },
                    label = "activityLabel",
                ) { l -> Text(l, style = tnum, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                val pct = loading?.progress?.takeIf { it > 0.01f && it < 1f }?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                val secs = ((now - shownSince) / 1000).coerceAtLeast(0)
                val tail = pct + if (secs >= 2) I18n.s(R.string.chat_8f0d77, secs) else ""
                if (tail.isNotEmpty()) RollingText(tail, style = tnum, color = c.textTertiary)
                if (loading != null && loading.applyingTier == null) {
                    Spacer(Modifier.size(4.dp))
                    // Fits the 22 dp capsule (a 36 dp IrisButton overflowed the fixed-height row).
                    Text(
                        I18n.s(R.string.chat_625fb2), style = IrisType.caption, color = c.accent,
                        modifier = Modifier.clip(IrisRadius.pillShape).clickable(onClickLabel = I18n.s(R.string.chat_6e60d2), onClick = onCancelLoad)
                            .padding(horizontal = IrisSpace.S, vertical = IrisSpace.XS),
                    )
                }
            }
        }
        // Beta3：加载时右边空着的地方放闲言碎语
        if (!compact && loading != null && loading.applyingTier == null) {
            Spacer(Modifier.size(IrisSpace.S))
            com.iris.localai.ui.quips.IdleQuip(com.iris.localai.ui.quips.IdleQuips.Scene.LOAD, active = true, modifier = Modifier.weight(1f))
        }
    }
}

/** Dismissible notice above the composer; keeps showing the last text while it animates out. */
/** one-time 「已切回普通对话，是否换回原模型 X？」 with a 换回 action; leaves by itself after a few seconds. */
@Composable
internal fun ModelRestoreBanner(model: LocalModel?, backdrop: GlassBackdrop, onBack: () -> Unit, onDismiss: () -> Unit) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    var last by remember { mutableStateOf(model) }
    if (model != null) last = model
    LaunchedEffect(model) { if (model != null) { kotlinx.coroutines.delay(8_000L); onDismiss() } }
    AnimatedVisibility(
        visible = model != null,
        enter = if (reduce) androidx.compose.animation.EnterTransition.None else IrisMotion.riseIn(),
        exit = if (reduce) androidx.compose.animation.ExitTransition.None else IrisMotion.sinkOut(),
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = IrisDimens.space8), contentAlignment = Alignment.Center) {
            BannerCard(backdrop, Modifier.widthIn(max = 520.dp), onClick = onDismiss) {
                Text(I18n.s(R.string.mr234_hint, last?.displayName.orEmpty()), style = IrisType.secondary, color = c.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                IrisButton(I18n.s(R.string.mr234_back), onBack, style = IrisButtonStyle.Text, compact = true)
            }
        }
    }
}

@Composable
internal fun NoticeBanner(notice: String?, backdrop: GlassBackdrop, onDismiss: () -> Unit) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    var last by remember { mutableStateOf(notice) }
    if (notice != null) last = notice
    // iOS-style toast — centred, wraps its text, opaque frosted card with continuous
    // corners and a soft shadow; springs up from below with a slight scale, and leaves by itself
    // after a few seconds (longer for longer text). Tap to close earlier.
    LaunchedEffect(notice) {
        if (notice != null) {
            kotlinx.coroutines.delay((3_500L + notice.length * 60L).coerceAtMost(9_000L))
            onDismiss()
        }
    }
    Box(Modifier.fillMaxWidth().padding(bottom = IrisDimens.space8), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = notice != null,
            enter = if (reduce) fadeIn(snap()) else
                fadeIn(IrisMotion.FadeIn.float()) +
                    scaleIn(IrisMotion.Bouncy.float(), initialScale = 0.88f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) +
                    slideInVertically(IrisMotion.Bouncy.offset()) { it / 2 },
            exit = if (reduce) fadeOut(snap()) else
                fadeOut(IrisMotion.FadeOut.float()) +
                    scaleOut(IrisMotion.FadeOut.float(), targetScale = 0.94f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)),
        ) {
            BannerCard(backdrop, Modifier.widthIn(max = 520.dp), onClick = onDismiss) {
                Text(last.orEmpty(), style = IrisType.secondary, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis) // Beta4：横幅最多 2 行
            }
        }
    }
}

/** 输入框左上叠放的两颗小胶囊（状态 / 上下文）统一尺寸。 */
internal object TrayCapsule { const val HEIGHT_DP = 28 }
