package com.iris.localai.ui.chat

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout

import com.iris.localai.I18n
import com.iris.localai.character.CharacterPick
import com.iris.localai.character.CharacterStore
import com.iris.localai.context.Compactor
import com.iris.localai.data.Attachment
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.ContextStrategy
import com.iris.localai.data.MessageVersions
import com.iris.localai.data.TurnRef
import com.iris.localai.data.TurnRefs
import com.iris.localai.ui.agent.AgentPermissionDialog
import com.iris.localai.ui.agent.AgentPermissionPill
import com.iris.localai.ui.agent.GuiSetupDialog
import com.iris.localai.ui.agent.PlanCard
import com.iris.localai.ui.character.CharacterAvatar
import com.iris.localai.ui.components.Adaptive
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.FloatingIconButton
import com.iris.localai.ui.components.HomeAmbientGlow
import com.iris.localai.ui.components.HomeDynamicBlend
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.LARGE_SCRIM
import com.iris.localai.ui.components.LocalGlassHaze
import com.iris.localai.ui.components.LocalListScrolling
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.models.MemoryLoadDialog
import com.iris.localai.ui.theme.ChatBackdropImage
import com.iris.localai.ui.theme.IrisPageSurface
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.PageKind
import com.iris.localai.ui.tour.LocalTour
import com.iris.localai.ui.tour.TourScreen
import com.iris.localai.util.io.Attachments
import com.iris.localai.util.io.BackgroundGuard
import com.iris.localai.util.thinking.ThinkParser
import com.iris.localai.voice.VoiceKind
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.tourTarget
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import com.iris.localai.ui.components.chatEdgeFade
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import com.iris.localai.ui.icons.IrisIcons

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFiles: () -> Unit = {},
    onOpenImageGen: () -> Unit = {},
    onOpenCharacters: () -> Unit = {},
    onOpenToolbox: () -> Unit = {},
    onOpenVoiceSettings: () -> Unit,
    onOpenApi: () -> Unit,
    /** 3.5.1 第 2 包：侧边栏「监控」格 → 设置 › 性能与资源（原「我」格入口在设置 › 上下文 · 记忆 · 知识库）。 */
    onOpenPerformance: () -> Unit = {},
    /** 4.0.0 Beta2：侧边栏堆叠卡「工坊」。 */
    onOpenWorkshop: () -> Unit = {},
) {
    // 对话文字大小：只给对话页提供倍数（消息、思考块、输入框读它），其余页面保持 1f。
    val textScale by vm.settings.collectAsStateWithLifecycle()
    androidx.compose.runtime.CompositionLocalProvider(
        com.iris.localai.ui.theme.LocalChatTextScale provides com.iris.localai.data.ChatTextScale.factor(textScale.chatTextScale),
    ) {
        ChatScreenContent(vm, onOpenModels, onOpenSettings, onOpenFiles, onOpenImageGen, onOpenCharacters, onOpenVoiceSettings, onOpenApi, onOpenToolbox, onOpenPerformance, onOpenWorkshop)
    }
}

@Composable
private fun ChatScreenContent(
    vm: ChatViewModel,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenImageGen: () -> Unit,
    onOpenCharacters: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenApi: () -> Unit,
    onOpenToolbox: () -> Unit = {},
    onOpenPerformance: () -> Unit = {},
    onOpenWorkshop: () -> Unit = {},
) {
    val c = Iris.colors
    val ui by vm.state.collectAsStateWithLifecycle()
    val character by vm.character.collectAsStateWithLifecycle() // 角色卡
    // feedback when a reply finishes, only while the app is in the foreground.
    val feedback = com.iris.localai.ui.feedback.rememberIrisFeedback()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            vm.replyFinished.collect { ok -> feedback.perform(if (ok) FeedbackEvent.REPLY_DONE else FeedbackEvent.ERROR) }
        }
    }
    val currentPlan by vm.plan.collectAsStateWithLifecycle()
    val summaries by vm.summaries.collectAsStateWithLifecycle()
    val customOrder by vm.customOrder.collectAsStateWithLifecycle()
    val models by vm.pickerModels.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val homeLayout = remember(settings.homeLayout) { HomeLayout.parse(settings.homeLayout) }
    val guiSetup by vm.guiSetup.collectAsStateWithLifecycle()
    /** last load per model / backend (model sheet: 「上次加载 N 秒 · 已用缓存」). */
    val tierApply by vm.tierApply.collectAsStateWithLifecycle()
    val speakingId by vm.speakingMessageId.collectAsStateWithLifecycle()
    // Read only inside the streaming message (and the follow loop), never here.
    val streamState = vm.stream.collectAsStateWithLifecycle()
    // 「正在重载模型…」 in the waiting reply's bubble while a tier reload finishes.
    val replyStatus by vm.replyStatus.collectAsStateWithLifecycle()
    val activity by vm.activity.collectAsStateWithLifecycle()
    val warming by vm.warming.collectAsStateWithLifecycle()
    val micLevel by vm.dictation.level.collectAsStateWithLifecycle()
    // 对话 / 智能体 and a tool waiting for the user's permission.
    val agentSettings by vm.agentSettings.collectAsStateWithLifecycle()
    val permissionAsk by vm.permissionAsk.collectAsStateWithLifecycle()
    val queued by vm.queued.collectAsStateWithLifecycle()
    val backgroundRunId by vm.backgroundRunId.collectAsStateWithLifecycle()
    val apiStatus by ApiService.status.collectAsState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // 3.3.6b：从侧栏去别的页时，关抽屉的动画跑在本页的 scope 里；本页随即离场、scope 被取消，
    // 动画可能停在半路，抽屉状态按「仍打开」被保存。回来时先把它直接放到关闭位，避免半开的抽屉吃掉点击。
    var leftViaDrawer by rememberSaveable { mutableStateOf(false) }
    var liveParams by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (leftViaDrawer) { leftViaDrawer = false; if (drawer.currentValue != DrawerValue.Closed || drawer.targetValue != DrawerValue.Closed) drawer.snapTo(DrawerValue.Closed) }
    }
    fun leaveViaDrawer(go: () -> Unit) { leftViaDrawer = true; scope.launch { drawer.close() }; go() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val backdrop = rememberGlassBackdrop()
    // Haze backdrop of the floating glass (top bar, model menu, drawer, sheets, dialogs).
    val haze = remember { dev.chrisbanes.haze.HazeState() }

    var input by rememberSaveable { mutableStateOf("") }
    // 2.7.0 边说边出字：按住说话时输入框原有内容 + 识别中的文字（null = 不在听写）。
    var dictBase by remember { mutableStateOf<String?>(null) }
    // 4000043：光标后面的原文（听写插在光标处）和按下时的整段原文（取消时还原）
    var dictTail by remember { mutableStateOf("") }
    var dictOrig by remember { mutableStateOf<String?>(null) }
    val dictPartial by vm.dictation.partial.collectAsState()
    // 3.0 逐字打出：新识别出的字一个个出现（落后多时加速），识别改写前文时从共同前缀接着打。
    LaunchedEffect(dictPartial) {
        val b = dictBase; val p = dictPartial
        if (b != null && p != null) {
            val tail = dictTail
            fun show(t: String) { com.iris.localai.ui.chat.ComposerCursor.place(t + tail, t.length); input = t + tail }
            val target = com.iris.localai.voice.DictationText.head(b, p, tail)
            val now = if (tail.isNotEmpty() && input.endsWith(tail)) input.dropLast(tail.length) else input
            var cur = now.take(now.commonPrefixWith(target).length)
            if (cur.length < b.length.coerceAtMost(target.length)) cur = target.take(b.length.coerceAtMost(target.length))
            show(cur)
            while (cur.length < target.length) {
                val behind = target.length - cur.length
                val step = if (behind > 24) 3 else if (behind > 10) 2 else 1
                var n = (cur.length + step).coerceAtMost(target.length)
                if (n < target.length && Character.isHighSurrogate(target[n - 1])) n++
                cur = target.take(n); show(cur)
                kotlinx.coroutines.delay(if (behind > 10) 16L else 32L)
            }
        }
    }
    // 2.7.0 长按消息文本的选择工具条：引用进输入框 / 朗读 / 翻译（结果在对话框里）。
    var selTranslate by remember { mutableStateOf<String?>(null) }
    // 3.3.5「选择文本」全屏页（能拖到边缘自动滚动、长按 emoji 也能选）
    var selectTextOf by remember { mutableStateOf<String?>(null) }
    val selActions = remember(vm) {
        SelectionActions(
            onQuote = { t -> input = SelectionMenuText.quoteInto(input, t) },
            onSpeak = { t -> vm.speakText(t) },
            onTranslate = { t -> selTranslate = t },
            onSelectText = { t -> selectTextOf = t },
        )
    }
    val translator = rememberTranslator()
    val draft by vm.draft.collectAsStateWithLifecycle()
    // 4000047：工坊点子 / 分享 / 工具箱放进来的字，光标一律放末尾（带结尾换行的提示词，光标就在下一行等着贴内容）
    LaunchedEffect(draft) { draft?.let { val t = ComposerDraft.fill(input, it, vm.draftAppend); com.iris.localai.ui.chat.ComposerCursor.place(t, null); input = t; vm.setDraft(null) } }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    // 4000045（#43）：进编辑前输入框里没发的草稿，退出编辑 / 改完发出后放回
    var draftBeforeEdit by rememberSaveable { mutableStateOf<String?>(null) }
    // 4000046：改用户消息时「编辑｜重发」，每次进编辑回到默认（重发）
    var editMode by rememberSaveable { mutableStateOf(EditMode.DEFAULT) }
    // 4000049：换了对话、或正在改的那条不在当前对话里了，就退出编辑并放回草稿（否则按发送没反应）
    LaunchedEffect(ui.conversation.id, ui.conversation.messages) {
        val id = editingId
        if (id != null && ui.conversation.messages.none { it.id == id }) {
            editingId = null; input = EditDraft.restore(draftBeforeEdit); draftBeforeEdit = null
        }
    }
    // 2.0.x: 「记住这条」 dialog for this message (null = closed).
    var remembering by remember { mutableStateOf<ChatMessage?>(null) }
    var deletingMsg by remember { mutableStateOf<ChatMessage?>(null) }
    // 4.0.1（#45）：卸载模型容易误触 → 先确认。
    var confirmUnload by remember { mutableStateOf(false) }
    // attachments waiting for the next send (already copied into app storage).
    var pending by vm.pendingState // 3.3.4：状态移到 ViewModel，界面重建不丢待发附件
    /** 2.2 「技能」: references picked for the next message. */
    var refs by vm.refsState // 3.3.4：同上，引用也放到 ViewModel
    fun addPicked(uris: List<android.net.Uri>) {
        if (uris.isNotEmpty()) scope.launch {
            val room = Attachments.MAX_PER_MESSAGE - pending.size
            if (room <= 0 || uris.size > room) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) // 3.6.4：多出来的不再悄悄丢
            if (room <= 0) return@launch
            val got = vm.importAttachments(uris.take(room))
            // 3.6.4：两批同时导入时落地再截一次，多出来的删掉
            val all = pending + got
            pending = all.take(Attachments.MAX_PER_MESSAGE)
            if (all.size > Attachments.MAX_PER_MESSAGE) Attachments.delete(all.drop(Attachments.MAX_PER_MESSAGE))
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { addPicked(it) }
    // 生图 「发到聊天」: the generated PNG joins the composer's attachments.
    val incomingImage by vm.incomingImage.collectAsStateWithLifecycle()
    LaunchedEffect(incomingImage) {
        val path = incomingImage ?: return@LaunchedEffect
        vm.consumeIncomingImage()
        if (pending.size >= Attachments.MAX_PER_MESSAGE) { vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)); return@LaunchedEffect }
        vm.importLocalImage(path)?.let { pending = pending + it }
    }
    // 照片 opens the system photo picker (no storage permission needed).
    val pickPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(Attachments.MAX_PER_MESSAGE),
    ) { addPicked(it) }
    // 3.0 Beta5：附件「拍照」——系统相机写到 cache/camera/，拍完当普通图片附件导入。
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile?.let { java.io.File(it) }
        cameraFile = null
        if (ok && f != null && f.length() > 0) addPicked(listOf(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", f)))
        else f?.delete()
    }
    // 3.6.4（审查 1）：清单里声明了 CAMERA，没授权时系统相机 ACTION_IMAGE_CAPTURE 会直接抛 SecurityException → 先要权限
    var sysCameraAfterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val sysCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val go = sysCameraAfterGrant; sysCameraAfterGrant = null
        if (ok) go?.invoke() else vm.showNotice(I18n.s(R.string.b364_cam_denied))
    }
    fun launchCamera() {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            sysCameraAfterGrant = { launchCamera() }
            runCatching { sysCameraPermission.launch(Manifest.permission.CAMERA) }
            return
        }
        val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        val f = java.io.File(dir, "IMG_" + System.currentTimeMillis() + ".jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", f)
        cameraFile = f.path
        runCatching { takePhoto.launch(uri) }.onFailure { cameraFile = null; vm.showNotice(I18n.s(R.string.b5_no_camera)) }
    }
    // 3.6.0（RJ 计划「自带相机图库」）：点「拍照」/「相册」先开 App 自带的；没权限或打不开就退回系统
    var inAppShot by remember { mutableStateOf<java.io.File?>(null) }
    var inAppGallery by remember { mutableStateOf(false) }
    fun systemPhotos() = runCatching { pickPhotos.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    fun newShotFile(): java.io.File {
        val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        return java.io.File(dir, "IMG_" + System.currentTimeMillis() + ".jpg")
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) inAppShot = newShotFile() else vm.showNotice(I18n.s(R.string.b364_cam_denied)) // 拒绝了就别再拉系统相机（它同样要这个权限）
    }
    val photosPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (InAppPhotos.granted(r)) inAppGallery = true else systemPhotos()
    }
    fun openInAppCamera() {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) inAppShot = newShotFile()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }
    fun openInAppGallery() {
        val perms = InAppPhotos.permissions(android.os.Build.VERSION.SDK_INT)
        if (perms.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) inAppGallery = true
        else photosPermission.launch(perms)
    }
    /** 「查看提示内容」 text (null = closed). */
    var promptView by remember { mutableStateOf<String?>(null) }  // reply id
    // the model pill morphs into the model panel (container transform).
    var modelMenu by remember { mutableStateOf(false) }
    var pillBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var charPillBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) } // 2.3.3
    var charMenu by remember { mutableStateOf(false) }
    // 3.5.2（I-048）：☰ 长按 / 按住下拖掉出的胶囊（只管当前对话），以及它打开的确认框
    val capsule = remember { MenuCapsuleState() }
    val incognito by vm.incognito.collectAsStateWithLifecycle()
    var capsuleRename by remember { mutableStateOf(false) }
    var capsuleDelete by remember { mutableStateOf(false) }
    var capsuleCloseIncognito by remember { mutableStateOf(false) }
    var capsuleFiles by remember { mutableStateOf(false) } // 3.7.0 聊天文件管理
    val pickCapsule: (MenuCapsule.Entry) -> Unit = { e ->
        when (e.kind) {
            MenuCapsule.Kind.INCOGNITO -> when {
                !incognito -> vm.startIncognito()
                ui.conversation.messages.isNotEmpty() -> capsuleCloseIncognito = true
                else -> vm.stopIncognito()
            }
            MenuCapsule.Kind.EXPORT -> vm.exportCurrent()
            MenuCapsule.Kind.CHAT_FILES -> capsuleFiles = true
            MenuCapsule.Kind.RENAME -> capsuleRename = true
            MenuCapsule.Kind.DELETE -> capsuleDelete = true
            // 3.5.7：下滑工具（与侧栏底部四格同一去处）
            MenuCapsule.Kind.IMAGE_GEN -> onOpenImageGen()
            MenuCapsule.Kind.TOOLBOX -> onOpenToolbox()
            MenuCapsule.Kind.FILES -> onOpenFiles()
            MenuCapsule.Kind.SETTINGS -> onOpenSettings()
        }
    }
    val charMorph = remember { androidx.compose.animation.core.Animatable(0f) }
    val modelMorph = remember { Animatable(0f) }
    var showContext by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val inputFocus = remember { FocusRequester() }
    val reduce = LocalReduceMotion.current
    /** One place that drops the keyboard, so overlays and gestures never fight the IME animation. */
    fun hideKeyboard() = focusManager.clearFocus(force = true)
    var voiceMode by rememberSaveable { mutableStateOf(false) }
    val voiceThrow = rememberVoiceThrow()
    // 3.0：桌面快捷方式 / 小组件「语音聊天」
    val quickVoice by com.iris.localai.ui.QuickNav.voice.collectAsStateWithLifecycle()
    var listening by remember { mutableStateOf(false) }
    var transcribing by remember { mutableStateOf(false) }
    var topBarHeight by remember { mutableIntStateOf(0) }
    var composerHeight by remember { mutableIntStateOf(0) }

    // Keep the screen awake only while text is actually being generated.
    val view = LocalView.current
    DisposableEffect(ui.isGenerating, settings.keepScreenOn) {
        view.keepScreenOn = ui.isGenerating && settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val voiceStates by vm.voiceStore.states.collectAsStateWithLifecycle()
    val asrReady = remember(voiceStates, settings.asrPack) { vm.voiceStore.active(VoiceKind.ASR, settings.asrPack) != null }
    var pendingVoiceAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingVoiceAction?.invoke()
        pendingVoiceAction = null
    }
    // Background generation shows its progress in a notification: ask for that permission once.
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // once, on a later send (never stacked on the notification prompt): 允许后台运行.
    fun maybeAskBattery() {
        if (!settings.backgroundGeneration || settings.askedBatteryExemption) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && !settings.askedNotificationPermission) return
        if (BackgroundGuard.isExempt(context)) return
        vm.markBatteryAsked()
        runCatching { context.startActivity(BackgroundGuard.requestIntent(context)) }
    }
    fun maybeAskNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33 || !settings.backgroundGeneration || settings.askedNotificationPermission) return
        vm.markNotificationAsked()
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun withMic(action: () -> Unit) {
        if (!asrReady) { onOpenVoiceSettings(); return }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else { pendingVoiceAction = action; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    LaunchedEffect(quickVoice) { if (quickVoice) { com.iris.localai.ui.QuickNav.consumeVoice(); withMic { voiceMode = true } } }

    androidx.compose.runtime.CompositionLocalProvider(LocalGlassHaze provides haze) {
    val trash by vm.trash.collectAsStateWithLifecycle()
    ModalNavigationDrawer(
        drawerState = drawer,
        scrimColor = LARGE_SCRIM,
        drawerContent = {
            HistoryDrawer(
                summaries = summaries,
                currentId = ui.conversation.id,
                apiRunning = apiStatus.running,
                onNewChat = { vm.newChat(); scope.launch { drawer.close() } },
                onOpen = { vm.open(it); scope.launch { drawer.close() } },
                onRename = vm::rename,
                onPin = vm::togglePin,
                onDelete = vm::delete,
                customOrder = customOrder,
                onReorder = vm::reorderChats,
                onSettings = { leaveViaDrawer(onOpenSettings) },
                onApi = { leaveViaDrawer(onOpenApi) },
                onFiles = { leaveViaDrawer(onOpenFiles) },
                onImageGen = { leaveViaDrawer(onOpenImageGen) },
                onToolbox = { leaveViaDrawer(onOpenToolbox) },
                onCharacters = { leaveViaDrawer(onOpenCharacters) },
                onMonitor = { leaveViaDrawer(onOpenPerformance) },
                onWorkshop = { leaveViaDrawer(onOpenWorkshop) },
                monitorReady = ui.readyModel?.displayName,
                monitorLoading = (ui.engine as? com.iris.localai.engine.EngineState.Loading)?.model?.displayName,
                monitorGenerating = ui.isGenerating || backgroundRunId != null,
                runningId = backgroundRunId,
                open = drawer.targetValue == DrawerValue.Open,
                trash = trash,
                onRestore = vm::restoreChat,
                onPurge = vm::purgeChat,
                onEmptyTrash = vm::emptyTrash,
                onSearchMessages = vm::searchMessages,
                onOpenAt = { cid, mid -> vm.openAt(cid, mid); scope.launch { drawer.close() } },
                onExport = vm::exportChats,
            )
        },
    ) {
        LaunchedEffect(drawer.targetValue) { if (drawer.targetValue == DrawerValue.Open) hideKeyboard() }
        // 新手引导: the drawer step opens the drawer; every other step keeps it closed.
        val tour = LocalTour.current
        val tourActive = tour?.active == true
        val tourDrawer = tourActive && tour?.currentStep?.screen == TourScreen.DRAWER
        LaunchedEffect(tourActive, tourDrawer) {
            if (!tourActive) return@LaunchedEffect
            if (tourDrawer) drawer.open() else if (drawer.currentValue == DrawerValue.Open) drawer.close()
        }
        // shared page skeleton (柔光: faint accent tint at the top; 经典: plain colour). Layout unchanged.
        IrisPageSurface(PageKind.CHAT) {
            val messages = ui.conversation.messages
            // 3.4.3：切换对话时换一个新的列表状态——旧对话的消息不再带着淡出/位移动画
            // 和新对话的消息叠在一起（同一 LazyListState 的 item 动画会让两边同时可见）。
            val listState = androidx.compose.runtime.saveable.rememberSaveable(ui.conversation.id, saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
                androidx.compose.foundation.lazy.LazyListState()
            }
            // 3.4.3：按 listState 重建——切换对话后不再读旧列表的「是否到底」。
            val atBottom by remember(listState) { derivedStateOf { !listState.canScrollForward } }
            // Follow the newest text while the user hasn't scrolled away from the bottom.
            var follow by rememberSaveable { mutableStateOf(true) }
            // What the list has already been scrolled for, saved so that coming back from another
            // screen restores the reading position instead of jumping to the bottom again.
            var landedOn by rememberSaveable { mutableStateOf<String?>(null) }
            var seenCount by rememberSaveable { mutableIntStateOf(-1) }
            LaunchedEffect(listState) {
                listState.interactionSource.interactions.collect { i ->
                    when (i) {
                        is DragInteraction.Start -> { follow = false; hideKeyboard() }
                        is DragInteraction.Stop,
                        is DragInteraction.Cancel -> follow = !listState.canScrollForward
                    }
                }
            }
            LaunchedEffect(listState, atBottom) { if (atBottom && !listState.isScrollInProgress) follow = true }
            suspend fun scrollToEnd(animated: Boolean) {
                val last = listState.layoutInfo.totalItemsCount - 1
                if (last < 0) return
                if (animated) listState.animateScrollToItem(last) else listState.scrollToItem(last)
                listState.scroll { scrollBy(1_000_000f) } // clamp to the very end of a tall last item
            }
            // one smooth spring to the end. animateScrollToItem lands on the item's TOP and
            // the clamp then jumped down — the "auto scroll + bounce" the user saw on every send.
            suspend fun glideToEnd() {
                androidx.compose.runtime.withFrameNanos { } // let the new items lay out first
                val last = listState.layoutInfo.totalItemsCount - 1
                if (last < 0) return
                val d = FollowScroll.distanceToEnd(listState.layoutInfo)
                if (d == null) { scrollToEnd(false); return }
                if (d > 0.5f) {
                    if (reduce) listState.scroll { scrollBy(d) }
                    else listState.animateScrollBy(d, IrisMotion.Smooth.float())
                }
            }
            // Opening a conversation lands on its newest message.
            LaunchedEffect(ui.conversation.id) {
                if (landedOn != ui.conversation.id) {
                    landedOn = ui.conversation.id
                    seenCount = messages.size
                    follow = true
                    scrollToEnd(false)
                }
            }
            // a 历史搜索 hit → scroll to that message (after the landing above), once.
            val jumpTarget by vm.jumpTo.collectAsState()
            LaunchedEffect(ui.conversation.id, jumpTarget, messages.size) {
                val target = jumpTarget ?: return@LaunchedEffect
                val idx = messages.indexOfFirst { it.id == target }
                if (idx < 0) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                follow = false
                listState.scrollToItem(idx)
                vm.jumpDone()
            }
            // A new message (sent by the user or a new reply) always brings the bottom into view.
            LaunchedEffect(messages.size) {
                val grew = messages.size > seenCount && seenCount >= 0
                seenCount = messages.size
                if (grew && messages.isNotEmpty()) { follow = true; glideToEnd() }
            }
            // Streaming text and keyboard/composer resizes keep the bottom pinned while following.
            val lastLen = messages.lastOrNull()?.content?.length ?: 0
            // Only nudge the offset while the last item is on screen: re-anchoring with scrollToItem
            // on every token makes the list jump to the item's top for a frame, which flickers.
            LaunchedEffect(lastLen, composerHeight) {
                // while a reply streams, the glide loop below owns the scroll; two writers
                // (this jump + that glide) fighting each other made the list bounce.
                if (ui.streamingId != null) return@LaunchedEffect
                if (!follow || messages.isEmpty() || listState.isScrollInProgress) return@LaunchedEffect
                val lastIdx = listState.layoutInfo.totalItemsCount - 1
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index == lastIdx
                if (lastVisible) listState.scroll { scrollBy(1_000_000f) } else scrollToEnd(false)
            }

            // While a reply streams: glide to the bottom a fraction of the remaining distance per
            // frame instead of jumping a line at a time. Stops following as soon as the user drags.
            val streamingNow = ui.streamingId != null
            LaunchedEffect(streamingNow, reduce, listState) { // 3.4.3：换对话（新 listState）时重启，不再滚旧列表
                if (!streamingNow) return@LaunchedEffect
                // frames are requested only while there is distance to glide; when idle the
                // loop sleeps (a frame request every vsync kept a 120 Hz panel at full rate all reply).
                while (true) {
                    if (!follow || listState.isScrollInProgress || messages.isEmpty()) { kotlinx.coroutines.delay(48); continue }
                    val d = FollowScroll.distanceToEnd(listState.layoutInfo)
                    when {
                        d == null -> { scrollToEnd(false); kotlinx.coroutines.delay(16) } // last item off screen: re-anchor once
                        d > 0.5f -> androidx.compose.runtime.withFrameNanos { listState.dispatchRawDelta(FollowScroll.step(d, reduce)) }
                        else -> kotlinx.coroutines.delay(48)
                    }
                }
            }

            // ---- Message list: top-down, newest at the bottom ----
            Box(
                Modifier.fillMaxSize().glassBackdrop(haze).glassSource(backdrop, Iris.colors.chatBackground)
                    // 3.5.4 第 2 包：点消息区任意处收起输入框的「粘贴」浮条（只看按下，不吃掉手势）
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            ComposerPasteBar.dismiss()
                            ComposerTray.dismiss()
                        }
                    },
            ) {
                // 外观 › 自定义背景 (inside the glass source so the composer glass blurs it too).
                // 纯色背景: no picture, blend or glow.
                val solidBg = settings.solidBackground
                if (!solidBg) ChatBackdropImage(settings.backgroundImage, settings.backgroundBlur, settings.backgroundScrim)
                // 动态混色背景 (off = the 2.2.9 look exactly: static glow on the empty home only).
                if (!solidBg && settings.dynamicBlend && settings.backgroundImage.isEmpty()) HomeDynamicBlend()
                // the soft top glow stays once a conversation starts (it used to show on the empty home only).
                if (!solidBg && settings.backgroundImage.isEmpty() && !settings.dynamicBlend) HomeAmbientGlow()
                // 3.6.7 第 2 包：太阳系背景（取代 3.6.3 的游鱼）。主页正常显示；聊天时同一层留在消息列表下面，更淡、降帧（RJ 12-16）
                if (!solidBg && settings.homeSolarOn) com.iris.localai.ui.components.HomeSolar(
                    chat = messages.isNotEmpty(),
                    // 3.6.7 第 3 包：主页空白处长按 2 秒上下拖动背景中心，松手存（主页和聊天都用）
                    offsetY = settings.solarOffsetY,
                    onOffsetY = { v -> vm.updateSettings { it.copy(solarOffsetY = v) } },
                )
                if (messages.isEmpty()) {
                    ChatEmptyState(
                        modelName = ui.readyModel?.displayName,
                        engine = ui.engine,
                        topPadding = with(density) { topBarHeight.toDp() },
                        // RJ 23:56：减掉抽屉露出的部分，拉开附件抽屉时标志和问候不跟着上下抽动
                        bottomPadding = with(density) { (composerHeight - ComposerTray.shownPx.intValue).coerceAtLeast(0).toDp() },
                    )
                } else {
                    val lastAssistantId = messages.lastOrNull { it.role == Role.ASSISTANT }?.id
                    // expand / collapse inside the list snaps to its end while the list moves.
                    // 2.7.4：只算用户拖动/甩动（贴底自动滚动不再让思考块折叠动画直接跳到终点）。
                    val listScrolling = remember(listState) { androidx.compose.runtime.mutableStateOf(false) }
                    val listDragged by listState.interactionSource.collectIsDraggedAsState()
                    LaunchedEffect(listState) {
                        androidx.compose.runtime.snapshotFlow { listDragged to listState.isScrollInProgress }.collect { (d, p) ->
                            listScrolling.value = com.iris.localai.ui.components.FoldMotion.userScrolling(listScrolling.value, d, p)
                        }
                    }
                    // 4000043：一个对话只画最新那张计划卡
                    val latestPlanStep = remember(messages) { com.iris.localai.ui.agent.PlanCards.latestId(messages.flatMap { it.agentSteps }) }
                    androidx.compose.runtime.CompositionLocalProvider(LocalListScrolling provides listScrolling, com.iris.localai.ui.agent.LocalLatestPlanStep provides latestPlanStep) {
                    LazyColumn(
                        state = listState,
                        // 3.3.5：上下边缘渐隐（滚到顶栏 / 输入框底下的内容渐渐透明，外侧轻模糊；生成中不模糊）。
                        modifier = Modifier.fillMaxSize().chatEdgeFade({ topBarHeight }, { composerHeight }, { streamingNow }),
                        // centred readable column on tablets / foldables / landscape.
                        contentPadding = PaddingValues(
                            top = with(density) { topBarHeight.toDp() } + 8.dp,
                            bottom = with(density) { composerHeight.toDp() } + 16.dp,
                            start = com.iris.localai.ui.components.readableSidePadding(),
                            end = com.iris.localai.ui.components.readableSidePadding(),
                        ),
                        verticalArrangement = Arrangement.spacedBy(IrisSpace.L),
                    ) {
                        items(messages, key = { it.id }, contentType = { it.role }) { m ->
                            // Appear is handled by MessageRow (new messages only); animateItem only moves / removes.
                            MessageRow(
                                m,
                                if (reduce) Modifier else Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = IrisMotion.Gentle.offset(),
                                    fadeOutSpec = IrisMotion.standard(),
                                ),
                            ) {
                                Column { androidx.compose.runtime.CompositionLocalProvider(LocalSelectionActions provides selActions) {
                                if (m.role == Role.USER) {
                                    UserMessage(
                                        m,
                                        onEdit = { draftBeforeEdit = EditDraft.stash(input, editingId, draftBeforeEdit); editingId = m.id; editMode = EditMode.DEFAULT; input = m.content; scope.launch { delay(50); runCatching { inputFocus.requestFocus() } } },
                                        // 4000045（#43）：单击 = 编辑后重新发送；生成中 / 已在改这条时单击不做事
                                        onTap = if (EditDraft.tapEdits(ui.isGenerating, editingId, m.id)) ({
                                            draftBeforeEdit = EditDraft.stash(input, editingId, draftBeforeEdit); editingId = m.id; editMode = EditMode.DEFAULT; input = m.content
                                            scope.launch { delay(50); runCatching { inputFocus.requestFocus() } }
                                        }) else null,
                                        onSwitchVersion = { v -> vm.switchVersion(m.id, v) },
                                        onDelete = { deletingMsg = m },
                                    )
                                } else {
                                    // 角色卡: the card's avatar + name above each of its replies.
                                    character?.let { ch ->
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = IrisSpace.XS)) {
                                            CharacterAvatar(ch.avatar, ch.card.name, 26.dp)
                                            Spacer(Modifier.width(IrisSpace.S))
                                            Text(ch.card.name, style = IrisType.secondary, color = Iris.colors.textSecondary, maxLines = 1)
                                        }
                                    }
                                    AssistantMessage(
                                        message = m,
                                        streaming = m.id == ui.streamingId,
                                        isLast = m.id == lastAssistantId,
                                        expectThinking = ui.supportsThinking && ui.deepThinking,
                                        speaking = speakingId == m.id,
                                        onRegenerate = vm::regenerate,
                                        onSpeak = { vm.speak(m.id) },
                                        onStopSpeaking = vm::stopSpeaking,
                                        streamText = { streamState.value?.takeIf { it.id == m.id }?.text },
                                        status = if (m.id == ui.streamingId) replyStatus else null,
                                        onShowPrompt = { promptView = m.id },
                                        // 2.0.x: edit the reply in place (same composer edit mode as a user message).
                                        onEdit = {
                                            draftBeforeEdit = EditDraft.stash(input, editingId, draftBeforeEdit)
                                            editingId = m.id; editMode = EditMode.DEFAULT
                                            input = ThinkParser.parse(m.content).answer
                                            scope.launch { delay(50); runCatching { inputFocus.requestFocus() } }
                                        },
                                        onRemember = { remembering = m },
                                        onSwitchVersion = { v -> vm.switchVersion(m.id, v) },
                                        onAcceptMemory = { vm.acceptMemorySuggestion(m.id) },
                                        onDismissMemory = { vm.dismissMemorySuggestion(m.id) },
                                        onDelete = if (m.id == ui.streamingId) null else ({ deletingMsg = m }),
                                    )
                                }
                                if (ui.context.compactedMessages > 0 && m.id == ui.conversation.compaction?.upToId) {
                                    Spacer(Modifier.height(IrisSpace.L))
                                    CompactionDivider(ui.context.compactedMessages, onClear = vm::clearCompaction)
                                }
                                if (m.id == ui.conversation.contextStartAfterId) {
                                    Spacer(Modifier.height(IrisSpace.L))
                                    ContextBreakDivider(onClear = vm::clearContextBreak)
                                }
                                } }
                            }
                        }
                        // messages sent while a reply runs (补充), answered / read next; tap = cancel.
                        items(queued.filter { it.convId == ui.conversation.id }, key = { "queued-" + it.id }) { q ->
                            QueuedBubble(q, if (reduce) Modifier else Modifier.animateItem(fadeInSpec = IrisMotion.standard(), placementSpec = IrisMotion.Gentle.offset(), fadeOutSpec = IrisMotion.standard())) {
                                vm.cancelQueued(q.id)
                            }
                        }
                    }
                    }
                }
            }

            // 4.0.0 Beta4 第3包（RJ 12-22）：下雪图层——在消息内容之上，但在顶栏、输入框（下面才画）
            // 和侧边栏 / 侧边栏遮罩（ModalNavigationDrawer 画在整个内容之上）之下。放在玻璃取样层外面，输入框玻璃不糊雪。
            com.iris.localai.ui.v4.ChristmasSnowOverlay(
                enabled = com.iris.localai.ui.v4.SnowGate.on,
                dark = Iris.colors.isDark,
            )

            // ---- Top bar: solid, no translucent scrim over the messages (user request, 1.5.0) ----
            // with a custom background the bar (status-bar area included) is see-through like
            // the cards, so the picture runs full-bleed to the top edge instead of being cut off.
            // Kimi-style floating top bar — no flat full-width bar; two round buttons and a
            // model pill float on a transparent background so the chat scrolls under them.
            Column(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { topBarHeight = it.height }
                    .statusBarsPadding(),
            ) {
                // Identical 42 dp side buttons at the same 16 dp edge inset; the model pill follows the
                // menu button on the left (2.2.13), never closer than 8 dp to either button.
                // 3.0.0 Beta6 自定布局: the four buttons sit in the 顶栏 slots of [homeLayout]
                // (default = menu, 模型, 角色 on the left, 新建对话 on the right). Pills on the left share
                // what is left after the round buttons; a narrow row shrinks 角色 to the card's avatar.
                androidx.compose.foundation.layout.BoxWithConstraints(
                    Modifier.fillMaxWidth().height(IrisDimens.topBarHeight + 14.dp).padding(horizontal = IrisDimens.screenMargin), // 3.4.3：按钮 40 → 46，顶栏同加 6 dp
                    contentAlignment = Alignment.Center,
                ) {
                    val roundCount = listOf(HomeItem.MENU, HomeItem.NEW_CHAT).size
                    val pillRoom = maxWidth - (IrisDimens.topBarControl + IrisDimens.space8) * roundCount
                    val compactChar = CharacterPick.compact(pillRoom.value.toInt(), character != null)
                    val topItem: @Composable (HomeItem, Modifier) -> Unit = { item, m ->
                        when (item) {
                            // 3.5.2（I-048）：点一下仍开侧边栏；长按 / 按住往下拖 = 掉出当前对话的快捷胶囊
                            HomeItem.MENU -> MenuCapsuleButton(
                                capsule, I18n.s(R.string.chat_f8dce1), Modifier.tourTarget(TourId.MENU).tourTarget(TourId.CHAT_FILES), // 3.7.0：聊天文件管理在 ☰ 下拉里
                                size = IrisDimens.topBarControl, iconSize = IrisDimens.topBarIcon,
                                onTap = { hideKeyboard(); scope.launch { drawer.open() } },
                                onPick = pickCapsule,
                            )
                            HomeItem.MODEL -> ModelTitle(
                                ui.engine,
                                m
                                    .onGloballyPositioned { pillBounds = it.boundsInRoot() }
                                    .tourTarget(TourId.MODEL)
                                    // hidden while the morphing surface stands in for it
                                    .graphicsLayer { alpha = if (modelMenu || modelMorph.value > 0f) 0f else 1f },
                            ) { hideKeyboard(); charMenu = false; modelMenu = true }
                            HomeItem.CHARACTER -> CharacterTitle(
                                character, compactChar,
                                (if (compactChar) Modifier else m)
                                    .onGloballyPositioned { charPillBounds = it.boundsInRoot() }
                                    .tourTarget(TourId.CHARACTER)
                                    // hidden while its panel (which morphs from it) is showing — same as 模型
                                    .graphicsLayer { alpha = if (charMenu || charMorph.value > 0f) 0f else 1f },
                                expanded = { charMorph.value },
                            ) { hideKeyboard(); modelMenu = false; charMenu = !charMenu }
                            HomeItem.NEW_CHAT -> FloatingIconButton(IrisIcons.NewChat, I18n.s(R.string.chat_1ac07a), Modifier.tourTarget(TourId.NEW_CHAT), size = IrisDimens.topBarControl, enabled = messages.isNotEmpty(), iconSize = IrisDimens.topBarIcon) { vm.newChat() }
                            else -> {}
                        }
                    }
                    // 3.7.0：顶栏分 左 / 中 / 右 三区（主页布局页同一套），中区在顶栏正中；左区里的胶囊让出中区后再缩
                    TopBarZones(
                        start = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                                homeLayout.start(HomeLayout.Row.TOP).forEach { androidx.compose.runtime.key(it) { topItem(it, Modifier.weight(1f, fill = false)) } }
                            }
                        },
                        center = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                                homeLayout.center(HomeLayout.Row.TOP).forEach { androidx.compose.runtime.key(it) { topItem(it, Modifier.widthIn(max = 150.dp)) } }
                            }
                        },
                        end = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                                homeLayout.end(HomeLayout.Row.TOP).forEach { androidx.compose.runtime.key(it) { topItem(it, Modifier.widthIn(max = 150.dp)) } }
                            }
                        },
                        hasCenter = homeLayout.center(HomeLayout.Row.TOP).isNotEmpty(),
                        hasEnd = homeLayout.end(HomeLayout.Row.TOP).isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // 3.5.2（I-048）：无痕模式时顶栏下方的标识，点一下关闭无痕；4.0.0 Beta4 第 6 包改成安静的半透明小胶囊「无痕」
                if (incognito) {
                    IncognitoBadge(Modifier.align(Alignment.CenterHorizontally).padding(top = IncognitoBadgeSpec.TOP_GAP_DP.dp)) {
                        if (ui.conversation.messages.isNotEmpty()) capsuleCloseIncognito = true else vm.stopIncognito()
                    }
                }
                // the hairline progress bar under the top bar is gone — the pill above the
                // composer (with % and 「取消」) is the one place that shows a model load.
            }

            // ---- Performance overlay (opt-in, only while generating) ----
            if (settings.perfOverlay) {
                PerfOverlay(
                    vm, generating = ui.isGenerating,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = with(density) { topBarHeight.toDp() } + IrisSpace.XS, end = IrisSpace.S),
                )
            }

            // ---- Scroll-to-bottom ----
            AnimatedVisibility(
                // 4.0.0 Beta6 第6包：跟随出字时（follow）不显示——以前每长一行就「不在底部」一瞬，按钮一闪一闪。
                visible = !atBottom && !follow && messages.isNotEmpty(),
                enter = fadeIn(IrisMotion.enter()) + scaleIn(IrisMotion.enter(), initialScale = 0.8f),
                exit = fadeOut(IrisMotion.standard()) + scaleOut(IrisMotion.standard(), targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { composerHeight.toDp() } + IrisSpace.S),
            ) {
                PressableIcon(
                    IrisIcons.ChevronDown, I18n.s(R.string.chat_5d94f1), size = 40.dp, iconSize = 22.dp,
                    modifier = Modifier.glass(backdrop, CircleShape, GlassStyle(tint = c.glassTintOpaque)),
                ) { follow = true; scope.launch { scrollToEnd(true) } }
            }

            // 3.2.0: no opaque strip behind the gesture bar any more (user: it cut the reply text in
            // half under the composer); the chat scrolls under the home pill like with a custom
            // background. The composer keeps navigationBarsPadding so it still sits above the pill.
            // ---- Composer (frosted glass) ----
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { composerHeight = it.height }
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = com.iris.localai.ui.components.readableSidePadding(Adaptive.chatMaxWidth + IrisSpace.XL))
                    .padding(horizontal = IrisDimens.screenMargin, vertical = IrisDimens.space8), // 3.2.0：与顶栏同为 16dp 边距
            ) {
                SlowLoadBanner(ui.engine, backdrop = backdrop, onUseCpu = vm::switchLoadingModelToCpu)
                NoticeBanner(ui.notice, backdrop = backdrop, onDismiss = vm::dismissNotice)
                ModelRestoreBanner(vm.modelRestore.collectAsState().value, backdrop, onBack = vm::acceptModelRestore, onDismiss = vm::dismissModelRestore)
                // 计划卡片 (kept until the plan is done or cleared).
                PlanCard(currentPlan, backdrop, onClear = vm::clearPlan)
                // 3.5.4 第 2 包（RJ 22:37）：状态胶囊与上下文胶囊都放左边、上下叠；右边专门给附件耳朵。
                // 加载时先只有状态（「加载中…」），加载完上下文胶囊出来，把状态胶囊顶到上面。
                val showMeter = messages.isNotEmpty() && ui.context.limit > 0
                val act = if (ui.isGenerating) activity else warming
                // 3.7.8（RJ 12-20）：上下文胶囊放回右边，左边留给状态胶囊，像原来一样左右各一颗
                val trayStart: @Composable () -> Unit = {
                    ActivityIndicator(ui.engine, act, backdrop, onCancelLoad = vm::cancelLoad, compact = true)
                }
                val trayEnd: @Composable () -> Unit = {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showMeter && ui.engine !is EngineState.Loading,
                        enter = androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.fadeOut(),
                    ) {
                        ContextMeter(ui.context, onClick = { showContext = true }, modifier = Modifier.clip(IrisRadius.pillShape).background(Iris.colors.surface).border(IrisDimens.hairline + 0.1.dp, Iris.colors.outline.copy(alpha = 0.55f), IrisRadius.pillShape).heightIn(min = TrayCapsule.HEIGHT_DP.dp))
                    }
                }
                // 3.5.4（RJ 12-13 00:20「碍眼，去掉」）：输入框上方的剪贴板提示条不再显示。
                Composer(
                    focusRequester = inputFocus,
                    // 3.6.5 方案 E；3.7.5（RJ 12-19）经典输入框砍掉；4.0.0 Beta6 起 Composer 只有新输入框，不再传 modern
                    state = ComposerState(
                        text = input,
                        editing = editingId != null,
                        editMode = EditMode.shown(
                            editing = editingId != null,
                            editingReply = editingId != null && ui.conversation.messages.firstOrNull { it.id == editingId }?.role == Role.ASSISTANT,
                            mode = editMode,
                        ),
                        generating = ui.isGenerating,
                        deepThinking = ui.deepThinking,
                        thinkLevel = settings.thinkLevel,
                        thinkingSupported = ui.supportsThinking,
                        listening = listening,
                        micLevel = micLevel,
                        transcribing = transcribing,
                        resourceTier = settings.resourceTier,
                        resourceNote = vm.resourceStatus(tierApply, ui.engine),
                        agentMode = agentSettings.agentMode,
                        webSearch = settings.chatWebSearch,
                        attachments = pending,
                        refs = refs,
                    ),
                    refCatalog = vm::refCatalog,
                    onAddRef = { r ->
                        refs = TurnRefs.add(refs, r)
                        // a referenced skill / tool runs through tools → 智能体 on right away (not only at send).
                        if (TurnRefs.needsAgent(refs, agentSettings.agentMode)) { vm.setAgentMode(true); vm.showNotice(ComposerText.AGENT_FOR_REF) }
                    },
                    onRemoveRef = { r -> refs = refs - r },
                    onHoldToTalkCancel = { if (listening) { listening = false; vm.dictation.cancel(); (dictOrig ?: dictBase)?.let { com.iris.localai.ui.chat.ComposerCursor.place(it, null); input = it }; dictBase = null; dictOrig = null; dictTail = "" } },
                    // 3.6.2（RJ 12-13「默认用系统，长按才用我们的」）：点 = 系统相机 / 系统相册，长按 = 自带的
                    onTakePhoto = { if (pending.size >= Attachments.MAX_PER_MESSAGE) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) else launchCamera() },
                    onPickPhotos = { if (pending.size >= Attachments.MAX_PER_MESSAGE) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) else systemPhotos() },
                    onTakePhotoLong = { if (pending.size >= Attachments.MAX_PER_MESSAGE) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) else openInAppCamera() },
                    onPickPhotosLong = { if (pending.size >= Attachments.MAX_PER_MESSAGE) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) else openInAppGallery() },
                    onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
                    onRemoveAttachment = { a -> pending = pending - a; vm.discardAttachments(listOf(a)) },
                    onMoveAttachment = { from, to -> pending = AttachmentOrder.move(pending, from, to) },
                    onReplaceAttachment = { old, new -> pending = pending.map { if (it.path == old.path) new else it }; vm.discardAttachments(listOf(old)) },
                    onToggleAgent = {
                        val on = !agentSettings.agentMode
                        // skills / tools need the agent — turning it off drops the references.
                        if (!on) refs = emptyList()
                        vm.toggleAgentMode(on) // 3.4.0：不再弹「已切换到…模式」，胶囊本身已显示
                    },
                    onToggleWeb = vm::toggleWebSearch,
                    onThinkingUnsupported = { vm.showNotice(ComposerText.THINK_UNSUPPORTED) },
                    backdrop = backdrop,
                    onResourceTier = vm::setResourceTier,
                    onTextChange = { input = it; vm.onUserActivity() },
                    layout = homeLayout,
                    trayStart = trayStart,
                    trayEnd = trayEnd,
                    onSend = {
                        val askedBefore = settings.askedNotificationPermission || android.os.Build.VERSION.SDK_INT < 33
                        val id = editingId
                        // 2.0.x: editing a reply saves an edited version; editing a user message re-sends it.
                        val editingReply = id != null && ui.conversation.messages.firstOrNull { it.id == id }?.role == Role.ASSISTANT
                        // 3.3.4：被拒收（看别的会话、正在生成、消息已不在等）时保留输入框、附件、引用和编辑状态。
                        // 4000046：改用户消息选「编辑」= 只改这条的字并保存（后面不动、不生成）；「重发」照旧
                        val ok = if (id != null) { if (editingReply) vm.editAssistant(id, input) else if (editMode == EditMode.EDIT) vm.editTextOnly(id, input) else vm.editAndResend(id, input) }
                        else vm.send(input, pending, refs).also { if (it) { pending = emptyList(); refs = emptyList() } }
                        if (ok) {
                            // Beta8：真的收下了才问通知 / 后台运行（没模型被拒收时不弹无关授权）
                            // Beta8 第3包：只改字保存（改回复 / 编辑用户消息）不生成，不问通知和后台运行
                            val generates = id == null || (!editingReply && editMode != EditMode.EDIT)
                            if (generates) { maybeAskNotifications(); if (askedBefore) maybeAskBattery() }
                            feedback.perform(FeedbackEvent.SEND)
                            hideKeyboard()
                            ComposerTray.dismiss()
                            // 4000045：改完发出后把进编辑前的草稿放回
                            input = if (id != null) EditDraft.restore(draftBeforeEdit) else ""
                            if (id != null) draftBeforeEdit = null
                            editingId = null
                        }
                    },
                    onStop = vm::stop,
                    // long-press 发送 while generating → stop the reply, this is a new turn.
                    onInterruptSend = {
                        // 3.3.4：拒收时不清空输入框/附件/引用/编辑状态。
                        if (vm.send(input, pending, refs, interrupt = true)) {
                            pending = emptyList(); refs = emptyList()
                            feedback.perform(FeedbackEvent.SEND)
                            hideKeyboard(); input = if (editingId != null) EditDraft.restore(draftBeforeEdit) else ""; draftBeforeEdit = null; editingId = null
                        }
                    },
                    onCancelEdit = { editingId = null; input = EditDraft.restore(draftBeforeEdit); draftBeforeEdit = null }, // 4000045：✕ 退出编辑放回原草稿
                    onEditMode = { editMode = it },
                    onToggleThinking = { vm.toggleThinking(!vm.state.value.deepThinking) },
                    onThinkLevel = { vm.setThinkLevel(it) },
                    onHoldToTalkStart = { /* keep the keyboard (user: 语音输入会中断键盘) */ withMic { listening = true; dictOrig = input; com.iris.localai.voice.DictationText.splitAt(input, com.iris.localai.ui.chat.ComposerCursor.start, com.iris.localai.ui.chat.ComposerCursor.end).let { (b, t) -> dictBase = b; dictTail = t }; if (settings.dictationPolish) com.iris.localai.voice.WordFix.preload(context); vm.dictation.warmLanguage = settings.asrLanguage; vm.dictation.start() } },
                    onHoldToTalkEnd = {
                        if (listening) {
                            listening = false
                            transcribing = true
                            val base = dictBase ?: input
                            val tail = if (dictBase != null) dictTail else ""
                            val shown = dictPartial
                            scope.launch {
                                val text = try {
                                    vm.dictation.finish(settings.asrLanguage)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    android.util.Log.w("ChatScreen", "dictation failed", t)
                                    vm.showNotice(I18n.s(R.string.chat_fcf82a, t.message ?: t.javaClass.simpleName))
                                    ""
                                } finally {
                                    transcribing = false
                                }
                                dictBase = null; dictOrig = null; dictTail = ""
                                // 定稿：整段识别结果替换实时文字；整段没认出时保留实时文字。
                                val raw = com.iris.localai.voice.DictationText.pickFinal(text, shown)
                                // 4.0.0 Beta3：先按常用词库改同音错字（几毫秒，不用模型；词库没加载好就跳过），再去语气词、补标点
                                val fixed = if (settings.dictationPolish) com.iris.localai.voice.WordFix.fixIfReady(raw, com.iris.localai.voice.Hotwords.parse(settings.asrHotwords)) else raw
                                val head = com.iris.localai.voice.DictationText.head(base, if (settings.dictationPolish) com.iris.localai.voice.DictationPolish.polish(fixed) else raw, tail)
                                com.iris.localai.ui.chat.ComposerCursor.place(head + tail, head.length)
                                input = head + tail
                            }
                        }
                    },
                    onVoiceMode = {
                        hideKeyboard()
                        withMic {
                            // 3.3.5：单击直接进全屏语音通话（3.4.6 起对话条样式已删除）。
                            voiceThrow.pending = true // 全屏：按钮抛出成光球（3.1.3 的动画回来）
                            voiceMode = true
                        }
                    },
                    onVoiceBounds = { voiceThrow.button = it },
                    voiceAlpha = { if (voiceThrow.flying) 0f else 1f },
                )
            }

            // 3.1.3：从语音按钮进入时按钮「抛出」落成光球（VoiceThrow）；快捷方式进入 / 减少动效照旧。
            val throwing by remember(reduce) { androidx.compose.runtime.derivedStateOf { voiceThrow.flying && VoiceThrow.shouldFly(reduce, voiceThrow.button != null) } }
            LaunchedEffect(voiceMode) {
                if (voiceMode && voiceThrow.pending && VoiceThrow.shouldFly(reduce, voiceThrow.button != null)) voiceThrow.fly()
                voiceThrow.pending = false
                if (!voiceMode) { voiceThrow.orb = null; voiceThrow.progress.snapTo(1f) } // 飞到一半关掉：按钮立即复原
            }
            AnimatedVisibility(
                visible = voiceMode,
                enter = when {
                    reduce -> fadeIn(snap())
                    throwing -> fadeIn(androidx.compose.animation.core.tween(VoiceThrow.FADE_MS))
                    else -> fadeIn(IrisMotion.enter()) + scaleIn(IrisMotion.enter(), initialScale = 0.96f)
                },
                exit = if (reduce) fadeOut(snap()) else fadeOut(IrisMotion.exit()) + scaleOut(IrisMotion.exit(), targetScale = 0.97f),
            ) {
                VoiceOverlay(
                    vm = vm, onClose = { voiceMode = false },
                    landing = if (throwing) ({ voiceThrow.landing }) else ({ 1f }),
                    onOrbBounds = { voiceThrow.orb = it },
                )
            }
            if (voiceMode && throwing) VoiceThrowLayer(voiceThrow, Iris.colors.accent)
        }

            // ---- 2.2.7: model pill → panel morph, above everything in this screen ----
            val reduceMorph = LocalReduceMotion.current
            LaunchedEffect(modelMenu) {
                modelMorph.animateTo(
                    if (modelMenu) 1f else 0f,
                    IrisMotion.progress(if (reduceMorph) IrisMotion.MORPH_REDUCED_MS else IrisMotion.MORPH_MS),
                )
            }
            androidx.activity.compose.BackHandler(enabled = modelMenu) { modelMenu = false }
            val pb = pillBounds
            if (pb != null && (modelMenu || modelMorph.value > 0f)) {
                val current = (ui.engine as? EngineState.Ready)?.model?.path ?: (ui.engine as? EngineState.Loading)?.model?.path
                ModelMorphPanel(
                    progress = { modelMorph.value },
                    expanded = modelMenu,
                    pillInRoot = pb,
                    engine = ui.engine,
                    models = models,
                    currentPath = current,
                    onDismiss = { modelMenu = false },
                    onPick = { m ->
                        modelMenu = false
                        val locked = ui.isGenerating || backgroundRunId != null
                        if (m.path != current) { if (locked) vm.noteSwitchBlocked() else vm.loadModel(m) }
                    },
                    onManage = { modelMenu = false; onOpenModels() },
                    // free the model's memory; disabled while a reply / background run is going.
                    unloadEnabled = !(ui.isGenerating || backgroundRunId != null),
                    onUnload = { modelMenu = false; confirmUnload = true },
                    onLiveParams = { modelMenu = false; liveParams = true },
                    speedTier = settings.resourceTier,
                    onSpeedTier = vm::setResourceTier,
                )
            }
            if (liveParams) {
                val (lpShown, lpRemote, lpOver) = remember(ui.engine) { vm.liveParamsTarget() }
                LiveParamsSheet(settings, lpShown, lpRemote, lpOver, onUpdate = { vm.updateSettings(it) }, onDismiss = { liveParams = false })
            }
            // ---- 2.3.3: 角色 pill → panel morph (same pattern as the model panel) ----
            LaunchedEffect(charMenu) {
                charMorph.animateTo(
                    if (charMenu) 1f else 0f,
                    IrisMotion.progress(if (reduceMorph) IrisMotion.MORPH_REDUCED_MS else IrisMotion.MORPH_MS),
                )
            }
            androidx.activity.compose.BackHandler(enabled = charMenu) { charMenu = false }
            val cb = charPillBounds
            if (cb != null && (charMenu || charMorph.value > 0f)) {
                val cards by androidx.compose.runtime.produceState(emptyList<CharacterStore.Entry>(), charMenu) {
                    if (charMenu) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.characterEntries() }
                }
                val compactChar = cb.width < 60f * androidx.compose.ui.platform.LocalDensity.current.density && character != null
                CharacterMorphPanel(
                    progress = { charMorph.value },
                    expanded = charMenu,
                    pillInRoot = cb,
                    current = character,
                    compact = compactChar,
                    cards = cards,
                    onDismiss = { charMenu = false },
                    onPick = { id -> charMenu = false; vm.pickCharacter(id) },
                    onManage = { charMenu = false; onOpenCharacters() },
                    onEdit = { id -> charMenu = false; com.iris.localai.ui.character.CharacterNav.editId = id; onOpenCharacters() },
                )
            }
            // ---- 3.5.2（I-048）：☰ 下拉胶囊（根 Box 覆盖层，盖在顶栏与消息之上） ----
            LaunchedEffect(capsule.open) { if (capsule.open) hideKeyboard() }
            val capsuleEntries = remember(ui.conversation.messages.isNotEmpty(), incognito, ui.isGenerating, backgroundRunId) {
                MenuCapsule.all(
                    hasCurrent = ui.conversation.messages.isNotEmpty(),
                    incognito = incognito,
                    busy = ui.isGenerating || backgroundRunId != null,
                )
            }
            MenuCapsuleOverlay(capsule, capsuleEntries, incognito, onPick = pickCapsule)
            // 3.3.5「选择文本」：根 Box 覆盖层（不用全屏 Dialog）。
            selectTextOf?.let { t ->
                LaunchedEffect(Unit) { hideKeyboard() }
                SelectTextPage(t, selActions, onClose = { selectTextOf = null })
            }
    }
    }

    // 3.5.2（I-048）胶囊里的重命名 / 删除 / 关闭无痕
    // ---- 3.6.0 自带相机 / 相册 ----
    inAppShot?.let { f ->
        InAppCamera(
            file = f,
            onDone = { shot -> inAppShot = null; addPicked(listOf(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", shot))) },
            onCancel = { inAppShot = null; f.delete() },
            onFallback = { inAppShot = null; f.delete(); launchCamera() },
            onGallery = { inAppShot = null; f.delete(); openInAppGallery() },
        )
    }
    if (inAppGallery) {
        InAppGallery(
            room = (Attachments.MAX_PER_MESSAGE - pending.size).coerceAtLeast(0),
            onPick = { uris -> inAppGallery = false; addPicked(uris) },
            onSystem = { inAppGallery = false; systemPhotos() },
            onCancel = { inAppGallery = false },
        )
    }
    if (capsuleRename) {
        val conv = ui.conversation
        com.iris.localai.ui.components.TextInputDialog(
            title = I18n.s(R.string.chat_c8ce4b),
            initial = conv.title,
            onConfirm = { vm.rename(conv.id, it.trim()) },
            onDismiss = { capsuleRename = false },
        )
    }
    if (capsuleDelete) {
        val conv = ui.conversation
        ConfirmDialog(
            title = I18n.s(R.string.cap352_delete_title),
            message = I18n.s(if (incognito) R.string.cap352_delete_incog_msg else R.string.cap352_delete_msg),
            confirmText = I18n.s(R.string.chat_2f4aad),
            onConfirm = { vm.delete(conv.id) },
            onDismiss = { capsuleDelete = false },
        )
    }
    if (capsuleFiles) ChatFilesSheet(ui.conversation, onDismiss = { capsuleFiles = false })
    if (capsuleCloseIncognito) {
        ConfirmDialog(
            title = I18n.s(R.string.cap352_close_title),
            message = I18n.s(R.string.cap352_close_msg),
            confirmText = I18n.s(R.string.cap352_close),
            onConfirm = { vm.stopIncognito() },
            onDismiss = { capsuleCloseIncognito = false },
        )
    }

    // 加载前内存预检 (仍要加载 / 取消).
    val memWarn by vm.memWarn.collectAsStateWithLifecycle()
    memWarn?.let { (m, msg) -> MemoryLoadDialog(m, msg, onConfirm = { vm.confirmMemLoad() }, onDismiss = vm::dismissMemWarn) }

    if (confirmUnload) {
        ConfirmDialog(
            title = I18n.s(R.string.r401_unload_title),
            message = I18n.s(R.string.r401_unload_msg),
            confirmText = I18n.s(R.string.r401_unload_ok),
            onConfirm = { vm.unloadModel() },
            onDismiss = { confirmUnload = false },
        )
    }
    deletingMsg?.let { m ->
        ConfirmDialog(
            title = I18n.s(R.string.del244_title),
            message = I18n.s(if (MessageVersions.count(m) > 1) R.string.del244_message_versions else R.string.del244_message),
            confirmText = I18n.s(R.string.del244_delete),
            onConfirm = { vm.deleteMessage(m.id); deletingMsg = null },
            onDismiss = { deletingMsg = null },
        )
    }
    remembering?.let { m ->
        RememberDialog(
            initial = vm.memoryEntryFor(m),
            suggested = vm.suggestMemoryTarget(vm.memoryEntryFor(m)),
            onSave = { text, target -> vm.rememberText(text, target) },
            onDismiss = { remembering = null },
        )
    }
    promptView?.let { id ->
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        val calls = remember(id) { vm.promptCalls(id) }
        IrisDialog(
            onDismiss = { promptView = null }, title = I18n.s(R.string.chat_c7c46c),
            confirmText = I18n.s(R.string.ui_b15d91), onConfirm = { promptView = null },
            dismissText = I18n.s(R.string.ui_79d3ab), onDismissClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(vm.promptText(id))) },
        ) {
            PromptViewBody(calls)
        }
    }
    selTranslate?.let { t ->
        SelectionTranslateDialog(t, translator, onDismiss = { selTranslate = null }, onQuote = { tr -> input = SelectionMenuText.quoteInto(input, tr) })
    }
    // `screen` was blocked → the matching guide (无障碍 / 受限设置 / 识图模型).
    val ttsSetup by vm.ttsSetup.collectAsStateWithLifecycle()
    if (ttsSetup) IrisDialog(
        onDismiss = { vm.ttsSetup.value = false }, title = I18n.s(R.string.v342_tts_title),
        confirmText = I18n.s(R.string.v342_tts_go), onConfirm = { vm.ttsSetup.value = false; onOpenVoiceSettings() },
    ) { Text(I18n.s(R.string.v342_tts_body), style = IrisType.body, color = Iris.colors.textSecondary) }
    guiSetup?.let { b -> GuiSetupDialog(b, onDismiss = vm::dismissGuiSetup, onPickModel = { vm.dismissGuiSetup(); onOpenModels() }) }
    // a tool of the chat running in the background asks only once that chat is on screen.
    LaunchedEffect(permissionAsk != null && backgroundRunId != null) {
        if (permissionAsk != null && backgroundRunId != null) vm.showNotice(I18n.s(R.string.chat_3b8d7a))
    }
    permissionAsk?.takeIf { backgroundRunId == null }?.let { ask ->
        // tapping outside folds the question into a corner pill; only the buttons answer it.
        var collapsed by remember(ask.answer) { mutableStateOf(false) }
        if (collapsed) AgentPermissionPill(ask.toolLabel, with(density) { composerHeight.toDp() } + 12.dp) { collapsed = false }
        else AgentPermissionDialog(ask.toolLabel, ask.toolName, ask.preview, alwaysPrefix = ask.alwaysPrefix, onCollapse = { collapsed = true }, onAnswer = vm::answerPermission)
    }
    if (showContext) {
        ContextSheet(
            usage = ui.context,
            globalStrategy = ContextStrategy.of(settings.contextStrategy),
            keepTurns = settings.contextKeepTurns,
            summary = ui.conversation.summary,
            hasMessages = ui.conversation.messages.isNotEmpty(),
            onStrategy = vm::setConversationStrategy,
            onBreakHere = vm::startNewContextHere,
            onClearBreak = vm::clearContextBreak,
            onClearSummary = vm::clearSummary,
            onDismiss = { showContext = false },
            compactionText = ui.conversation.compaction?.let { Compactor.render(it) }.orEmpty(),
            onCompact = vm::compactNow,
            onClearCompaction = vm::clearCompaction,
            showStrategy = settings.developerMode,
            contextLength = vm.loadedContext().first,
            trainContext = vm.loadedContext().second,
            onContextLength = vm::setContextLength,
        )
    }
}
