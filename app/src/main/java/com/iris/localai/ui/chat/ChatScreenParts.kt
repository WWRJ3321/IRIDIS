package com.iris.localai.ui.chat

import androidx.compose.ui.draw.drawWithContent
import com.iris.localai.I18n
import com.iris.localai.memory.MemoryTarget
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisRadio
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisSpace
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
import com.iris.localai.ui.tour.tourTarget
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.chatScaled
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.ui.motion.motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// split out of ChatScreen.kt unchanged — empty state, 记住这条 dialog, queued bubble, menu texts.

@Composable
internal fun ChatEmptyState(
    modelName: String?,
    engine: EngineState,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    val appear = remember { Animatable(if (reduce) 1f else 0f) }
    // 3.6.7 第 3 包：背景行星绕 LOGO 转——LOGO 在根坐标里的中心报给 SolarAnchor。入场动画（整列上移 18dp、缩放）期间不报，
    // 免得背景中心跟着入场抖一下；入场结束再按最后的位置报一次（还没报过时先报，比默认位置近）。
    var logoCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    LaunchedEffect(Unit) {
        if (!reduce) appear.animateTo(1f, IrisMotion.enter())
        logoCoords?.let { reportSolarLogo(it) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding)
            .padding(horizontal = IrisDimens.space32)
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 18.dp.toPx()
                val s = 0.97f + 0.03f * appear.value
                scaleX = s; scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // the mark is decorative again (tap-to-load removed); it still breathes while a model loads.
        // 3.7.2（RJ 12-18）：原 3.2.0「连点 7 下」彩蛋取消——问候每 10 秒换一句，连点 5 下也换一句（标志照样转一圈），不再记进「找到的彩蛋」。
        val spin = remember { Animatable(0f) }
        var taps by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var lastTap by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var pokeN by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var poke by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        val lineSeed = remember { kotlin.random.Random.nextInt(1 shl 20) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        // 3.6.1 动态标志（HomeMotion）：出现时转着长出来，轻浮两下就停；点一下压扁再弹起
        val decorative = com.iris.localai.ui.motion.LocalDecorativeMotion.current
        val bloom = remember { Animatable(if (reduce) 1f else 0f) }
        val float = remember { Animatable(0f) }
        val squish = remember { Animatable(1f) }
        LaunchedEffect(Unit) {
            if (reduce) return@LaunchedEffect
            if (com.iris.localai.ui.splash.SplashHandoff.active) {
                // 开屏交接正把标志飞过来：不再长一次，等交接结束
                bloom.snapTo(1f)
                while (com.iris.localai.ui.splash.SplashHandoff.active) delay(50)
            } else bloom.animateTo(1f, IrisMotion.Bouncy.float())
            if (!decorative) return@LaunchedEffect
            repeat(HomeMotion.FLOAT_CYCLES) {
                float.animateTo(1f, IrisMotion.loop(HomeMotion.FLOAT_PERIOD_MS))
                float.animateTo(0f, IrisMotion.loop(HomeMotion.FLOAT_PERIOD_MS))
            }
        }
        // 3.5.0 第 2 包：标志放大到 62 dp（原 44 dp ×1.4），并把位置报给开屏交接；开屏飞过来之前先不画，免得两个叠在一起
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.iris.localai.ui.splash.SplashHandoff.target = null; com.iris.localai.ui.splash.SplashHandoff.targetCoords = null } }
        // 3.5.1（I-029）：标志改用 LM 渐变（ic_iris_mark_lm，与桌面图标、开屏收尾同一渐变），不再着单色
        androidx.compose.foundation.Image(
            painterResource(R.drawable.ic_iris_mark_lm), null,
            modifier = Modifier
                .padding(IrisSpace.XS)
                .size(com.iris.localai.ui.splash.SplashSpec.HOME_MARK_DP.dp)
                .onGloballyPositioned {
                    com.iris.localai.ui.splash.SplashHandoff.target = androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
                    com.iris.localai.ui.splash.SplashHandoff.targetCoords = it
                    logoCoords = it
                    if (appear.value >= 1f || com.iris.localai.ui.components.SolarAnchor.spot == null) reportSolarLogo(it)
                }
                // 3.7.0 新手引导：太阳系背景（长按空白处调位置）指着 LOGO
                .tourTarget(com.iris.localai.ui.tour.TourId.SOLAR)
                .graphicsLayer {
                    rotationZ = spin.value + (1f - bloom.value) * HomeMotion.BLOOM_FROM_DEG
                    val sc = (HomeMotion.BLOOM_FROM_SCALE + (1f - HomeMotion.BLOOM_FROM_SCALE) * bloom.value) * squish.value
                    scaleX = sc; scaleY = sc
                    translationY = -float.value * HomeMotion.FLOAT_DP.dp.toPx()
                    alpha = if (com.iris.localai.ui.splash.SplashHandoff.active) 0f else 1f
                }
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                    val now = System.currentTimeMillis()
                    if (!reduce) scope.launch { squish.snapTo(HomeMotion.SQUISH); squish.animateTo(1f, IrisMotion.Rebound.float()) }
                    taps = if (now - lastTap < HomeMotion.TAP_GAP_MS) taps + 1 else 1
                    lastTap = now
                    if (taps >= HomeMotion.ROTATE_TAPS) {
                        taps = 0
                        poke = com.iris.localai.ui.quips.IdleQuips.at(com.iris.localai.ui.quips.IdleQuips.pokes(), pokeN, lineSeed)
                        pokeN++
                        if (!reduce) scope.launch { spin.snapTo(0f); spin.animateTo(360f, IrisMotion.Gentle.float()) }
                    }
                }
                .pulse(engine is EngineState.Loading, min = 0.35f, periodMs = 1100),
        )
        Spacer(Modifier.height(com.iris.localai.ui.splash.SplashSpec.HOME_MARK_GAP_DP.dp))
        // 3.2.0 节日彩蛋：节日当天换成节日问候。
        val greet = remember { com.iris.localai.ui.quips.Holidays.greeting(java.time.LocalDate.now(), I18n.uiLang()) ?: I18n.s(R.string.chat_61295b) }
        // 3.7.2：没人碰时每 10 秒换一句（homeIdle，不含戳它的话）；连点 5 下说一句 pokes，计时重来，10 秒后回到轮换
        val idle = remember { com.iris.localai.ui.quips.IdleQuips.homeIdle() }
        LaunchedEffect(tick, pokeN) { delay(HomeMotion.ROTATE_MS); poke = null; tick++ }
        // 3.6.1：问候一个字一个字打出来（HomeMotion），碎碎念 / 节日问候也一样
        TypewriterGreeting(HomeMotion.line(greet, idle, tick, lineSeed, poke))
        GetStartedCard(engine)
    }
}

/** 3.6.7 第 3 包：把主页 LOGO 的中心与外接半径（根坐标，px）报给背景行星；LOGO 离开组合时不清空（背景保持最后的中心）。 */
private fun reportSolarLogo(c: androidx.compose.ui.layout.LayoutCoordinates) {
    if (!c.isAttached) return
    val b = c.boundsInRoot()
    if (b.width <= 0f || b.height <= 0f) return
    com.iris.localai.ui.components.SolarAnchor.report(b.center.x, b.center.y, maxOf(b.width, b.height) / 2f)
}

/**
 * 3.6.1 打字机问候：整句先按透明排好版（换行、居中都不跳），已打出的字逐个显色；光标是一条主色细竖线，
 * 画在下一个字的位置（不占排版宽度），打完闪三下消失。读屏一直读整句。系统关动画时直接整句。
 */
@Composable
private fun TypewriterGreeting(text: String) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    val end = remember(text) { HomeMotion.duration(text) + HomeMotion.CARET_BLINK_MS * 2 * HomeMotion.CARET_BLINKS }
    var elapsed by remember(text) { mutableLongStateOf(if (reduce) end else 0L) }
    LaunchedEffect(text, reduce) {
        if (reduce) { elapsed = end; return@LaunchedEffect }
        val start = androidx.compose.runtime.withFrameMillis { it }
        while (elapsed < end) androidx.compose.runtime.withFrameMillis { elapsed = (it - start).coerceAtMost(end) }
    }
    val n = HomeMotion.visible(text, elapsed).coerceAtMost(text.length)
    val caret = !reduce && HomeMotion.caret(text, elapsed)
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val shown = androidx.compose.ui.text.buildAnnotatedString {
        append(text.substring(0, n))
        if (n < text.length) {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent))
            append(text.substring(n))
            pop()
        }
    }
    val accent = c.accent
    Text(
        shown, style = IrisType.display, color = c.text, textAlign = TextAlign.Center,
        onTextLayout = { layout = it },
        modifier = Modifier.drawWithContent {
            drawContent()
            val l = layout ?: return@drawWithContent
            if (!caret) return@drawWithContent
            val r = runCatching { l.getCursorRect(n.coerceIn(0, l.layoutInput.text.length)) }.getOrNull() ?: return@drawWithContent
            val w = 2.dp.toPx()
            val inset = r.height * 0.14f
            drawRect(accent, androidx.compose.ui.geometry.Offset(r.left, r.top + inset), androidx.compose.ui.geometry.Size(w, r.height - inset * 2))
        },
    )
}

/** 3.0.0 Beta4：空对话页一步上手——没模型就一键下载本机推荐；r2 去掉「加载 X」（发消息时自动加载）。 */
@Composable
private fun GetStartedCard(engine: EngineState) {
    val vm: com.iris.localai.ui.models.ModelsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val models by vm.models.collectAsStateWithLifecycle()
    val hub by vm.hub.collectAsStateWithLifecycle()
    val settings by vm.settingsFlow.collectAsStateWithLifecycle()
    val rec = remember {
        val man = if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { android.os.Build.SOC_MANUFACTURER }.getOrNull() else null
        val soc = if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { android.os.Build.SOC_MODEL }.getOrNull() else android.os.Build.HARDWARE
        com.iris.localai.data.DeviceRecommend.pick(vm.totalRam(), com.iris.localai.data.DeviceRecommend.chip(man, soc))
    }
    val chatModels = remember(models) { models.filterNot { com.iris.localai.knowledge.KbEmbedModels.isEmbedFile(it.fileName) } }
    val step = com.iris.localai.data.GetStarted.step(
        installed = chatModels.size,
        ready = engine is EngineState.Ready,
        loading = engine is EngineState.Loading,
        failed = engine is EngineState.Failed,
        downloading = hub.active,
        hasRecommend = rec != null,
    )
    val target = remember(chatModels, settings.defaultModelFile, settings.lastModelFile) {
        chatModels.firstOrNull { it.fileName == settings.defaultModelFile }
            ?: chatModels.firstOrNull { it.fileName == settings.lastModelFile }
            ?: chatModels.firstOrNull()
    }
    androidx.compose.animation.AnimatedVisibility(visible = step != com.iris.localai.data.GetStarted.Step.NONE, enter = IrisMotion.riseIn(), exit = IrisMotion.sinkOut()) {
        Column(Modifier.padding(top = IrisDimens.space24), horizontalAlignment = Alignment.CenterHorizontally) {
          // r2：下载 → 下载中 → 重试 之间淡入淡出，不再瞬间换按钮。
          val rm = com.iris.localai.ui.theme.LocalReduceMotion.current
          androidx.compose.animation.AnimatedContent(step, transitionSpec = { if (rm) IrisMotion.none else IrisMotion.crossfade() }, contentAlignment = Alignment.Center, label = "getStarted") { step ->
            when (step) {
                com.iris.localai.data.GetStarted.Step.DOWNLOAD -> rec?.let { r ->
                    com.iris.localai.ui.components.IrisButton(
                        I18n.s(R.string.b4_gs_download, r.name, com.iris.localai.data.Format.bytes(r.sizeBytes)),
                        onClick = { vm.downloadCatalog(r) },
                    )
                }
                com.iris.localai.data.GetStarted.Step.DOWNLOADING -> {
                    com.iris.localai.ui.components.IrisButton(
                        I18n.s(R.string.b4_gs_downloading, rec?.takeIf { it.repoId == hub.repoId }?.name ?: hub.repoId.substringAfterLast('/')) + " · " + (hub.progress * 100).toInt() + "%",
                        onClick = { com.iris.localai.ui.models.DownloadNav.opener?.invoke() },
                        style = com.iris.localai.ui.components.IrisButtonStyle.Tonal,
                    )
                }
                com.iris.localai.data.GetStarted.Step.RETRY -> target?.let { m ->
                    com.iris.localai.ui.components.IrisButton(I18n.s(R.string.b4_gs_retry), onClick = { vm.loadNow(m) }, style = com.iris.localai.ui.components.IrisButtonStyle.Tonal)
                }
                com.iris.localai.data.GetStarted.Step.NONE -> Unit
                else -> Unit
            }
          }
            if (step == com.iris.localai.data.GetStarted.Step.DOWNLOAD) {
                com.iris.localai.ui.components.IrisButton(
                    I18n.s(R.string.b4_gs_more),
                    onClick = { com.iris.localai.ui.models.DownloadNav.opener?.invoke() },
                    style = com.iris.localai.ui.components.IrisButtonStyle.Text,
                    compact = true,
                )
            }
        }
    }
}

/** Seconds since the current load started, ticking once a second while loading. */
@Composable
fun loadingSeconds(engine: EngineState): Long {
    val since = (engine as? EngineState.Loading)?.since ?: return 0
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    return ((now - since) / 1000).coerceAtLeast(0)
}

/** 2.0.x: 「记住这条」 — the line to save (editable) and where it goes: 关于你 (USER.md) or 记住的事 (MEMORY.md). */
@Composable
internal fun RememberDialog(
    initial: String,
    suggested: MemoryTarget,
    onSave: (String, MemoryTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var target by remember { mutableStateOf(suggested) }
    IrisDialog(
        onDismiss = onDismiss, title = VersionText.REMEMBER, confirmText = I18n.s(R.string.chat_f7d9d3),
        confirmEnabled = text.isNotBlank(),
        onConfirm = { onSave(text, target); onDismiss() },
    ) {
        Column(Modifier.fillMaxWidth()) {
            androidx.compose.material3.OutlinedTextField(
                text, { text = it },
                minLines = 2, maxLines = 6,
                textStyle = IrisType.body.copy(color = Iris.colors.text),
                shape = IrisRadius.mediumShape,
                colors = com.iris.localai.ui.components.irisTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(IrisSpace.S))
            MemoryTarget.entries.forEach { t ->
                Row(
                    Modifier.fillMaxWidth().clip(IrisRadius.smallShape)
                        .clickable { target = t }.padding(vertical = IrisSpace.S, horizontal = IrisSpace.XS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IrisRadio(selected = target == t)
                    Spacer(Modifier.width(IrisSpace.S))
                    Text(t.label, style = IrisType.body, color = Iris.colors.text)
                }
            }
        }
    }
}

/** a message waiting to be answered (or read by the 智能体); tap cancels it. */
@Composable
internal fun QueuedBubble(q: QueuedMessage, modifier: Modifier = Modifier, onCancel: () -> Unit) {
    val c = Iris.colors
    Box(modifier.fillMaxWidth().padding(start = 52.dp), contentAlignment = Alignment.CenterEnd) {
        Column(horizontalAlignment = Alignment.End) {
            Box(
                Modifier
                    .clip(IrisRadius.bubbleShape)
                    .background(c.surfaceVariant.copy(alpha = 0.55f))
                    .clickable(onClickLabel = I18n.s(R.string.chat_9ad32d)) { onCancel() }
                    .padding(horizontal = IrisSpace.M, vertical = IrisSpace.S),
            ) {
                Text(q.text, style = IrisType.message.chatScaled(), color = c.textSecondary)
            }
            Row(Modifier.padding(top = IrisSpace.XS, end = IrisSpace.XS), verticalAlignment = Alignment.CenterVertically) {
                Icon(IrisIcons.Clock, null, tint = c.textTertiary, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(IrisSpace.XS))
                Text(
                    (if (q.forAgent) SendIntent.QUEUED_AGENT_LABEL else SendIntent.QUEUED_LABEL) + I18n.s(R.string.chat_6edc06),
                    style = IrisType.labelSmall, color = c.textTertiary,
                )
            }
        }
    }
}

/** the home model menu's single entry to the merged page (unit-tested). */
object ModelMenuText {
    val MODELS_AND_LOADING: String get() = I18n.s(R.string.chat_035516)
}

/**
 * 3.7.0 主页顶栏三区：右区按原尺寸贴右；中区按原尺寸放在顶栏正中（左右放不下时往没东西的一边让）；
 * 左区占中区左边剩下的地方（里面的胶囊 weight(fill = false) 自己缩）。中区空时左区一直到右区前 8 dp，和 3.6 一样。
 * 位置算法在 [TopZones.place]（纯函数，主页布局页的预览同一套）。
 */
@Composable
internal fun TopBarZones(
    start: @Composable () -> Unit,
    center: @Composable () -> Unit,
    end: @Composable () -> Unit,
    hasCenter: Boolean,
    hasEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { IrisDimens.space8.roundToPx() }
    androidx.compose.ui.layout.Layout(contents = listOf(start, center, end), modifier = modifier) { (s, c, e), cs ->
        val w = cs.maxWidth
        val free = cs.copy(minWidth = 0, minHeight = 0)
        val pe = e.firstOrNull()?.measure(free.copy(maxWidth = w))
        val ew = if (hasEnd) pe?.width ?: 0 else 0
        val pc = c.firstOrNull()?.measure(free.copy(maxWidth = (w - ew - 2 * gapPx).coerceAtLeast(0)))
        val cw = if (hasCenter) pc?.width ?: 0 else 0
        val cx = com.iris.localai.data.TopZones.centerX(w, cw, ew, gapPx, hasCenter, hasEnd)
        val startMax = com.iris.localai.data.TopZones.startMax(w, cx, ew, gapPx, hasCenter, hasEnd)
        val ps = s.firstOrNull()?.measure(free.copy(maxWidth = startMax.coerceAtLeast(0)))
        val h = maxOf(ps?.height ?: 0, pc?.height ?: 0, pe?.height ?: 0).coerceAtLeast(cs.minHeight)
        layout(w, h) {
            ps?.place(0, (h - ps.height) / 2)
            if (hasCenter) pc?.place(cx, (h - pc.height) / 2)
            if (hasEnd) pe?.place(w - ew, (h - pe.height) / 2)
        }
    }
}
