package com.iris.localai.ui.chat

import kotlinx.coroutines.flow.first
import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import androidx.compose.runtime.key

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.Attachment
import com.iris.localai.data.TurnRef
import com.iris.localai.engine.resources.ResourceTier
import com.iris.localai.ui.components.TierSlider
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.tourTarget
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import com.iris.localai.ui.components.floatingSurface
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.ToggleChip
import com.iris.localai.ui.components.pulse
import com.iris.localai.ui.glass.GlassBackdrop
import com.iris.localai.ui.glass.glass
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.chatScaled
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.ui.motion.motion

data class ComposerState(
    val text: String,
    val editing: Boolean,
    val generating: Boolean,
    val deepThinking: Boolean,
    val thinkingSupported: Boolean,
    /** 思考档位 (0 none chosen, 1 低, 2 中, 3 高). */
    val thinkLevel: Int = 0,
    val listening: Boolean,
    val micLevel: Float,
    val transcribing: Boolean,
    /** resource tier ordinal (低/中/高/全部) — how much of the phone inference may use. */
    val resourceTier: Int = ResourceTier.DEFAULT.ordinal,
    /** one short status of the last tier change, from what the engine really did (null = none). */
    val resourceNote: String? = null,
    /** 智能体 mode (tools on); false = 对话. */
    val agentMode: Boolean = false,
    /** 3.7.5：对话模式的「联网」开着。 */
    val webSearch: Boolean = false,
    /** files / pictures waiting to be sent with the next message. */
    val attachments: List<Attachment> = emptyList(),
    /** 2.2 「技能」: skills / tools picked for the next message (chips above the text). */
    val refs: List<TurnRef> = emptyList(),
)

/** the round action (empty input = 语音对话). 2.2: the face of the one voice capsule ([VoiceCapsule]). */
enum class ComposerAction { STOP, SEND, VOICE }

/** which round action shows (pure, unit-tested). */
/** 2.7.3/2.7.4：按住说话时输入框与「正在听」提示的关系（纯函数，单测覆盖）。 */
object DictationOverlay {
    /**
     * NONE = 没在录；FULL = 输入框为空，提示盖住输入框（原样）；
     * TEXT = 有文字：提示原地淡出（不位移、不占高度），输入框可见且不跳。
     */
    enum class Mode { NONE, FULL, TEXT }
    fun of(recording: Boolean, text: String): Mode = when {
        !recording -> Mode.NONE
        text.isEmpty() -> Mode.FULL
        else -> Mode.TEXT
    }
    /** 有文字时上滑到取消区：「松开取消」以叠层盖在输入框上（不改布局）。 */
    fun cancelOverlay(mode: Mode, cancelArmed: Boolean): Boolean = mode == Mode.TEXT && cancelArmed
}

object ComposerActions {
    /** 2.7.4：[recording]（按住说话 / 识别中）时保持语音样式，识别文字写进输入框也不变成「发送」，松手定稿后才按文字切换。 */
    fun of(generating: Boolean, hasText: Boolean, hasAttachments: Boolean = false, recording: Boolean = false): ComposerAction = when {
        recording && !generating -> ComposerAction.VOICE
        // typing while a reply runs sends (a 补充, or 「停/等等…」 interrupts); empty = 停止.
        hasText || hasAttachments -> ComposerAction.SEND
        generating -> ComposerAction.STOP
        else -> ComposerAction.VOICE
    }
}

/**
 * 3.4.0 输入框自动增高的上限（行数，纯函数）：约占屏高 30%（键盘弹起时 20%），至少 3 行、最多 10 行；
 * 超过后框内滚动。
 */
object ComposerInput {
    const val LINE_DP = 24
    const val MIN_LINES = 3
    const val MAX_LINES = 10
    fun maxLines(screenHeightDp: Int, imeOpen: Boolean): Int {
        val share = if (imeOpen) 0.20f else 0.30f
        return ((screenHeightDp * share) / LINE_DP).toInt().coerceIn(MIN_LINES, MAX_LINES)
    }
}

/** composer texts (unit-tested). */
object ComposerText {
    val CHAT: String get() = I18n.s(R.string.chat_859362)
    val AGENT: String get() = I18n.s(R.string.chat_72fbb9)
    // 3.4.0：占位文案缩短
    val PLACEHOLDER: String get() = I18n.s(R.string.v340_ph)
    val AGENT_PLACEHOLDER: String get() = I18n.s(R.string.v340_ph_agent)
    // minimal composer. 1.10.2: the 「+」 menu is gone — voice input is the press-and-hold
    // mic again (right of the pills) and 语音对话 is the round button when the input is empty.
    val THINK: String get() = I18n.s(R.string.chat_21d68b)
    val THINK_UNSUPPORTED: String get() = I18n.s(R.string.chat_e3d835)
    val LISTENING: String get() = I18n.s(R.string.chat_c8bcad)
    val RELEASE_TO_CANCEL: String get() = I18n.s(R.string.chat_1f31c5)
    val TRANSCRIBING: String get() = I18n.s(R.string.chat_0e89f9)
    val SPEED: String get() = I18n.s(R.string.chat_03f385)
    val ATTACH: String get() = I18n.s(R.string.chat_ca0b5e)
    val ATTACH_PHOTOS: String get() = I18n.s(R.string.chat_d2fb1e)
    val TAKE_PHOTO: String get() = I18n.s(R.string.b5_take_photo)
    val ATTACH_FILES: String get() = I18n.s(R.string.chat_2a0c47)
    /** 4.0.0 Beta3：＋ 菜单 › 润色输入框里的字。 */
    val POLISH: String get() = I18n.s(R.string.b403_polish)
    // 2.2 composer: one voice capsule + 「技能」.
    val CALL_HOLD: String get() = I18n.s(R.string.chat_83c923)
    val SEND: String get() = I18n.s(R.string.chat_1535fc)
    val STOP: String get() = I18n.s(R.string.chat_dda4c0)
    val SKILLS: String get() = I18n.s(R.string.chat_699143)
    val SKILL_SEARCH: String get() = I18n.s(R.string.chat_74fa39)
    val SECTION_SKILLS: String get() = I18n.s(R.string.chat_46c945)
    val SECTION_TOOLS: String get() = I18n.s(R.string.chat_fb695c)
    val NO_SKILLS: String get() = I18n.s(R.string.chat_2ce87d)
    val NO_TOOLS: String get() = I18n.s(R.string.chat_05ae1f)
    val NO_MATCH: String get() = I18n.s(R.string.chat_fb08d1)
    val SKILL_TOOL_OFF: String get() = I18n.s(R.string.chat_568f9a)
    val SKILLS_EMPTY: String get() = I18n.s(R.string.chat_d9abfd)
    val AGENT_FOR_REF: String get() = I18n.s(R.string.chat_338074)
    fun removeRef(name: String) = I18n.s(R.string.chat_8506eb, name)
    val WEB: String get() = I18n.s(R.string.b375_web)
    fun agentNotice(on: Boolean): String =
        if (on) I18n.s(R.string.chat_fbf95c) else I18n.s(R.string.chat_e9e4d8)
}

@Composable
fun Composer(
    focusRequester: FocusRequester? = null,
    state: ComposerState,
    backdrop: GlassBackdrop,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCancelEdit: () -> Unit,
    onToggleThinking: () -> Unit,
    /** long-press 思考 → 0 关, 1 低, 2 中, 3 高. */
    onThinkLevel: (Int) -> Unit = {},
    onHoldToTalkStart: () -> Unit,
    onHoldToTalkEnd: () -> Unit,
    onVoiceMode: () -> Unit,
    /** 3.1.3：语音按钮在根布局里的位置（「抛出」动画的起点）。 */
    onVoiceBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** 3.1.3：飞行中把原按钮藏起来（0 = 隐藏）。 */
    voiceAlpha: () -> Float = { 1f },
    onResourceTier: (Int) -> Unit = {},
    /** long-press 发送 while generating → 「打断并发送」. */
    onInterruptSend: () -> Unit = {},
    /** tap on the greyed 思考 pill (the model has no thinking) — show a hint. */
    onThinkingUnsupported: () -> Unit = {},
    /** 对话 ⇄ 智能体. */
    onToggleAgent: () -> Unit = {},
    onToggleWeb: () -> Unit = {},
    /** 「附件」 menu — 照片 (system photo picker) / 文件 (document picker). */
    onPickPhotos: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onPolish: (() -> Unit)? = null,
    onPickFiles: () -> Unit = {},
    /** 长按拍照 / 相册（3.6.2 起：点按 = 系统，长按 = IRIDIS 自带）。 */
    onTakePhotoLong: (() -> Unit)? = null,
    onPickPhotosLong: (() -> Unit)? = null,
    onRemoveAttachment: (Attachment) -> Unit = {},
    onMoveAttachment: (from: Int, to: Int) -> Unit = { _, _ -> },
    /** a picture edited in the viewer (crop / rotate / doodle) replaces the attachment. */
    onReplaceAttachment: ((old: Attachment, new: Attachment) -> Unit)? = null,
    /** slide up while holding the capsule → the dictation is thrown away. */
    onHoldToTalkCancel: () -> Unit = {},
    /** 2.2 「技能」: what the sheet lists (read when it opens), and adding / removing a reference. */
    refCatalog: () -> RefCatalog = { RefCatalog.EMPTY },
    onAddRef: (TurnRef) -> Unit = {},
    onRemoveRef: (TurnRef) -> Unit = {},
    /** 3.0.0 Beta6 自定布局. */
    layout: HomeLayout = HomeLayout.DEFAULT,
    /** 3.5.4 第 2 包：抽屉耳朵那一排左边的小胶囊（状态在上、上下文额度在下）。 */
    trayStart: (@Composable () -> Unit)? = null,
    trayEnd: (@Composable () -> Unit)? = null,
    /** 3.6.5（RJ 选方案 E）：新输入框——文字在上，＋ / 智能体 / 思考 / 技能 一排在下；false = 经典两层。 */
    modern: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val c = Iris.colors
    val shape = IrisRadius.composerShape
    val reduce = LocalReduceMotion.current
    var composerTop by remember { mutableStateOf(Int.MAX_VALUE) }
    // 3.5.4 第 2 包：输入框背后右上角露一个「^」小耳朵，点或上拉抽出 拍照 / 相册 / 文件（附件抽屉，[AttachTray]）。
    var trayOpen by remember { mutableStateOf(false) }
    // 3.7.5（RJ 12-19 录屏）：新输入框平时是扁的一条「＋ · 输入 · 语音」，点进去键盘弹出才多出下面一排工具；＋ 改成弹出小菜单。
    var fieldFocused by remember { mutableStateOf(false) }
    var attachMenu by remember { mutableStateOf(false) }
    // 3.7.6（RJ 16:04 录屏：收键盘时先等键盘落完、工具排再缩，输入框跳两下）：看键盘动画的「目标」，键盘一开始收就跟着收起，一起动。
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val imeNow = androidx.compose.foundation.layout.WindowInsets.imeAnimationTarget.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val touring = com.iris.localai.ui.tour.LocalTour.current?.active == true
    // 4.0.0（RJ 12-20「概率性键盘先上来、输入框慢半拍」，难复现）：诊断日志。键盘目标已打开，
    // 400 ms 后输入框跟随的实际键盘高度还是 0，就记一条 IrisIme（设置 › 诊断 › 导出日志能看到）。
    val imeCurNow = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    val imeCurRef = androidx.compose.runtime.rememberUpdatedState(imeCurNow)
    androidx.compose.runtime.LaunchedEffect(imeNow) {
        if (!imeNow) return@LaunchedEffect
        val t0 = android.os.SystemClock.uptimeMillis()
        kotlinx.coroutines.delay(400)
        if (imeCurRef.value == 0) {
            android.util.Log.w("IrisIme", "键盘已打开但输入框未跟上：400ms 后 ime inset=0（focused=$fieldFocused）")
            val got = kotlinx.coroutines.withTimeoutOrNull(3000) { androidx.compose.runtime.snapshotFlow { imeCurRef.value }.first { it > 0 } }
            android.util.Log.w("IrisIme", "输入框跟上用时 ${android.os.SystemClock.uptimeMillis() - t0}ms（inset=${got ?: 0}）")
        }
    }
    // 3.7.6 第 4 包（RJ 17:30「不在输入框里、折叠状态就别显示一闪一闪的光标」）：键盘收起时让输入框失焦，光标就不再闪。
    val composerFocus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(imeNow) { if (ComposerFold.dropFocus(modern, imeNow, fieldFocused)) composerFocus.clearFocus() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val closer = { trayOpen = false }
        ComposerTray.close = closer
        onDispose {
            if (ComposerTray.close === closer) ComposerTray.close = null
            // 3.5.6（审查 11）：离开时把抽屉露出高度清零，免得空白页按旧值错位
            ComposerTray.shownPx.intValue = 0
        }
    }
    Column(modifier.fillMaxWidth()) {
    AttachTray(
        open = trayOpen,
        onOpenChange = { trayOpen = it },
        onTakePhoto = { trayOpen = false; onTakePhoto() },
        onPickPhotos = { trayOpen = false; onPickPhotos() },
        onPickFiles = { trayOpen = false; onPickFiles() },
        onTakePhotoLong = onTakePhotoLong?.let { f -> { trayOpen = false; f() } },
        onPickPhotosLong = onPickPhotosLong?.let { f -> { trayOpen = false; f() } },
        backdrop = backdrop,
        start = trayStart,
        end = trayEnd,
        modifier = if (modern) Modifier else Modifier.tourTarget(TourId.ATTACH), // 3.7.5：新输入框的「附件」是 ＋ 菜单
        showEar = !modern,
    )
    Column(
        Modifier
            .fillMaxWidth()
            // clip = false — the frosted glass clips itself to the outline path; a clipping
            // shadow layer could cut the blurred slice and leave a light fringe at the edge.
            .onGloballyPositioned { composerTop = it.boundsInWindow().top.toInt() }
            .glass(backdrop, shape)
            .border(IrisDimens.hairline + 0.1.dp, c.outline.copy(alpha = 0.55f), shape)
            // 3.7.6 第 3 包（RJ 17:05 录屏：收起时卡片下面空一截、展开时工具排被裁）：新输入框不再整块 animateContentSize
            // （它让外框慢慢追、里面的内容先到位）；改成里面各自带高度动画（工具排 expand/shrink、文字区换行），外框贴着内容走。
            .then(if (reduce || modern) Modifier else Modifier.animateContentSize(IrisMotion.Snappy.size()))
            .padding(horizontal = IrisSpace.M, vertical = IrisSpace.S), // 3.2.0 栅格：四周 12 / 8，上下两排与文字左对齐
    ) {
        AnimatedVisibility(
            visible = state.editing,
            enter = if (modern && !reduce) androidx.compose.animation.expandVertically(IrisMotion.Smooth.size(), expandFrom = Alignment.Top) + fadeIn(IrisMotion.enter()) else fadeIn(IrisMotion.enter()),
            exit = if (modern && !reduce) androidx.compose.animation.shrinkVertically(IrisMotion.Smooth.size(), shrinkTowards = Alignment.Top) + fadeOut(IrisMotion.standard()) else fadeOut(IrisMotion.standard()),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = IrisSpace.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Edit, null, tint = c.textSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(IrisSpace.XS))
                Text(I18n.s(R.string.chat_2fb441), style = IrisType.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                PressableIcon(Icons.Outlined.Close, I18n.s(R.string.chat_cbb465), size = 32.dp, iconSize = 16.dp, tint = c.textSecondary, onClick = onCancelEdit)
            }
        }

        // 3.0.0 Beta6 自定布局：上排 / 下排的按钮按 [layout] 摆在格子里（默认＝Beta5 的样子）。
        val recording = state.listening || state.transcribing
        // 3.7.5：工具排什么时候出来——正在打字（键盘开着）、有字 / 附件 / 引用、在改消息、新手引导中。
        // 录音中、＋ 菜单开着时不变（免得按钮在手指下面挪位）。
        val wantTools = ComposerFold.showTools(
            focused = fieldFocused, imeOpen = imeNow, hasText = state.text.isNotEmpty(),
            hasAttachOrRefs = state.attachments.isNotEmpty() || state.refs.isNotEmpty(), editing = state.editing, touring = touring,
        )
        var toolsShown by remember { mutableStateOf(wantTools) }
        androidx.compose.runtime.LaunchedEffect(wantTools, recording, attachMenu) {
            if (ComposerFold.mayChange(recording, attachMenu)) toolsShown = wantTools
        }
        val attachButton: @Composable () -> Unit = {
            Box(Modifier.tourTarget(TourId.ATTACH)) {
                // 3.7.6（RJ 16:05「＋ 号点不掉」）：菜单开着时点 ＋，弹层先收到「点外面」关掉，同一下又落到 ＋ 上把它重新打开；
                // 刚关掉的 [ComposerFold.REOPEN_GUARD_MS] 内不再打开，＋ 就成了开 / 关开关。
                var closedAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
                val closeMenu = { attachMenu = false; closedAt = android.os.SystemClock.uptimeMillis() }
                var plusTop by remember { mutableStateOf(0) }
                ComposerPill(
                    ComposerText.ATTACH, selected = attachMenu, toggle = false, icon = IrisIcons.Plus, compact = true, showText = false,
                    modifier = Modifier.onGloballyPositioned { plusTop = it.boundsInWindow().top.toInt() },
                    onClick = {
                        if (attachMenu) closeMenu()
                        else if (ComposerFold.mayReopen(closedAt, android.os.SystemClock.uptimeMillis())) attachMenu = true
                    },
                )
                // 3.7.6（RJ 16:06）：先删掉「用 IRIDIS 相机 / 相册」两项，只留系统的拍照、相册、文件。
                // 第 6 包（RJ 18:02 / 18:04）：普通淡入，菜单整个在输入框卡片上面，不和输入框重叠（AttachDropMenu），带描边。
                AttachDropMenu(attachMenu, onDismiss = closeMenu, liftPx = plusTop - composerTop) {
                    CompactMenuRow(ComposerText.TAKE_PHOTO, IrisIcons.Camera) { closeMenu(); onTakePhoto() }
                    CompactMenuRow(ComposerText.ATTACH_PHOTOS, IrisIcons.Image) { closeMenu(); onPickPhotos() }
                    CompactMenuRow(ComposerText.ATTACH_FILES, IrisIcons.Folder) { closeMenu(); onPickFiles() }
                    // 4.0.0 Beta3：输入框有字时多一项「润色」
                    if (onPolish != null && state.text.isNotBlank()) CompactMenuRow(ComposerText.POLISH, IrisIcons.Edit) { closeMenu(); onPolish() }
                }
            }
        }
        var cancelArmed by remember { mutableStateOf(false) }
        var skillSheet by remember { mutableStateOf(false) }
        var catalog by remember { mutableStateOf(RefCatalog.EMPTY) }
        if (skillSheet) SkillPickerSheet(catalog, onPick = { onAddRef(it); skillSheet = false }, onDismiss = { skillSheet = false })
        val renderItem: @Composable (HomeItem) -> Unit = { item ->
            when (item) {
                HomeItem.AGENT -> ComposerPill(
                    ComposerText.AGENT,
                    selected = state.agentMode,
                    onClick = onToggleAgent,
                    icon = IrisIcons.Agent,
                    compact = true,
                    modifier = Modifier.tourTarget(TourId.AGENT),
                )
                // 2.2 「技能」: pick an installed skill / agent tool for this message.
                HomeItem.SKILLS -> ComposerPill(
                    ComposerText.SKILLS,
                    selected = state.refs.isNotEmpty(),
                    toggle = false,
                    onClick = { catalog = refCatalog(); skillSheet = true },
                    icon = IrisIcons.Skill,
                    compact = true,
                    modifier = Modifier.tourTarget(TourId.SKILLS),
                )
                HomeItem.THINK -> ThinkPill(
                    ComposerText.THINK,
                    thinking = state.deepThinking,
                    level = state.thinkLevel,
                    enabled = state.thinkingSupported,
                    onClick = onToggleThinking,
                    onDisabledClick = onThinkingUnsupported,
                    onPick = onThinkLevel,
                    icon = IrisIcons.think(state.deepThinking && state.thinkingSupported, state.thinkLevel),
                    modifier = Modifier.tourTarget(TourId.THINK),
                )
                // one long accent capsule. Tap = 语音通话, long-press = 语音输入 (slide up to cancel);
                // with text / attachments 发送, while generating 停止.
                HomeItem.VOICE -> {
                    val action = ComposerActions.of(generating = state.generating, hasText = state.text.isNotBlank(), hasAttachments = state.attachments.isNotEmpty(), recording = recording)
                    Box(Modifier.tourTarget(TourId.VOICE).onGloballyPositioned { onVoiceBounds(it.boundsInRoot()) }.graphicsLayer { alpha = voiceAlpha() }) { VoiceCapsuleButton(
                        action = action,
                        holding = state.listening,
                        micLevel = state.micLevel,
                        sendEnabled = !state.transcribing,
                        cancelArmed = cancelArmed,
                        onSend = onSend,
                        onStop = onStop,
                        onCall = onVoiceMode,
                        generating = state.generating,
                        onInterruptSend = onInterruptSend,
                        onHoldStart = onHoldToTalkStart,
                        onHoldEnd = onHoldToTalkEnd,
                        onHoldCancel = onHoldToTalkCancel,
                        onCancelArmed = { cancelArmed = it },
                    ) }
                }
                else -> {}
            }
        }
        if (!modern && !layout.isEmpty(HomeLayout.Row.UPPER)) {
            LayoutRow(layout, HomeLayout.Row.UPPER, Modifier, renderItem)
        }
        AnimatedVisibility(
            visible = state.attachments.isNotEmpty(),
            enter = fadeIn(IrisMotion.enter()),
            exit = fadeOut(IrisMotion.standard()),
        ) {
            AttachmentStrip(state.attachments, onRemove = onRemoveAttachment, onMove = onMoveAttachment, onReplace = onReplaceAttachment, modifier = Modifier.padding(top = IrisSpace.S))
        }
        AnimatedVisibility(
            visible = state.refs.isNotEmpty(),
            enter = fadeIn(IrisMotion.enter()),
            exit = fadeOut(IrisMotion.standard()),
        ) {
            RefChips(state.refs, onRemove = onRemoveRef, modifier = Modifier.padding(top = IrisSpace.S))
        }

        // the text field stays in composition while dictating. Swapping it out (1.10–1.14.0)
        // dropped its focus, the keyboard closed, the composer jumped down by the IME height and the
        // finger ended up outside the mic button — which cancelled the hold and cut the dictation off.
        // 2.7.4: with dictated (or existing) text the field stays visible while recording and the
        // indicator just fades out in place (an overlay, no height of its own), so the field never jumps.
        val dictMode = DictationOverlay.of(recording, state.text)
        val fieldAlpha by animateFloatAsState(if (dictMode == DictationOverlay.Mode.FULL) 0f else 1f, androidx.compose.animation.core.tween(90), label = "fieldAlpha")
        // 3.5.4（I-050）：下排只有右边按钮（默认＝语音）时，文字区和它们同一排——输入框就是上下两层。
        // 3.5.4 第 2 包：下排一律和文字区同排（左边按钮 · 文字区 · 右边按钮），布局页预览同一结构。
        val lowerStart = if (modern) emptyList() else layout.start(HomeLayout.Row.LOWER)
        val lowerEnd = if (modern) emptyList() else layout.end(HomeLayout.Row.LOWER)
        // 3.5.6（审查 7）：下排按钮多时文字区至少留 [ComposerInline.TEXT_MIN_DP]；左组超出部分横向滑动
        var lowerRowPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var lowerEndPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val lowerDensity = androidx.compose.ui.platform.LocalDensity.current
        val startCap = if (lowerRowPx <= 0) Modifier else with(lowerDensity) {
            Modifier.widthIn(max = ComposerInline.startMaxDp(lowerRowPx.toDp().value, lowerEndPx.toDp().value).dp)
        }
        // 3.7.6（RJ 16:07「展开之后要和之前一样」）：＋ 和语音钉在输入框左下 / 右下角，不跟着换位置。
        // 收起：一排「＋ · 输入 · 语音」，文字区左右让出它们的宽度；展开：文字区铺满整宽在上，下面多出工具排，
        // ＋ 和语音跟着底边一起落到工具排两头（高度只由外层 animateContentSize 动，左右让位用同一条弹簧动）。
        val sideDensity = androidx.compose.ui.platform.LocalDensity.current
        var plusW by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var voiceW by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val plusSide = with(sideDensity) { plusW.toDp() } + IrisSpace.S
        val voiceSide = with(sideDensity) { voiceW.toDp() } + IrisSpace.S
        // 和外层 animateContentSize 同一个弹簧（Snappy），左右让位和高度一起到位
        val sideSpec: androidx.compose.animation.core.AnimationSpec<androidx.compose.ui.unit.Dp> =
            // 3.7.6 第 2 包（RJ 16:48 闪退「Padding must be non-negative」）：Snappy 会冲过 0 变负数；改不冲过头的 Smooth，取值再锁 ≥ 0
            if (reduce) androidx.compose.animation.core.snap() else if (toolsShown) IrisMotion.Unfold.spec(androidx.compose.ui.unit.Dp.VisibilityThreshold) else IrisMotion.Smooth.spec(androidx.compose.ui.unit.Dp.VisibilityThreshold)
        val fieldStart by androidx.compose.animation.core.animateDpAsState(
            if (!modern || toolsShown) 0.dp else plusSide, sideSpec, label = "fieldStart")
        val fieldEnd by androidx.compose.animation.core.animateDpAsState(
            if (!modern || toolsShown) 0.dp else voiceSide, sideSpec, label = "fieldEnd")
        Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .then(if (modern && !reduce) Modifier.animateContentSize(IrisMotion.Smooth.size()) else Modifier) // 文字换行长高 / 变矮
                .padding(start = fieldStart.coerceAtLeast(0.dp), end = fieldEnd.coerceAtLeast(0.dp)).onSizeChanged { lowerRowPx = it.width },
            verticalAlignment = Alignment.Bottom,
        ) {
        if (lowerStart.isNotEmpty()) {
            Row(
                startCap.horizontalScroll(rememberScrollState()).padding(bottom = ComposerInline.BOTTOM_PAD_DP.dp, end = IrisSpace.S),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(IrisSpace.S),
            ) { lowerStart.forEach { key(it) { renderItem(it) } } }
        }
        Box(Modifier.weight(1f).widthIn(min = ComposerInline.TEXT_MIN_DP.dp).tourTarget(TourId.INPUT)) {
                // Beta2: hold a TextFieldValue so text set from outside (dictation, translate, draft)
                // puts the cursor after the last character instead of leaving it at the start.
                var tfv by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(state.text, androidx.compose.ui.text.TextRange(state.text.length))) }
                val fieldValue = if (tfv.text == state.text) tfv
                    else androidx.compose.ui.text.input.TextFieldValue(state.text, androidx.compose.ui.text.TextRange(state.text.length))
                // 3.0.1 r3：系统「粘贴」浮条跟着输入框走，键盘收起 / 打字 / 失焦时收掉（见 FieldToolbar）。
                val sysToolbar = androidx.compose.ui.platform.LocalTextToolbar.current
                val fieldToolbar = remember(sysToolbar) { FieldToolbar(sysToolbar) }
                androidx.compose.runtime.DisposableEffect(fieldToolbar) {
                    ComposerPasteBar.active = fieldToolbar
                    onDispose { if (ComposerPasteBar.active === fieldToolbar) ComposerPasteBar.active = null }
                }
                var fieldY by remember { mutableStateOf(Float.NaN) }
                val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
                var imeWasOpen by remember { mutableStateOf(imeOpen) }
                androidx.compose.runtime.LaunchedEffect(imeOpen) { if (imeWasOpen && !imeOpen) fieldToolbar.hide(); imeWasOpen = imeOpen }
                androidx.compose.runtime.LaunchedEffect(state.text) { fieldToolbar.hide() }
                androidx.compose.runtime.LaunchedEffect(fieldY) { kotlinx.coroutines.delay(160); fieldToolbar.settle() }
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalTextToolbar provides fieldToolbar) {
                // 3.5.5（I-057）：语音出字的「故障输入」效果（测试，先只给语音用）
                var typedText by remember { mutableStateOf<String?>(null) }
                val glitch = rememberGlitch(state.text, typedText, voice = recording, enabled = !reduce)
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { v ->
                        tfv = v; typedText = v.text
                        if (v.text != state.text) {
                            // 3.5.7：自己动手改字（键盘 / 手写 / 删字）时，语音特效立刻收掉，不留方块
                            if (glitch.active()) glitch.reset()
                            onTextChange(v.text)
                        }
                    },
                    visualTransformation = glitch.revision.let { glitchTransformation(glitch) }, // 3.6.4：段增减时换新对象，透明 span 不残留
                    onTextLayout = { glitch.layout = it },
                    textStyle = IrisType.message.copy(color = c.text, lineHeight = IrisType.row.lineHeight).chatScaled(),
                    cursorBrush = SolidColor(c.text),
                    maxLines = ComposerInput.maxLines(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp, imeOpen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    readOnly = recording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = (if (modern) ComposerInline.FIELD_MIN_MODERN_DP else ComposerInline.FIELD_MIN_DP).dp) // 3.6.5 第三包：新输入框文字区矮一点； 3.5.4 第 2 包：输入框加高（RJ：做大一点）
                        .graphicsLayer { alpha = fieldAlpha }
                        .onGloballyPositioned { lc ->
                            val y = lc.positionInWindow().y
                            if (!fieldY.isNaN() && y != fieldY) fieldToolbar.moved(y - fieldY)
                            fieldY = y
                        }
                        .onFocusChanged { fieldFocused = it.isFocused; if (!it.isFocused) fieldToolbar.hide() }
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                    decorationBox = { inner ->
                        Box(Modifier.padding(vertical = IrisSpace.M)) {
                            if (state.text.isEmpty()) {
                                Text(if (state.agentMode) ComposerText.AGENT_PLACEHOLDER else ComposerText.PLACEHOLDER, style = IrisType.message.copy(lineHeight = IrisType.row.lineHeight).chatScaled(), color = c.textTertiary)
                            }
                            Box(Modifier.glitchOverlay(glitch, c.text, c.accent)) { inner() }
                        }
                    },
                )
                }
            androidx.compose.animation.AnimatedVisibility(
                visible = dictMode == DictationOverlay.Mode.FULL,
                enter = fadeIn(IrisMotion.enter()),
                // 3.6.2：第一批字出来时提示立刻收掉，不再和解码效果叠在一起（RJ 12-13 录屏）
                exit = fadeOut(androidx.compose.animation.core.tween(90)),
                modifier = Modifier.matchParentSize(),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    ListeningIndicator(state.micLevel, state.transcribing, cancelArmed)
                }
            }
            // 有文字时上滑取消：「松开取消」叠在输入框上（不占高度）。
            androidx.compose.animation.AnimatedVisibility(
                visible = DictationOverlay.cancelOverlay(dictMode, cancelArmed),
                enter = fadeIn(IrisMotion.enter()),
                exit = fadeOut(IrisMotion.exit()),
                modifier = Modifier.matchParentSize(),
            ) {
                Box(
                    Modifier.fillMaxSize().clip(IrisRadius.mediumShape).background(c.surface.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(ComposerText.RELEASE_TO_CANCEL, style = IrisType.body, color = c.danger)
                }
            }
        }

        if (lowerEnd.isNotEmpty()) {
            Row(
                Modifier.onSizeChanged { lowerEndPx = it.width }.padding(start = IrisSpace.S, bottom = ComposerInline.BOTTOM_PAD_DP.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(IrisSpace.S),
            ) { lowerEnd.forEach { key(it) { renderItem(it) } } }
        }
        }
        // 3.6.5 方案 E：工具一排在下。3.7.5：平时收起，点进输入框（键盘弹出）才从下面展开。
        if (modern) AnimatedVisibility(
            visible = toolsShown,
            // 3.7.6 第 3 包：高度由工具排自己展开 / 收起（外框不再另外追），＋ 和语音贴着底边一起走；和左右让位同一条 Smooth 弹簧。
            enter = if (reduce) fadeIn(IrisMotion.enter())
                // 4.0.0 Beta2（RJ 12-21）：展开改用更快的 Unfold 弹簧（收起仍是 Smooth）
                else androidx.compose.animation.expandVertically(IrisMotion.Unfold.size(), expandFrom = Alignment.Top) + fadeIn(IrisMotion.Unfold.float()),
            exit = if (reduce) fadeOut(IrisMotion.exit())
                else androidx.compose.animation.shrinkVertically(IrisMotion.Smooth.size(), shrinkTowards = Alignment.Top) + fadeOut(IrisMotion.exit()),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = plusSide, end = voiceSide).tourTarget(TourId.COMPOSER_TOOLS).horizontalScroll(rememberScrollState()).padding(top = IrisSpace.XS, bottom = IrisSpace.XS),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(IrisSpace.S),
            ) {
                    // 3.6.5 第二包（RJ「做成一坨了，不符合软件风格」）：全用原来的胶囊按钮——关着是同色小圆钮只有图标，开着才是蓝色胶囊带字
                    val grow = Modifier // 3.6.5 第三包：点了不再展开（RJ），开着只变蓝
                    ComposerModernStyle.tools(layout).forEach { item -> key(item) {
                        when (item) {
                            HomeItem.AGENT -> ComposerPill(
                                ComposerText.AGENT, selected = state.agentMode, onClick = onToggleAgent, icon = IrisIcons.Agent,
                                compact = true, showText = false, modifier = grow.tourTarget(TourId.AGENT),
                            )
                            HomeItem.THINK -> ThinkPill(
                                ComposerText.THINK, thinking = state.deepThinking, level = state.thinkLevel,
                                enabled = state.thinkingSupported, onClick = onToggleThinking,
                                onDisabledClick = onThinkingUnsupported, onPick = onThinkLevel,
                                icon = IrisIcons.think(state.deepThinking && state.thinkingSupported, state.thinkLevel), modifier = grow.tourTarget(TourId.THINK),
                                showText = false,
                            )
                            HomeItem.SKILLS -> ComposerPill(
                                ComposerText.SKILLS, selected = state.refs.isNotEmpty(), toggle = false,
                                onClick = { catalog = refCatalog(); skillSheet = true }, icon = IrisIcons.Skill,
                                compact = true, showText = false, modifier = grow.tourTarget(TourId.SKILLS),
                            )
                            else -> {}
                        }
                    } }
                    // 3.7.5（RJ 12-19 15:21）：联网开关——对话模式也能搜网页，不用开智能体；智能体模式里本来就能联网，不显示。
                    if (!state.agentMode) ComposerPill(
                        ComposerText.WEB, selected = state.webSearch, onClick = onToggleWeb, icon = IrisIcons.Globe,
                        compact = true, showText = false,
                    )
                }
            }
        } // Column（文字区 + 工具排）
        if (modern) {
            Box(Modifier.align(Alignment.BottomStart).padding(bottom = ComposerInline.BOTTOM_PAD_DP.dp).onSizeChanged { plusW = it.width }) { attachButton() }
            Box(Modifier.align(Alignment.BottomEnd).padding(bottom = ComposerInline.BOTTOM_PAD_DP.dp).onSizeChanged { voiceW = it.width }) { renderItem(HomeItem.VOICE) }
        }
        } // Box
    }
    }
}

/**
 * 3.0.0 Beta6：一排格子。左边几格从左排起（窄屏时横向滚动），右边几格贴右。
 */
@Composable
private fun LayoutRow(layout: HomeLayout, row: HomeLayout.Row, modifier: Modifier, render: @Composable (HomeItem) -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(IrisSpace.S),
        ) {
            layout.start(row).forEach { key(it) { render(it) } }
        }
        val end = layout.end(row)
        if (end.isNotEmpty()) {
            Spacer(Modifier.width(IrisSpace.S))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisSpace.S)) {
                end.forEach { key(it) { render(it) } }
            }
        }
    }
}

@Composable
private fun ListeningIndicator(level: Float, transcribing: Boolean, cancelArmed: Boolean = false) {
    val c = Iris.colors
    Row(
        Modifier.fillMaxWidth().height(44.dp).padding(horizontal = IrisSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IrisSpace.S),
    ) {
        LevelBars(if (transcribing) 0f else level)
        Text(
            if (transcribing) ComposerText.TRANSCRIBING else if (cancelArmed) ComposerText.RELEASE_TO_CANCEL else ComposerText.LISTENING,
            style = IrisType.body, color = if (cancelArmed) c.danger else c.textSecondary,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, // 3.5.4 第 2 包：只占一行
            modifier = Modifier.weight(1f, fill = false).pulse(transcribing),
        )
    }
}

/** Microphone level meter. One animated value, drawn in a Canvas: no recomposition per level change. */
@Composable
fun LevelBars(level: Float, bars: Int = 5, color: Color = Iris.colors.onAccentContainer) {
    val norm = (level * 12f).coerceIn(0f, 1f)
    val lv = animateFloatAsState(norm, com.iris.localai.ui.motion.motionSpec(IrisMotion.Meter), label = "level")
    Canvas(Modifier.size(width = (bars * 6 - 3).dp, height = 24.dp)) {
        val w = 3.dp.toPx()
        val gap = 3.dp.toPx()
        val minH = 6.dp.toPx()
        val maxExtra = size.height - minH
        for (i in 0 until bars) {
            val shape = 1f - kotlin.math.abs(i - (bars - 1) / 2f) / bars
            val h = minH + maxExtra * lv.value * shape
            drawRoundRect(
                color,
                topLeft = Offset(i * (w + gap), (size.height - h) / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f),
            )
        }
    }
}

/**
 * the resource card sits [gap] above the chip — and above the top of the composer, so it
 * never covers the text field — or [gap] below the chip when it does not fit above. Horizontally
 * it starts at the chip's left edge, clamped to [margin, window width − card width − margin].
 */
internal class AbovePopupPosition(
    private val gap: Int,
    private val margin: Int,
    private val avoidTop: () -> Int,
) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ): androidx.compose.ui.unit.IntOffset = ResourcePopupMath.position(
        anchorLeft = anchorBounds.left, anchorTop = anchorBounds.top, anchorBottom = anchorBounds.bottom,
        avoidTop = avoidTop(), windowW = windowSize.width, windowH = windowSize.height,
        popupW = popupContentSize.width, popupH = popupContentSize.height, gap = gap, margin = margin,
    ).let { (x, y) -> androidx.compose.ui.unit.IntOffset(x, y) }
}

/** Pure placement maths for [AbovePopupPosition] (unit-tested). Returns (x, y) in window px. */
object ResourcePopupMath {
    fun position(
        anchorLeft: Int, anchorTop: Int, anchorBottom: Int, avoidTop: Int,
        windowW: Int, windowH: Int, popupW: Int, popupH: Int, gap: Int, margin: Int,
    ): Pair<Int, Int> {
        val maxX = (windowW - popupW - margin).coerceAtLeast(margin)
        val x = anchorLeft.coerceIn(margin, maxX)
        val top = minOf(anchorTop, avoidTop)
        val above = top - gap - popupH
        val y = if (above >= 0) above else (anchorBottom + gap).coerceAtMost((windowH - popupH).coerceAtLeast(0))
        return x to y
    }
}


/** 3.5.4（I-050）：文字区与语音按钮同排时，按钮离底边的距离（与单行文字的中线对齐）。 */
internal object ComposerInline {
    /** 文字区最小高度（3.5.4 第 2 包 44 → 60 dp，约两行）。 */
    const val FIELD_MIN_DP = 60
    const val FIELD_MIN_MODERN_DP = 48
    /** 语音按钮离底边：与最后一行文字的中线对齐（文字区上下各 12 dp 内边距）。 */
    const val BOTTOM_PAD_DP = 4
    /** 3.5.6（审查 7）：文字区保底宽度。 */
    const val TEXT_MIN_DP = 120
    /** 左组按钮最多能占多宽（dp）：整排减去右组和文字区保底；不够就是 0（左组整组横滑）。 */
    fun startMaxDp(rowDp: Float, endDp: Float, textMinDp: Int = TEXT_MIN_DP): Float = (rowDp - endDp - textMinDp).coerceAtLeast(0f)
}

/** 3.7.5（RJ 12-19）：新输入框工具排的收起 / 展开规则。纯逻辑，单测 V3070501Test。 */
internal object ComposerFold {
    fun showTools(focused: Boolean, imeOpen: Boolean, hasText: Boolean, hasAttachOrRefs: Boolean, editing: Boolean, touring: Boolean): Boolean =
        (focused && imeOpen) || hasText || hasAttachOrRefs || editing || touring

    /** 录音中（手指按在语音上）、＋ 菜单开着时不换状态。 */
    fun mayChange(recording: Boolean, menuOpen: Boolean): Boolean = !recording && !menuOpen

    /** 3.7.6：菜单刚被「点外面」关掉的这一下不再打开（点 ＋ 关菜单时不会又弹出来）。 */
    const val REOPEN_GUARD_MS = 300L

    /** 3.7.6 第 4 包：新输入框键盘收起时还聚焦着 → 失焦（收起状态不留光标）。 */
    fun dropFocus(modern: Boolean, imeOpen: Boolean, focused: Boolean): Boolean = modern && !imeOpen && focused
    fun mayReopen(closedAt: Long, now: Long): Boolean = now - closedAt > REOPEN_GUARD_MS
}
