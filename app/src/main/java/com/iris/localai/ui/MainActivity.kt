package com.iris.localai.ui
import androidx.compose.foundation.text.selection.SelectionContainer

import com.iris.localai.BuildConfig
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.UpdateNotes
import com.iris.localai.service.GenerationService
import com.iris.localai.ui.agent.AgentSettingsPage
import com.iris.localai.ui.agent.BrowserPage
import com.iris.localai.ui.agent.FilesPage
import com.iris.localai.ui.agent.KbEditorRoute
import com.iris.localai.ui.agent.KnowledgePage
import com.iris.localai.ui.agent.McpPage
import com.iris.localai.ui.agent.MemoryListPage
import com.iris.localai.ui.character.CharactersPage
import com.iris.localai.ui.files.AppFilesPage
import com.iris.localai.ui.glass.GlassPolicy
import com.iris.localai.ui.imagegen.ImageGenScreen
import com.iris.localai.ui.models.DownloadModelsScreen
import com.iris.localai.ui.models.DownloadNav
import com.iris.localai.ui.models.ModelGuideNav
import com.iris.localai.ui.models.ModelGuidePage
import com.iris.localai.ui.settings.AppearancePage
import com.iris.localai.ui.settings.ContextMemoryPage
import com.iris.localai.ui.settings.DevContextMemoryPage
import com.iris.localai.ui.settings.DeveloperPage
import com.iris.localai.ui.settings.DownloadSourcePage
import com.iris.localai.ui.settings.LanguagePage
import com.iris.localai.ui.settings.LicenseTextRoute
import com.iris.localai.ui.settings.LicensesPage
import com.iris.localai.ui.settings.PerformancePage
import com.iris.localai.ui.settings.ResourceDiagnosticsPage
import com.iris.localai.ui.settings.StoragePage
import com.iris.localai.ui.settings.TierProfilesPage
import com.iris.localai.ui.theme.IrisPalette
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisStyle
import com.iris.localai.ui.tour.LocalTour
import com.iris.localai.ui.tour.TourController
import com.iris.localai.ui.tour.TourLogic
import com.iris.localai.ui.tour.TourOverlay
import com.iris.localai.ui.tour.TourScreen
import com.iris.localai.ui.welcome.WelcomeScreen
import com.iris.localai.ui.whatsnew.UpdateNotesSheet
import com.iris.localai.util.diagnostics.CrashReporter
import com.iris.localai.ui.theme.IrisDimens
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iris.localai.IrisApp
import com.iris.localai.server.ApiService
import com.iris.localai.ui.chat.ChatScreen
import com.iris.localai.ui.chat.ChatViewModel
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.models.ModelsScreen
import com.iris.localai.ui.settings.AboutPage
import com.iris.localai.ui.settings.ApiPage
import com.iris.localai.ui.settings.GenerationPage
import com.iris.localai.ui.settings.SettingsHome
import com.iris.localai.ui.settings.SettingsPage
import com.iris.localai.ui.settings.SettingsViewModel
import com.iris.localai.ui.settings.VoicePage
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.motion.motion
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.IrisTheme
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.ui.theme.systemAnimationsDisabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow

/** Top-level destinations. A tiny back stack is enough for this app's shallow navigation. */
private enum class Route { APPEARANCE, LANGUAGE, CHAT, MODELS, SETTINGS, GENERATION, VOICE, API, ABOUT, DIAGNOSTICS, CONTEXT, PERFORMANCE, TIER_PROFILES, AGENT, MEMORY, BROWSER, FILES, STORAGE, DEVELOPER, IMAGEGEN, APP_FILES, DEV_CONTEXT, DOWNLOAD_MODELS, CHARACTERS,
    /** 上下文、记忆和知识库 › 记忆列表 / 知识库 as real routes (push / pop animation like every subpage). */
    MEMORY_LIST, KNOWLEDGE,
    /** 4.0.0：设置 › 组件下载 */
    COMPONENTS,
    /** 4.0.0 Beta2：工坊 */
    WORKSHOP,
    /** 4.0.0 Beta4：工坊 › 小游戏 */
    MINI_GAMES,
    /** 智能体 › MCP 服务 and 知识库 › 新建/编辑文字 as real routes (the file to edit rides in KbEditorNav). */
    MCP, KB_EDITOR,
    /** 设置 › 下载源 (one setting for every download). */
    DOWNLOAD_SOURCE,
    /** 模型与加载 › 看懂模型。 */
    MODEL_GUIDE,
    /** 关于 › 许可证 and 单个许可证全文 as real routes (the file rides in LicenseNav). */
    LICENSES, LICENSE_TEXT,
    /** 3.0：AI 工具箱、自定义提示词。 */
    TOOLBOX, PROMPTS,
    /** 3.0.0 Beta6 主页布局. */
    LAYOUT,
    /** 3.3.6 设置 › 外部模型。 */
    REMOTE_MODELS,
    /** 3.7.4 设置 › 扩展 › 翻译。 */
    TRANSLATE }

class MainActivity : ComponentActivity() {

    private val chat: ChatViewModel by viewModels()

    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(I18n.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        // fully transparent system bars (no auto scrim) and no navigation-bar contrast scrim,
        // so the chat background / page colour runs under the gesture pill. Icon light/dark is set
        // per app theme in IrisTheme.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        // some labels (enums, object texts) are read once per process; after a language switch restart it.
        if (I18n.langChangedSinceStart()) {
            packageManager.getLaunchIntentForPackage(packageName)?.let {
                startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            finishAffinity()
            Runtime.getRuntime().exit(0)
            return
        }
        val container = (application as IrisApp).container
        if (container.settings.current.apiEnabled && !ApiService.status.value.running) {
            ApiService.start(this)
        }
        val crash = if (savedInstanceState == null) CrashReporter.takeReport(this, container.settings.current.crashReportPopup) else null
        if (savedInstanceState == null) handleIntent(intent)
        if (savedInstanceState == null) com.iris.localai.widget.QuickLaunch.publishShortcuts(this) // 3.0
        // 3.5.0：开屏动画只在冷启动播一次（进程里第一次建这个页面）
        // 3.5.1 第 2 包：设置 › 外观 › 开屏动画 关掉时直接进主页
        val playSplash = UpdateNotes.playSplash(container.settings.current.splashAnimation, savedInstanceState == null) { com.iris.localai.ui.splash.SplashGate.claim() }
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            var splash by rememberSaveable { mutableStateOf(playSplash) }
            var crashText by rememberSaveable { mutableStateOf(crash) }
            val powerSave = rememberPowerSaveMode()
            val reduceMotion = rememberReduceMotion()
            val thermal = rememberThermalStatus()
            val resumed = rememberResumed()
            // Decorative loops pause while a reply streams (typewriter + follow-scroll own the
            // frames), while the app is not in the foreground, and in battery saver.
            val generating by chat.engineBusy.collectAsStateWithLifecycle()
            val streaming = generating != null
            val quality = GlassPolicy.resolve(
                level = 2, // 3.7.5（RJ 12-19）：视觉效果选项砍掉，固定最高（省电模式 / 发热时 GlassPolicy 照样降）
                glassSwitch = !settings.solidBackground,
                powerSave = powerSave,
                thermalStatus = thermal,
                generating = streaming,
            )
            IrisTheme(
                mode = settings.themeMode, glassQuality = quality, reduceMotion = reduceMotion,
                decorativeMotion = resumed && !streaming && !powerSave,
                palette = IrisPalette.of(settings.themePalette),
                backdrop = settings.backgroundImage.isNotEmpty() && !settings.solidBackground,
                solid = settings.solidBackground,
                style = IrisStyle.of(settings.uiStyle),
            ) {
                // first-launch welcome (carries the disclaimer) gates the app until accepted;
                // fresh installs and upgrades see it once (welcomeAccepted defaults to false).
                AnimatedContent(
                    targetState = settings.welcomeAccepted,
                    transitionSpec = { motion(reduceMotion) { IrisMotion.fadeThrough() } },
                    label = "welcome",
                ) { accepted ->
                    if (accepted) androidx.compose.foundation.layout.Box(
                        Modifier.fillMaxSize()
                            // 3.5.0 第 2 包：开屏标志飞向主页时，主页其余部分从下方 12 dp 轻轻上移到位（淡入由开屏白底退掉带出）
                            .graphicsLayer { translationY = (1f - com.iris.localai.ui.splash.SplashHandoff.homeEnter) * 12.dp.toPx() },
                    ) {
                        // 3.7.0：看过旧导览、没看过新增步骤的用户只补看新增几步（之后才弹「此次更新」）
                        val tourMode = TourLogic.mode(settings.welcomeAccepted, settings.tour253Done, settings.tour370Done)
                        // 3.7.4（#36）：全新安装不自动开始完整导览，先问一句；设置里点「新手引导」照常直接放。
                        val askTour = TourLogic.shouldAsk(tourMode, settings.tourOffered)
                        val tourUp = tourMode != TourLogic.Mode.NONE && !askTour
                        val notesUp = UpdateNotes.shouldShow(settings.welcomeAccepted, settings.tour253Done && settings.tour370Done, settings.notesSeen, BuildConfig.VERSION_NAME)
                        // 主页上压着引导 / 崩溃提示时，开屏标志不飞过去，原地缩小淡出。
                        // 3.5.1 第 2 包：「此次更新」改成等开屏落位后再弹，不再挡住飞入。
                        com.iris.localai.ui.splash.SplashHandoff.blocked = tourUp || crashText != null
                        val splashShowing = splash && !reduceMotion
                        var notesGate by rememberSaveable { mutableStateOf(false) }
                        LaunchedEffect(notesUp, splashShowing) {
                            if (notesGate || !UpdateNotes.notesMayCountdown(notesUp, splashShowing)) return@LaunchedEffect
                            kotlinx.coroutines.delay(UpdateNotes.notesDelayMs(splashPlayed = playSplash && !reduceMotion))
                            notesGate = true
                        }
                        // 4.0.0 Beta1：「V4 更新了」开屏要不要放（放的时候主页在后面模糊）
                        var v4Done by rememberSaveable(settings.notesSeen) { mutableStateOf(false) } // 设置里「重看 V4 开屏」会把 notesSeen 退回去
                        val v4Up = notesUp && !splashShowing && !v4Done && com.iris.localai.ui.v4.V4Intro.shouldShow(settings.notesSeen, BuildConfig.VERSION_NAME)
                        val v4Blur by androidx.compose.animation.core.animateDpAsState(if (v4Up && !reduceMotion) 28.dp else 0.dp, androidx.compose.animation.core.tween(520), label = "v4Blur")
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(if (v4Blur > 0.dp) Modifier.blur(v4Blur) else Modifier)) {
                        // 新手引导 (spotlight tour): once after the welcome; replayable from 设置 › 关于与调试 › 新手引导.
                        AppNavigation(
                            chat,
                            showTour = tourUp,
                            tourSteps = TourLogic.steps(tourMode),
                            // 全新安装引导结束时记为已看过本版「此次更新」，不紧接着再弹
                            onTourDone = { container.settings.update { it.copy(tour253Done = true, tour370Done = true).let { n -> n.copy(notesSeen = n.notesSeen.ifEmpty { BuildConfig.VERSION_NAME }) } } },
                            // 4000049：2027 彩蛋等 V4 开屏、此次更新、导览询问、导览都结束后再弹
                            eggAllowed = com.iris.localai.ui.v4.V4YearEgg.othersClear(v4Up, notesUp, askTour, tourUp),
                        )
                        }
                        if (askTour) com.iris.localai.ui.components.IrisDialog(
                            onDismiss = {},
                            title = I18n.s(R.string.b374_tour_ask),
                            confirmText = I18n.s(R.string.b374_tour_yes),
                            onConfirm = { container.settings.update { it.copy(tourOffered = true) } },
                            dismissText = I18n.s(R.string.b374_tour_no),
                            onDismissClick = { container.settings.update { it.copy(tourOffered = true, tour253Done = true, tour370Done = true).let { n -> n.copy(notesSeen = n.notesSeen.ifEmpty { BuildConfig.VERSION_NAME }) } } },
                        ) {
                            androidx.compose.material3.Text(I18n.s(R.string.b374_tour_ask_sub), style = com.iris.localai.ui.theme.IrisType.secondary, color = com.iris.localai.ui.theme.Iris.colors.textSecondary)
                        }
                        // 3.2.3 vc330：启动时自动检查更新（每 24 小时最多一次，失败不出声）
                        com.iris.localai.ui.settings.AutoUpdatePrompt()
                        // 4.0.0 Beta1（RJ 12-20）：圣诞彩蛋——12-23～12-26 主页飘一阵雪（开屏放完后，不挡点击）
                        // 4.0.0 Beta4 第3包：雪不再盖在整个 App 最上面，这里只决定下不下；画在对话页内容层里
                        // （消息之上，输入框、顶栏、侧边栏和它的遮罩之下），见 ChatScreen「下雪图层」。
                        val snowOn = !splashShowing && !reduceMotion && !powerSave && (com.iris.localai.ui.v4.ChristmasSnow.active(java.time.LocalDate.now()) || com.iris.localai.ui.v4.SnowPreview.on)
                        androidx.compose.runtime.SideEffect { com.iris.localai.ui.v4.SnowGate.on = snowOn }
                        // 4.0.0 Beta1：从 3.x 升上来第一次打开，先放「V4 更新了」卡片开屏，点进入后再弹「此次更新」
                        if (v4Up) {
                            com.iris.localai.ui.v4.V4IntroScreen(settings.notesSeen, UpdateNotes.strip(BuildConfig.VERSION_NAME)) { v4Done = true }
                        }
                        // 升级后首次打开弹一次「此次更新」
                        if (notesUp && notesGate && !v4Up) {
                            UpdateNotesSheet(BuildConfig.VERSION_NAME, history = false) {
                                container.settings.update { it.copy(notesSeen = BuildConfig.VERSION_NAME) }
                            }
                        }
                    } else { com.iris.localai.ui.splash.SplashHandoff.blocked = true; WelcomeScreen(
                        onStart = { container.settings.update { it.copy(welcomeAccepted = true) } },
                    ) }
                }
                crashText?.let { report -> CrashDialog(report, onNeverAgain = { container.settings.update { it.copy(crashReportPopup = false) } }) { crashText = null } }
                // 3.5.0 开屏 variant10d：系统开屏只给白底，这里无缝接上；约 1.12 s 收好，再 350 ms 飞到主页标志处交接（第 2 包）
                if (splash && !reduceMotion) com.iris.localai.ui.splash.IridisSplash { splash = false }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A "回复已完成 / 正在生成" notification opens its conversation. */
    private fun handleIntent(intent: android.content.Intent?) {
        // 3.0：桌面快捷方式 / 小组件 / 悬浮窗
        intent?.getStringExtra(QuickNav.EXTRA)?.let { a -> intent.removeExtra(QuickNav.EXTRA); QuickNav.open(a); return }
        intent?.getStringExtra(QuickNav.EXTRA_PAGE)?.let { p -> intent.removeExtra(QuickNav.EXTRA_PAGE); QuickNav.openPage(p); return }
        if (intent?.getStringExtra(com.iris.localai.service.ImageGenJobService.EXTRA_OPEN) == com.iris.localai.service.ImageGenJobService.OPEN_IMAGEGEN) {
            intent.removeExtra(com.iris.localai.service.ImageGenJobService.EXTRA_OPEN)
            com.iris.localai.service.ImageGenMonitor.requestOpen()
            return
        }
        // 系统分享目标：其它 App 分享的文本 → 预填当前对话输入框
        if (intent?.action == android.content.Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            // 3.5.6（审查 9）：富文本也收（getStringExtra 遇到 Spanned 会拿到 null）；有草稿时接在后面
            val sharedText = intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()
            if (!sharedText.isNullOrBlank()) {
                intent.removeExtra(android.content.Intent.EXTRA_TEXT)
                chat.appendDraft(sharedText)
            }
            return
        }
        val id = intent?.getStringExtra(GenerationService.EXTRA_CONVERSATION) ?: return
        intent.removeExtra(GenerationService.EXTRA_CONVERSATION)
        chat.openFromNotification(id)
    }
}

@Composable
private fun CrashDialog(report: String, onNeverAgain: () -> Unit, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val c = Iris.colors
    // 2.7.2：「不再提示」= 关掉 设置 › 崩溃后显示报告（关闭弹窗时生效）
    var never by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val close = { if (never) onNeverAgain(); onClose() }
    IrisDialog(
        onDismiss = close,
        title = I18n.s(R.string.ui_271348),
        confirmText = I18n.s(R.string.ui_79d3ab),
        onConfirm = { clipboard.setText(AnnotatedString(report)); close() },
        dismissText = I18n.s(R.string.ui_b15d91),
    ) {
        Column {
            Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                Text(I18n.s(R.string.ui_406ea7), style = IrisType.secondary, color = c.textSecondary)
                Spacer(Modifier.height(IrisDimens.space8))
                SelectionContainer { Text(report, style = IrisType.monoSmall.copy(fontSize = IrisType.micro.fontSize, lineHeight = IrisType.micro.lineHeight), color = c.text) }
            }
            // vc339：直接导出上次崩溃日志（与 设置 › 诊断 ›「导出上次崩溃日志」相同内容）
            CrashExportButton()
            com.iris.localai.ui.components.SwitchRow(I18n.s(R.string.v272_crash_never), checked = never, subtitle = I18n.s(R.string.v272_crash_never_sub)) { never = it }
        }
    }
}

@Composable
private fun CrashExportButton() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var result by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    Spacer(Modifier.height(IrisDimens.space8))
    com.iris.localai.ui.components.IrisButton(
        if (busy) I18n.s(R.string.v339_exporting) else I18n.s(R.string.v339_crash_export),
        {
            busy = true
            scope.launch {
                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.iris.localai.util.diagnostics.CrashDump.export(context) }
                result = com.iris.localai.ui.settings.crashResultText(r)
                busy = false
            }
        },
        style = com.iris.localai.ui.components.IrisButtonStyle.Tonal,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    )
    result?.let { Text(it, style = IrisType.caption, color = Iris.colors.textSecondary, modifier = Modifier.padding(top = IrisDimens.space6)) }
}

@Composable
private fun AppNavigation(chat: ChatViewModel, showTour: Boolean = false, tourSteps: List<com.iris.localai.ui.tour.TourStep> = com.iris.localai.ui.tour.TourSteps.ALL, onTourDone: () -> Unit = {}, eggAllowed: Boolean = false) {
    var stack by rememberSaveable { mutableStateOf(listOf(Route.CHAT.name)) }
    fun push(r: Route) { if (stack.last() != r.name) stack = stack + r.name }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    val settingsVm: SettingsViewModel = viewModel()
    // Keeps each screen's rememberSaveable state (typed input, scroll positions) while it is off screen.
    val saveable = rememberSaveableStateHolder()
    // 3.7.4 第 2 包（RJ 12-19）：页面退出栈后丢掉它记住的滚动位置等，下次进来从顶部开始；
    // 还在栈里的页（比如从子页返回的设置首页）照旧保留。
    var lastStack by remember { mutableStateOf(stack) }
    LaunchedEffect(stack) {
        NavState.dropped(lastStack, stack).forEach { saveable.removeState(it) }
        lastStack = stack
    }
    val showChat by chat.showChat.collectAsStateWithLifecycle()
    LaunchedEffect(showChat) { if (showChat > 0) stack = listOf(Route.CHAT.name) }
    // 生图通知点开 → 生图页
    val openImageGen by com.iris.localai.service.ImageGenMonitor.openRequests.collectAsStateWithLifecycle()
    LaunchedEffect(openImageGen) { if (openImageGen) { com.iris.localai.service.ImageGenMonitor.consumeOpen(); push(Route.IMAGEGEN) } }
    val reduce = LocalReduceMotion.current
    // 3.0：快捷方式 / 小组件 / 悬浮窗 / 灵动岛 的打开请求
    val quick by QuickNav.pending.collectAsStateWithLifecycle()
    LaunchedEffect(quick) {
        val q = quick ?: return@LaunchedEffect
        QuickNav.consume()
        when (q) {
            QuickNav.NEW_CHAT -> { chat.newChat(); stack = listOf(Route.CHAT.name) }
            QuickNav.VOICE -> stack = listOf(Route.CHAT.name)
            QuickNav.IMAGEGEN -> push(Route.IMAGEGEN)
            QuickNav.TOOLBOX -> push(Route.TOOLBOX)
            QuickNav.VOICE_PAGE -> push(Route.VOICE)
            QuickNav.TRANSLATE_PAGE -> push(Route.TRANSLATE)
        }
    }
    val appSettings by chat.settings.collectAsStateWithLifecycle()

    // Predictive back: the page shrinks toward the swipe edge while the gesture is in progress,
    // then the regular backward transition finishes the job. Only graphicsLayer work.
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backFromLeft by remember { mutableStateOf(true) }
    var backRoute by remember { mutableStateOf<String?>(null) }
    PredictiveBackHandler(enabled = stack.size > 1) { events: Flow<BackEventCompat> ->
        backRoute = stack.last()
        try {
            events.collect { e ->
                backFromLeft = e.swipeEdge == BackEventCompat.EDGE_LEFT
                backProgress = e.progress
            }
            pop()
        } catch (e: CancellationException) {
            backProgress = 0f
            backRoute = null
            throw e
        }
    }
    LaunchedEffect(stack.size) {
        // Clear the gesture transform once the exit transition is over.
        if (backRoute != null) { delay(600); backProgress = 0f; backRoute = null }
    }

    // 新手引导: the tour drives this stack (normal push / pop transitions) and overlays everything.
    val tour = remember { TourController() }
    tour.onFinish = { stack = listOf(Route.CHAT.name); onTourDone() }
    LaunchedEffect(showTour) { if (showTour) { if (!tour.active) tour.start(tourSteps) } else { tour.active = false } }
    fun tourNavigate(screen: TourScreen) {
        val target = tourStack(screen).map { it.name }
        if (stack != target) stack = target
    }

    val density = androidx.compose.ui.platform.LocalDensity.current.density
    androidx.compose.runtime.CompositionLocalProvider(LocalTour provides tour) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    AnimatedContent(
        targetState = stack,
        contentKey = { it.last() },
        transitionSpec = {
            // Material shared-axis X: forward pushes slide in from the end, pops slide back.
            if (reduce) IrisMotion.none
            else IrisMotion.push(forward = targetState.size >= initialState.size)
        },
        label = "nav",
    ) { s ->
        val name = s.last()
        val r = Route.valueOf(name)
        saveable.SaveableStateProvider(name) {
            val gestureModifier = if (name == backRoute) Modifier.graphicsLayer {
                val p = backProgress
                val scale = 1f - 0.08f * p
                scaleX = scale; scaleY = scale
                transformOrigin = TransformOrigin(if (backFromLeft) 1f else 0f, 0.5f)
                translationX = (if (backFromLeft) 1f else -1f) * IrisDimens.space12.toPx() * p
                shape = com.iris.localai.ui.theme.smoothShape((IrisRadius.sheet.value * p).dp)  // continuous corners like every other surface
                clip = p > 0f
            } else Modifier
            androidx.compose.foundation.layout.Box(gestureModifier) {
                Screen(r, chat, settingsVm, push = ::push, pop = ::pop, home = { stack = listOf(Route.CHAT.name) })
            }
        }
    }
    // 3.0 应用内灵动岛：所在页面自己显示进度的任务种类不上岛
    val top = stack.last()
    // 3.5.8：页面自己显示进度的种类（标题胶囊也不再重复显示）
    val pageOwn = buildSet {
        if (top == Route.IMAGEGEN.name) { add(com.iris.localai.task.TaskProgress.Kind.IMAGE_GEN); add(com.iris.localai.task.TaskProgress.Kind.DOWNLOAD) }
        if (top == Route.DOWNLOAD_MODELS.name) add(com.iris.localai.task.TaskProgress.Kind.DOWNLOAD)
    }
    androidx.compose.runtime.SideEffect { com.iris.localai.ui.components.TitlePillHost.hidden = pageOwn }
    val titlePill = com.iris.localai.ui.components.TitlePillHost.shown > 0 && top != Route.CHAT.name
    com.iris.localai.ui.island.DynamicIsland(
        enabled = appSettings.dynamicIsland && !tour.active,
        bottomPad = if (top == Route.CHAT.name) 146f else 16f, // 对话页放在输入框卡片上方
        compact = top == Route.CHAT.name, // 3.3.1：对话页只显示小进度圆点，不挡消息
        hidden = buildSet {
            if (top == Route.IMAGEGEN.name) { add(com.iris.localai.task.TaskProgress.Kind.IMAGE_GEN); add(com.iris.localai.task.TaskProgress.Kind.DOWNLOAD) } // 生图页的模型卡片自己显示下载进度
            if (top == Route.DOWNLOAD_MODELS.name) add(com.iris.localai.task.TaskProgress.Kind.DOWNLOAD)
            add(com.iris.localai.task.TaskProgress.Kind.OTHER) // 对话页底部已有加载行；3.5.5 其他页由顶上标题胶囊展开显示加载（RJ），不再上黑岛
            // 3.5.8：有标题胶囊的页面，生图 / 下载也由标题胶囊显示，不再上黑岛
            if (titlePill) addAll(com.iris.localai.ui.components.TitleLoad.SHOWN)
        },
        onOpen = { t ->
            when (t.kind) {
                com.iris.localai.task.TaskProgress.Kind.IMAGE_GEN -> push(Route.IMAGEGEN)
                com.iris.localai.task.TaskProgress.Kind.DOWNLOAD -> push(Route.DOWNLOAD_MODELS)
                com.iris.localai.task.TaskProgress.Kind.OTHER -> if (t.id == com.iris.localai.task.LoadIsland.ID) stack = listOf(Route.CHAT.name)
                else -> {}
            }
        },
    )
    if (tour.active) TourOverlay(tour, navigate = ::tourNavigate)
    // 4.0.0 Beta2：装着旧版组件时，回到对话页提示一次更新
    if (!tour.active && top == Route.CHAT.name) com.iris.localai.ui.settings.ComponentUpdatePrompt()
    // 4.0.0 Beta3：缺组件弹窗在哪个页面都要能弹（语音、LiteRT 模型、NPU 可能在别的页触发）
    if (!tour.active) com.iris.localai.ui.settings.ComponentMissingPrompt()
    // 4.0.0 Beta3：2027 年还在用 V4 的新年彩蛋（只弹一次）
    if (eggAllowed && !tour.active && top == Route.CHAT.name) com.iris.localai.ui.v4.V4YearEggPrompt()
    }
    }
}

/** 新手引导: the route stack that shows a tour step's screen (DRAWER = chat, its drawer opened by ChatScreen). */
private fun tourStack(screen: TourScreen): List<Route> = when (screen) {
    TourScreen.CHAT, TourScreen.DRAWER -> listOf(Route.CHAT)
    TourScreen.MODELS -> listOf(Route.CHAT, Route.MODELS)
    TourScreen.SETTINGS -> listOf(Route.CHAT, Route.SETTINGS)
    TourScreen.GENERATION -> listOf(Route.CHAT, Route.SETTINGS, Route.GENERATION)
    TourScreen.PERFORMANCE -> listOf(Route.CHAT, Route.SETTINGS, Route.PERFORMANCE)
    TourScreen.VOICE -> listOf(Route.CHAT, Route.SETTINGS, Route.VOICE)
    TourScreen.CONTEXT -> listOf(Route.CHAT, Route.SETTINGS, Route.MEMORY)
    TourScreen.AGENT -> listOf(Route.CHAT, Route.SETTINGS, Route.AGENT)
    TourScreen.ABOUT -> listOf(Route.CHAT, Route.SETTINGS, Route.ABOUT)
}

@Composable
private fun Screen(r: Route, chat: ChatViewModel, settingsVm: SettingsViewModel, push: (Route) -> Unit, pop: () -> Unit, home: () -> Unit = {}) {
    DownloadNav.opener = { push(Route.DOWNLOAD_MODELS) } // 2.6.2
    ModelGuideNav.opener = { push(Route.MODEL_GUIDE) } // 2.6.4
    when (r) {
        Route.CHAT -> ChatScreen(
            vm = chat,
            onOpenModels = { push(Route.MODELS) },
            onOpenSettings = { push(Route.SETTINGS) },
            onOpenVoiceSettings = { push(Route.VOICE) },
            onOpenApi = { push(Route.API) },
            onOpenFiles = { push(Route.APP_FILES) }, // sidebar 文件 = the whole Download/IRIDIS
            onOpenImageGen = { push(Route.IMAGEGEN) },
            onOpenCharacters = { push(Route.CHARACTERS) },
            onOpenToolbox = { push(Route.TOOLBOX) },
            onOpenPerformance = { push(Route.PERFORMANCE) },
            onOpenWorkshop = { push(Route.WORKSHOP) },
        )
        // 4.0.0 Beta2：工坊（第二主页），入口是侧边栏监控卡后面叠着的那张
        Route.WORKSHOP -> com.iris.localai.ui.v4.WorkshopScreen(
                chat, onBack = pop,
                onOpenDownload = { push(Route.DOWNLOAD_MODELS) }, onOpenModels = { push(Route.MODELS) },
                onOpenGuide = { push(Route.MODEL_GUIDE) }, onOpenPerformance = { push(Route.PERFORMANCE) },
                onOpenMemory = { push(Route.MEMORY_LIST) },
                onOpenGames = { push(Route.MINI_GAMES) },
            )
        Route.MINI_GAMES -> com.iris.localai.ui.v4.MiniGamesScreen(onBack = pop)
        // 角色卡: tap a card = new chat with it, back on the chat screen
        Route.CHARACTERS -> CharactersPage(onBack = pop, onStartChat = { id -> chat.startCharacterChat(id); home() })
        Route.IMAGEGEN -> ImageGenScreen(onBack = pop, onSendToChat = { path -> chat.attachGeneratedImage(path); pop() })
        // one 「模型与加载」 page (models + 档位 + load settings); 设置 › 模型与加载 opens it too
        Route.MODELS -> ModelsScreen(onBack = pop, settingsVm = settingsVm, onOpenDownload = { push(Route.DOWNLOAD_MODELS) }, onOpenGuide = { push(Route.MODEL_GUIDE) }, onOpenSource = { push(Route.DOWNLOAD_SOURCE) })
        Route.MODEL_GUIDE -> ModelGuidePage(onBack = pop)
        // C: full 下载模型 page; 「试一试」 puts the demo prompt into the chat input
        Route.DOWNLOAD_MODELS -> DownloadModelsScreen(onBack = pop, onTryPrompt = { p -> chat.setDraft(p); home() },
            // 4.0.0 Beta4：底部快捷入口 → 各自页面下载
            onOpenSection = { sec -> push(downloadShortcutRoute(sec)) })
        Route.APPEARANCE -> AppearancePage(settingsVm, onBack = pop)
        Route.LANGUAGE -> LanguagePage(onBack = pop)
        Route.DOWNLOAD_SOURCE -> DownloadSourcePage(settingsVm, onBack = pop)
        Route.REMOTE_MODELS -> com.iris.localai.ui.settings.RemoteModelsPage(onBack = pop)
        Route.COMPONENTS -> com.iris.localai.ui.settings.ComponentsPage(onBack = pop)
        Route.SETTINGS -> SettingsHome(
            settingsVm, onBack = pop,
            onOpen = { p -> push(routeOf(p)) },
        )
        Route.GENERATION -> GenerationPage(settingsVm, onBack = pop)
        Route.CONTEXT, Route.MEMORY -> {
            // F: one 上下文 · 记忆 · 知识库 page; the old controls are under 开发者选项.
            val ui by chat.state.collectAsStateWithLifecycle()
            ContextMemoryPage(
                settingsVm, ui.context, onBack = pop, onDeveloper = { push(Route.DEVELOPER) },
                onOpenList = { push(Route.MEMORY_LIST) }, onOpenKnowledge = { push(Route.KNOWLEDGE) },
            )
        }
        Route.MEMORY_LIST -> MemoryListPage(onBack = pop)
        Route.KNOWLEDGE -> KnowledgePage(onBack = pop, onOpenEditor = { push(Route.KB_EDITOR) })
        Route.KB_EDITOR -> KbEditorRoute(onBack = pop)
        Route.DEV_CONTEXT -> DevContextMemoryPage(
            settingsVm, onBack = pop, onOpenList = { push(Route.MEMORY_LIST) }, onOpenKnowledge = { push(Route.KNOWLEDGE) },
        )
        Route.PERFORMANCE -> PerformancePage(settingsVm, onBack = pop, onOpen = { p -> push(routeOf(p)) })
        Route.TIER_PROFILES -> TierProfilesPage(settingsVm, onBack = pop)
        Route.VOICE -> VoicePage(settingsVm, onBack = pop)
        Route.TRANSLATE -> com.iris.localai.ui.settings.TranslatePage(settingsVm, onBack = pop)
        Route.API -> ApiPage(settingsVm, onBack = pop)
        Route.ABOUT -> AboutPage(onBack = pop, onDeveloper = { push(Route.DEVELOPER) }, onOpenLicenses = { push(Route.LICENSES) })
        Route.LICENSES -> LicensesPage(onBack = pop, onOpenFile = { push(Route.LICENSE_TEXT) })
        Route.LICENSE_TEXT -> LicenseTextRoute(onBack = pop)
        Route.DEVELOPER -> DeveloperPage(settingsVm, onBack = pop, onOpen = { p -> push(routeOf(p)) })
        Route.DIAGNOSTICS -> ResourceDiagnosticsPage(settingsVm, onBack = pop)
        Route.AGENT -> AgentSettingsPage(
            onBack = pop, onOpenBrowser = { push(Route.BROWSER) }, onOpenFiles = { push(Route.FILES) }, onOpenMcp = { push(Route.MCP) },
        )
        Route.MCP -> McpPage(onBack = pop)
        Route.TOOLBOX -> com.iris.localai.ui.toolbox.ToolboxPage(chat, onBack = pop)
        Route.PROMPTS -> com.iris.localai.ui.prompts.PromptsPage(settingsVm, onBack = pop)
        Route.LAYOUT -> com.iris.localai.ui.settings.LayoutPage(settingsVm, onBack = pop)
        Route.FILES -> FilesPage(onBack = pop)
        Route.BROWSER -> BrowserPage(onBack = pop)
        Route.APP_FILES -> AppFilesPage(onBack = pop)
        Route.STORAGE -> StoragePage(
            settingsVm, onBack = pop,
            onOpen = { p -> push(routeOf(p)) },
            onModels = { push(Route.MODELS) },
            onOpenFiles = { push(Route.FILES) },
            onImageModels = { push(Route.IMAGEGEN) },
            onDeleteAllHistory = { done -> chat.deleteAllChats(done) },
        )
    }
}

/** 4.0.0 Beta4：下载页快捷入口 → 该类模型的下载页（语音 / 翻译 / 生图 / 知识库）。 */
private fun downloadShortcutRoute(s: com.iris.localai.data.RecommendedCatalog.Section): Route = when (s) {
    com.iris.localai.data.RecommendedCatalog.Section.SPEECH -> Route.VOICE
    com.iris.localai.data.RecommendedCatalog.Section.TRANSLATE -> Route.TRANSLATE
    com.iris.localai.data.RecommendedCatalog.Section.IMAGE -> Route.IMAGEGEN
    com.iris.localai.data.RecommendedCatalog.Section.EMBED -> Route.KNOWLEDGE
    else -> Route.DOWNLOAD_MODELS
}

private fun routeOf(p: SettingsPage): Route = when (p) {
    SettingsPage.APPEARANCE -> Route.APPEARANCE
    SettingsPage.LANGUAGE -> Route.LANGUAGE
    SettingsPage.HOME -> Route.SETTINGS
    SettingsPage.MODEL_BACKEND -> Route.MODELS
    SettingsPage.GENERATION -> Route.GENERATION
    SettingsPage.CONTEXT -> Route.CONTEXT
    SettingsPage.PERFORMANCE -> Route.PERFORMANCE
    SettingsPage.TIER_PROFILES -> Route.TIER_PROFILES
    SettingsPage.VOICE -> Route.VOICE
    SettingsPage.API -> Route.API
    SettingsPage.ABOUT -> Route.ABOUT
    SettingsPage.DIAGNOSTICS -> Route.DIAGNOSTICS
    SettingsPage.AGENT -> Route.AGENT
    SettingsPage.MEMORY -> Route.MEMORY
    SettingsPage.STORAGE -> Route.STORAGE
    SettingsPage.DEVELOPER -> Route.DEVELOPER
    SettingsPage.DEV_CONTEXT -> Route.DEV_CONTEXT
    SettingsPage.DOWNLOAD_SOURCE -> Route.DOWNLOAD_SOURCE
    SettingsPage.REMOTE -> Route.REMOTE_MODELS
    SettingsPage.PROMPTS -> Route.PROMPTS
    SettingsPage.LAYOUT -> Route.LAYOUT
    SettingsPage.TRANSLATE -> Route.TRANSLATE
    SettingsPage.IMAGEGEN -> Route.IMAGEGEN
    SettingsPage.COMPONENTS -> Route.COMPONENTS
    SettingsPage.WORKSHOP -> Route.WORKSHOP
}

/** System "remove animations" switch, re-read whenever the app comes back to the foreground. */
@Composable
private fun rememberReduceMotion(): Boolean {
    var reduce by remember { mutableStateOf(systemAnimationsDisabled()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) reduce = systemAnimationsDisabled() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return reduce
}

/** Tracks the system battery saver so glass effects switch off while it is on. */
@Composable
private fun rememberThermalStatus(): Int {
    val context = LocalContext.current
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var status by remember { mutableStateOf(pm.currentThermalStatus) }
    DisposableEffect(pm) {
        val l = PowerManager.OnThermalStatusChangedListener { status = it }
        runCatching { pm.addThermalStatusListener(context.mainExecutor, l) }
        onDispose { runCatching { pm.removeThermalStatusListener(l) } }
    }
    return status
}

/** True while the activity is resumed (visible and in front); false in the background / screen off. */
@Composable
private fun rememberResumed(): Boolean {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val state by owner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    return state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
}

@Composable
private fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var on by remember { mutableStateOf(pm.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { on = pm.isPowerSaveMode }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

/** 3.7.4 第 2 包：导航栈变化时，哪些页离开了栈（它们记住的状态要丢掉，下次进来从顶部开始）。 */
internal object NavState {
    fun dropped(before: List<String>, after: List<String>): List<String> = before.filter { it !in after }.distinct()
}
