package com.iris.localai.ui.chat

import com.iris.localai.I18n
import com.iris.localai.ui.theme.glyph
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.agent.core.Citations
import com.iris.localai.agent.core.StepStatus
import com.iris.localai.data.MessageVersions
import com.iris.localai.knowledge.KbPrompt
import com.iris.localai.knowledge.KbSource
import com.iris.localai.ui.agent.AgentSteps
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisMenu
import com.iris.localai.ui.components.IrisMenuItem
import com.iris.localai.ui.components.ScrollSafeFold
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.util.streaming.ReplySpeed
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.Format
import com.iris.localai.data.Role
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.components.floatingSurface
import com.iris.localai.ui.components.pulse
import com.iris.localai.ui.markdown.Markdown
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.chatScaled
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.util.streaming.ParagraphSplitter
import com.iris.localai.util.streaming.ThinkParseCache
import com.iris.localai.util.streaming.TypewriterPacer
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserMessage(
    message: ChatMessage,
    onEdit: () -> Unit,
    /** 4000045（#43）：单击气泡 = 编辑后重新发送（null = 单击不做事，如生成中）。长按菜单照旧。 */
    onTap: (() -> Unit)? = null,
    /** 2.0.x: ‹ › between the versions of this message (and the conversation that followed each). */
    onSwitchVersion: (Int) -> Unit = {},
    /** 「删除」 (null = hidden). */
    onDelete: (() -> Unit)? = null,
) {
    val c = Iris.colors
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    val haptics = com.iris.localai.ui.feedback.rememberIrisFeedback()
    val translator = rememberTranslator()
    Box(Modifier.fillMaxWidth().padding(start = 52.dp), contentAlignment = Alignment.CenterEnd) {
      Column(horizontalAlignment = Alignment.End) {
        // attached pictures / files above the bubble.
        if (message.attachments.isNotEmpty()) {
            AttachmentStrip(message.attachments, modifier = Modifier.padding(bottom = if (message.content.isNotBlank()) IrisDimens.space6 else 0.dp))
        }
        // 2.2 「技能」: the skills / tools this message pointed the agent at.
        if (message.refs.isNotEmpty()) {
            Text(
                message.refs.joinToString("  ") { it.token },
                style = IrisType.labelSmall, color = c.accent, maxLines = 2,
                modifier = Modifier.padding(end = IrisDimens.space4, bottom = IrisDimens.space4),
            )
        }
        if (message.content.isNotBlank()) Box(
            Modifier
                // 3.3.4：不用 clip（连续圆角 Outline.Generic 的命中测试在长列表远处会失灵），背景直接按气泡形状画。
                .background(c.surfaceVariant, IrisRadius.bubbleShape)
                .combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, // r4：长按不再留大圆水波影子
                    onClick = { onTap?.invoke() }, onLongClick = {
                    haptics.perform(FeedbackEvent.LONG_PRESS); menu = true
                })
                .padding(horizontal = IrisDimens.space16, vertical = IrisSpace.S),
        ) {
            Text(message.content, style = IrisType.message.chatScaled(), color = c.text)
        }
        TranslationBlock(message.id)
        VersionSwitcher(message, onSwitchVersion)
      }
        IrisMenu(menu, { menu = false }) {
            IrisMenuItem(I18n.s(R.string.ui_79d3ab), IrisIcons.Copy) { clipboard.setText(AnnotatedString(message.content)); menu = false }
            IrisMenuItem(TranslateText.TRANSLATE, IrisIcons.Translate) { menu = false; translator.translateMessage(message.id, message.content) }
            LocalSelectionActions.current?.onSelectText?.let { open -> IrisMenuItem(I18n.s(R.string.sel335_title), IrisIcons.Copy) { menu = false; open(message.content) } }
            IrisMenuItem(I18n.s(R.string.chat_27a36e), IrisIcons.Edit) { menu = false; onEdit() }
            // 4000045（RJ）：用户消息长按菜单去掉「记住这条」
            if (onDelete != null) IrisMenuItem(I18n.s(R.string.del244_delete), IrisIcons.Trash, destructive = true) { menu = false; onDelete() }
        }
    }
}

/**
 * An assistant reply. While [streaming], its text comes from [streamText] (read only inside the
 * thinking / answer sub-scopes, so a new token never recomposes the whole message or the list),
 * is parsed incrementally ([ThinkParseCache]) and is revealed at an even, backlog-adaptive pace.
 */
@Composable
fun AssistantMessage(
    message: ChatMessage,
    streaming: Boolean,
    isLast: Boolean,
    expectThinking: Boolean,
    speaking: Boolean,
    onRegenerate: () -> Unit,
    onSpeak: () -> Unit,
    onStopSpeaking: () -> Unit,
    streamText: () -> String? = { null },
    /** what the reply waits for before its first text (e.g. 「正在重载模型…」). */
    status: String? = null,
    /** opens 「查看提示内容」 (null = hidden). */
    onShowPrompt: (() -> Unit)? = null,
    /** 2.0.x: edit this reply in place (null = hidden). */
    onEdit: (() -> Unit)? = null,
    /** 2.0.x: 「记住这条」 (null = hidden). */
    onRemember: (() -> Unit)? = null,
    /** 2.0.x: ‹ › between the versions of this reply. */
    onSwitchVersion: (Int) -> Unit = {},
    /** 「＋ 记住？」 chip (shown when [ChatMessage.memorySuggestion] is set). */
    onAcceptMemory: (() -> Unit)? = null,
    onDismissMemory: (() -> Unit)? = null,
    /** 「删除」 in ⋯ (null = hidden). */
    onDelete: (() -> Unit)? = null,
) {
    val c = Iris.colors
    val cache = remember(message.id) { ThinkParseCache() }
    val parts = remember(message.id, message.content, streaming, expectThinking) {
        derivedStateOf { if (streaming) cache.parseStreaming(streamText() ?: message.content, expectThinking) else cache.parse(message.content) }
    }
    // While a thinking reply starts, show the (empty) thinking block right away instead of typing
    // dots that are then swapped for the block: one layout from the first frame, no jump.
    // while a tool runs (or waits for you) its card is the live part; no empty 思考中 below it.
    val stepActive = streaming && message.agentSteps.lastOrNull()?.status.let {
        it == StepStatus.RUNNING || it == StepStatus.ASKING
    }
    val hasThinking by remember(parts, streaming, expectThinking, stepActive) {
        derivedStateOf { parts.value.hasThinking || (streaming && !stepActive && expectThinking && parts.value.answer.isEmpty()) }
    }
    val hasAnswer by remember(parts) { derivedStateOf { parts.value.answer.isNotEmpty() } }
    // D 引用链接: web_search sources of this reply (inline [n] links + 来源 row).
    val sources = remember(message.agentSteps, streaming) { if (streaming) emptyList() else Citations.fromSteps(message.agentSteps) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
        // 智能体: tool steps of this reply, above the reasoning and the answer.
        AgentSteps(message.agentSteps, streaming) { st ->
            val lp = remember(st.lead) { ThinkParseCache().parse(st.lead) }
            Column(verticalArrangement = Arrangement.spacedBy(IrisDimens.space4)) {
                if (lp.thinking.isNotBlank()) ThinkingBlock({ lp.thinking }, { false }, streaming = false, elapsedMs = 0L, initiallyExpanded = false)
                if (lp.answer.isNotBlank()) AnswerBody(text = { lp.answer }, streaming = false)
            }
        }
        if (hasThinking) {
            ThinkingBlock(
                text = { parts.value.thinking },
                inProgress = { streaming && (parts.value.thinkingOpen || (!parts.value.hasThinking && parts.value.answer.isEmpty())) },
                streaming = streaming,
                elapsedMs = message.thinkingMs,
                answerStarted = hasAnswer,
            )
        }
        when {
            hasAnswer -> AnswerBody(text = { parts.value.answer }, streaming = streaming, sources = sources, kbMarks = maxOf(message.kbSources.size, message.kbRefs))
            stepActive -> {}
            streaming && !hasThinking && status != null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8),
            ) {
                TypingDots()
                Text(status, style = IrisType.secondary, color = c.textSecondary)
            }
            streaming && !hasThinking -> TypingDots()
        }
        message.error?.let { err ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space6)) {
                Icon(IrisIcons.Error, null, tint = c.danger, modifier = Modifier.padding(top = IrisDimens.space2).size(18.dp))
                MessageSelection { Text(err, style = IrisType.secondary, color = c.danger) }
            }
        }
        // Fades in once the reply is complete; history messages show it immediately.
        AnimatedVisibility(
            visible = !streaming && (hasAnswer || message.error != null),
            enter = fadeIn(IrisMotion.enter()),
            exit = fadeOut(IrisMotion.standard()),
        ) {
            Column {
                TranslationBlock(message.id)
                VersionSwitcher(message, onSwitchVersion)
                ActionRow(message, parts.value.answer, isLast, speaking, onRegenerate, onSpeak, onStopSpeaking, onShowPrompt, onEdit, onRemember, onDelete = onDelete)
                // only the snippets the reply really cites (file name or [n]); none → no chips.
                val citedKb = remember(message.content, message.kbSources) { KbPrompt.cited(message.content, message.kbSources) }
                if (citedKb.isNotEmpty()) KbSourceChips(citedKb, message.kbSources)
                if (sources.isNotEmpty()) WebSourceChips(sources)
                val suggestion = message.memorySuggestion
                if (suggestion != null && onAcceptMemory != null) {
                    MemorySuggestionChip(suggestion, onAcceptMemory, onDismissMemory ?: {})
                }
            }
        }
    }
}

/** The visible answer: smooth reveal + incremental Markdown while streaming. */
@Composable
private fun AnswerBody(text: () -> String, streaming: Boolean, sources: List<Citations.Source> = emptyList(), kbMarks: Int = 0) {
    val revealed by rememberRevealedText(text, animate = streaming)
    val linked = if (streaming || sources.isEmpty()) revealed else remember(revealed, sources) { Citations.linkify(revealed, sources) }
    val shown = if (streaming || kbMarks <= 0 || sources.isNotEmpty()) linked else remember(linked, kbMarks) { KbPrompt.tidyMarks(linked, kbMarks) }
    // a finished reply is selectable — long-press, drag the handles, copy just a part.
    // (Not while streaming: the text changes under the selection.)
    if (streaming) Markdown(shown, streaming = true)
    else MessageSelection { Markdown(shown, streaming = false) }
}

/**
 * Reveals [target] at the pace of a [TypewriterPacer] driven by the frame clock while [animate];
 * otherwise (finished message, or system animations off) shows it as is. Starts from what is
 * already there, so a reply scrolled back into view is not typed out again.
 */
@Composable
internal fun rememberRevealedText(target: () -> String, animate: Boolean): androidx.compose.runtime.State<String> {
    val reduce = LocalReduceMotion.current
    val live = animate && !reduce
    val pacer = remember { TypewriterPacer() }
    // A block that just appeared while streaming types from its first character; a reply scrolled
    // back into view keeps what it already showed.
    val shownLen = remember { androidx.compose.runtime.mutableIntStateOf(target().length.let { if (live && it <= FRESH_BLOCK_CHARS) 0 else it }) }
    val currentTarget by androidx.compose.runtime.rememberUpdatedState(target)
    if (live) {
        LaunchedEffect(Unit) {
            @Suppress("NAME_SHADOWING") val target = { currentTarget() }
            pacer.reset(shownLen.intValue)
            var last = 0L
            var origin = 0L
            while (true) {
                val len = target().length
                if (shownLen.intValue == len) {
                    // Caught up: sleep until more text arrives (no per-frame work while idle).
                    androidx.compose.runtime.snapshotFlow { target().length }.first { it != shownLen.intValue }
                    last = 0L
                    continue
                }
                androidx.compose.runtime.withFrameNanos { now ->
                    val dt = if (last == 0L) 1f / 60f else (now - last) / 1e9f
                    last = now
                    // The clock lets the pacer measure the real arrival speed (see TypewriterPacer).
                    if (origin == 0L) origin = now
                    shownLen.intValue = pacer.step(target().length, dt, done = false, nowSec = (now - origin) / 1e9f)
                }
                // ~40 reveals a second instead of one per vsync (120 Hz): each reveal re-lays
                // out the last Markdown block, and the eye cannot tell the difference.
                kotlinx.coroutines.delay(REVEAL_GAP_MS)
            }
        }
    }
    return remember(live, target) {
        derivedStateOf {
            val t = target()
            if (!live) t else {
                var n = shownLen.intValue.coerceIn(0, t.length)
                if (n in 1 until t.length && t[n - 1].isHighSurrogate()) n-- // never split an emoji
                t.substring(0, n)
            }
        }
    }
}

/** A streamed block shorter than this when it first appears is typed from its first character. */
private const val FRESH_BLOCK_CHARS = 48
private const val REVEAL_GAP_MS = 22L

/** labels of the assistant action bar's overflow. */
internal object ActionRowText {
    val MORE: String get() = I18n.s(R.string.chat_fff96e)
    val SHOW_PROMPT: String get() = I18n.s(R.string.chat_48ba23)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ActionRow(
    message: ChatMessage,
    answer: String,
    isLast: Boolean,
    speaking: Boolean,
    onRegenerate: () -> Unit,
    onSpeak: () -> Unit,
    onStopSpeaking: () -> Unit,
    onShowPrompt: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onRemember: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val c = Iris.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val meta = remember(message.outputChars, message.outputMs, message.totalMs, message.interrupted, message.stats, message.edited, message.kbRefs, message.content) {
        buildList {
            if (message.edited) add(VersionText.EDITED)
            if (message.kbRefs > 0 && message.kbSources.isEmpty() && KbPrompt.citesAny(message.content, message.kbRefs)) add(KbPrompt.chip(message.kbRefs))
            if (message.interrupted) add(I18n.s(R.string.chat_829778))
            // Measured for this reply on the device: output speed (first char → end) and total time.
            // 3.7.8（RJ 12-20）：只留 tok/s，去掉字/秒和用时
            ReplySpeed.tokOnly(message.stats?.takeIf { it.generatedTokens >= 8 && it.generateMs >= 300 }?.tokensPerSecond ?: 0f)?.let { add(it) }
        }.joinToString(" · ")
    }
    // Icons sit flush with the text column: the first button's ripple starts at the text edge.
    // 3.3.5：按钮收到 36 dp、行宽锁在消息宽度；放不下时用时 / 速度那段换到下一行，不再超出屏幕。
    androidx.compose.foundation.layout.FlowRow(modifier = Modifier.fillMaxWidth()) {
        val iconSize = ActionIcons.SIZE_DP.dp // 3.1.1: one size, one stroke (IrisIcons) for every action
        val btn = ActionIcons.BUTTON_DP.dp
        // 4.0.0 Beta8：没正文（只报错）时不显示复制和朗读，只留重新生成等能恢复的动作
        val hasText = answer.isNotBlank()
        if (hasText) PressableIcon(
            if (copied) IrisIcons.Check else IrisIcons.Copy, if (copied) I18n.s(R.string.chat_52e6ab) else I18n.s(R.string.ui_79d3ab),
            size = btn, iconSize = iconSize, tint = c.glyph, haptic = true,
        ) { clipboard.setText(AnnotatedString(answer)); copied = true }
        if (isLast) {
            PressableIcon(IrisIcons.Reload, I18n.s(R.string.chat_a7c232), size = btn, iconSize = iconSize, tint = c.glyph, onClick = onRegenerate)
        }
        if (hasText || speaking) PressableIcon(
            if (speaking) IrisIcons.StopCircle else IrisIcons.Speaker,
            if (speaking) I18n.s(R.string.chat_b9082b) else I18n.s(R.string.chat_f9ab1f),
            size = btn, iconSize = iconSize, tint = if (speaking) c.text else c.glyph,
            modifier = Modifier.pulse(speaking, min = 0.55f),
            onClick = if (speaking) onStopSpeaking else onSpeak,
        )
        // low-frequency actions live behind ⋯ so the bar stays short.
        run {
            var overflow by remember { mutableStateOf(false) }
            val translator = rememberTranslator()
            Box {
                PressableIcon(IrisIcons.More, ActionRowText.MORE, size = btn, iconSize = iconSize, tint = c.glyph) { overflow = true }
                IrisMenu(overflow, { overflow = false }) {
                    // 4.0.2（#43）：不是最后一条时，「从这里重新生成」收在 ⋯ 里（最后一条外面已有按钮）
                    if (!isLast) IrisMenuItem(I18n.s(R.string.r402_regen_here), IrisIcons.Reload) { overflow = false; onRegenerate() }
                    // translate the answer (thinking excluded), shown under the reply.
                    if (answer.isNotBlank()) IrisMenuItem(TranslateText.TRANSLATE, IrisIcons.Translate) { overflow = false; translator.translateMessage(message.id, answer) }
                    // 3.3.5：全屏选择文本（拖到边缘自动滚动，适合大段选中）
                    val selectText = LocalSelectionActions.current?.onSelectText
                    if (selectText != null && answer.isNotBlank()) IrisMenuItem(I18n.s(R.string.sel335_title), IrisIcons.Copy) { overflow = false; selectText(answer) }
                    if (onEdit != null) IrisMenuItem(VersionText.EDIT_REPLY, IrisIcons.Edit) { overflow = false; onEdit() }
                    if (onRemember != null) IrisMenuItem(VersionText.REMEMBER, IrisIcons.Memory) { overflow = false; onRemember() }
                    if (onShowPrompt != null) IrisMenuItem(ActionRowText.SHOW_PROMPT, IrisIcons.Prompt) { overflow = false; onShowPrompt() }
                    if (onDelete != null) IrisMenuItem(I18n.s(R.string.del244_delete), IrisIcons.Trash, destructive = true) { overflow = false; onDelete() }
                }
            }
        }
        if (meta.isNotEmpty()) {
            Text(
                meta, style = IrisType.caption, color = c.textTertiary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = btn).wrapContentHeight(Alignment.CenterVertically).padding(start = IrisDimens.space6),
            )
        }
    }
}

@Composable
private fun ThinkingBlock(text: () -> String, inProgress: () -> Boolean, streaming: Boolean, elapsedMs: Long, initiallyExpanded: Boolean = true, answerStarted: Boolean = false) {
    val c = Iris.colors
    // 3.1.2 思考默认折叠：打开后思考块一出现就是收起的（点开照常；自动收起逻辑不变）
    val foldByDefault = rememberFoldThinkingByDefault()
    var expanded by rememberSaveable { mutableStateOf(ThinkFold.initialExpanded(initiallyExpanded, foldByDefault)) }
    // 思考自动收起：本条正在生成、正文刚开始输出时收起一次（之后用户再点开不再干预）
    if (streaming) {
        val autoFold = rememberAutoFoldThinking()
        androidx.compose.runtime.LaunchedEffect(answerStarted, autoFold) {
            if (ThinkFold.shouldFold(autoFold, streaming, answerStarted)) expanded = false
        }
    }
    var full by rememberSaveable { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, if (reduce) snap() else IrisMotion.standard(), label = "thinkArrow")
    val thinking by remember(inProgress) { derivedStateOf { inProgress() } }
    val hasText by remember(text) { derivedStateOf { text().isNotBlank() } }
    Column {
        Row(
            Modifier
                .heightIn(min = 36.dp)
                .clip(IrisRadius.smallShape)
                .clickable { expanded = !expanded }
                .padding(horizontal = IrisDimens.space6),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(IrisDimens.space6),
        ) {
            ThinkIcon(thinking && !reduce, text)
            // 3.1.2: 结束瞬间引擎的用时可能还没写回，先用本地计时，避免「已思考」→「已思考（x 秒）」跳两次。
            var t0 by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
            var localMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
            androidx.compose.runtime.LaunchedEffect(thinking) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (thinking) t0 = now else if (t0 > 0L) localMs = now - t0
            }
            val shownMs = if (elapsedMs > 0) elapsedMs else localMs
            val title = when {
                thinking -> I18n.s(R.string.chat_234bae)
                shownMs > 0 -> I18n.s(R.string.chat_78b04b, Format.seconds(shownMs))
                else -> I18n.s(R.string.chat_6df621)
            }
            // 2.7.4：「正在思考」轻微呼吸 + 流光；结束时标题淡入淡出切换，不闪。
            androidx.compose.animation.Crossfade(
                targetState = title, animationSpec = if (reduce) snap() else IrisMotion.standard(), label = "thinkTitle",
                modifier = Modifier.weight(1f, fill = false),
            ) { t ->
                Text(
                    t, style = IrisType.label, color = c.textSecondary,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    // 3.1.1: no opacity pulse (read as flicker), only a slow soft sweep.
                    modifier = Modifier.thinkShimmer(thinking && !reduce),
                )
            }
            Icon(
                IrisIcons.ChevronDown, if (expanded) I18n.s(R.string.chat_83cb1e) else I18n.s(R.string.chat_fedcac),
                tint = c.glyph, modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = arrow },
            )
        }
        // While thinking streams the body is already there (one line tall), so the first words do
        // not arrive together with an expand animation of a container that is still growing.
        // jumps to its end as soon as the list scrolls (garbled text under a fling mid-animation).
        // 3.3.5：220 ms 固定时长；左侧竖线改为 drawBehind 画（原 Row + IntrinsicSize.Min 每帧要把长文本量两遍，
        // 是展开 / 收起发卡的主因）；收起到底后不再组合正文（ScrollSafeFold 的 present）。
        ScrollSafeFold(visible = expanded && (hasText || (streaming && thinking)), tweenMs = com.iris.localai.ui.components.FoldMotion.THINK_MS) {
            val line = c.outline
            // 4.0.3 半折叠（RJ）：思考进行中只露最后几行、顶部渐隐、自动跟到底；点正文看全部
            val peek = ThinkPeek.active(streaming, thinking, full)
            val peekStyle = IrisType.secondary.copy(lineHeight = IrisType.message.lineHeight.times(0.88f)).chatScaled()
            val peekH = with(androidx.compose.ui.platform.LocalDensity.current) { peekStyle.lineHeight.toDp() } * ThinkPeek.LINES
            val peekScroll = rememberScrollState()
            if (peek) androidx.compose.runtime.LaunchedEffect(Unit) {
                androidx.compose.runtime.snapshotFlow { peekScroll.maxValue }.collect { peekScroll.scrollTo(it) }
            }
            ThinkingParagraphs(
                text, animate = streaming && thinking,
                modifier = Modifier
                    .then(if (!peek) Modifier else Modifier
                        .clickable(interactionSource = null, indication = null) { full = true }
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            if (peekScroll.value > 0) drawRect(
                                androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                            )
                        }
                        .heightIn(max = peekH)
                        .verticalScroll(peekScroll, enabled = false))
                    .padding(start = IrisDimens.space6, top = IrisDimens.space4)
                    .drawBehind {
                        val w = com.iris.localai.ui.theme.IrisStroke.Medium.toPx() // Beta6（U3）：竖线 4 dp → 2 dp 圆头
                        drawRoundRect(line, size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2))
                    }
                    .padding(start = com.iris.localai.ui.theme.IrisStroke.Medium + IrisDimens.space12),
            )
        }
    }
}

/** 2.7.4：思考标题动效参数（纯常量，单测）。 */
object ThinkMotion {
    /** 呼吸最暗透明度（原 0.4 偏重，改轻）。 */
    const val PULSE_MIN = 0.6f
    const val PULSE_MS = 1100
    /** 流光扫过一次的时长（3.1.1：放慢，更柔）。 */
    const val SHIMMER_MS = 2200
    /** 3.1.1 思考图标的呼吸：缩放下限与周期（只缩放，不改透明度）。 */
    const val ICON_SCALE_MIN = 0.86f
    const val ICON_MS = 1800
    /** 思考图标：静止相位；轨道倾角（度，交叉成 X）；拖尾点数与间隔；结束淡出时长。 */
    const val ORBIT_REST = 0.12f
    val ORBIT_TILTS = floatArrayOf(-40f, 40f)
    const val TAIL = 3
    const val TAIL_STEP = 0.03f
    const val SETTLE_MS = 400
    /** 转速：0 token/s 时一圈 [SLOW_MS]，[FAST_TPS] 及以上一圈 [FAST_MS]，中间线性。 */
    const val SLOW_MS = 1500f
    const val FAST_MS = 420f
    const val FAST_TPS = 40f
    const val RATE_WINDOW_NS = 250_000_000L
    const val RATE_SMOOTH = 0.35f
    const val PERIOD_SMOOTH = 0.06f
    fun periodMs(tps: Float): Float {
        val k = (tps / FAST_TPS).coerceIn(0f, 1f)
        return SLOW_MS + (FAST_MS - SLOW_MS) * k
    }
    /** 估算 [text] 从 [from] 起新增部分的 token 数：中日韩字符各算 1，其余每 4 个字符算 1。 */
    fun tokens(text: String, from: Int): Float {
        var cjk = 0; var other = 0
        for (i in from.coerceAtLeast(0) until text.length) {
            val ch = text[i]
            if (ch.code in 0x3000..0x9FFF || ch.code in 0xAC00..0xD7AF || ch.code in 0xF900..0xFAFF) cjk++ else other++
        }
        return cjk + other / 4f
    }
    /** 一颗行星在单位轨道上的位置：x、y ∈ [-1,1]，z>0 在恒星前面；[tilt] 为该轨道当前倾角（含自转 [rot]）。 */
    data class Planet(val x: Float, val y: Float, val z: Float, val tilt: Float)
    /** [p] 行星相位（可为负，按周期取）；两颗行星各走一条轨道，相差半圈。 */
    fun planets(p: Float): List<Planet> {
        val t = 2 * Math.PI * p
        return ORBIT_TILTS.mapIndexed { i, tilt ->
            val a = t + i * Math.PI
            val sn = Math.sin(a).toFloat()
            Planet(Math.cos(a).toFloat(), sn, sn, tilt)
        }
    }
    /** 流光位置 [t]∈[0,1) → 高光中心在宽度上的比例（从左外到右外）。 */
    fun shimmerX(t: Float): Float = -0.3f + 1.6f * t.coerceIn(0f, 1f)
}

/** 思考图标：中心恒星，两颗行星沿交叉成 X 的两条（不画出的）轨道环绕，各带一小段拖尾。
 *  转速跟随思考文字的实时生成速度（约 0–40+ token/s），平滑过渡；结束后颜色淡回、定格。
 *  注意：不看 LocalDecorativeMotion（生成中它为 false，图标会不动），只尊重「减少动效」（由调用方传入）。 */
@Composable
private fun ThinkIcon(animate: Boolean, text: () -> String) {
    val c = Iris.colors
    val tint by androidx.compose.animation.animateColorAsState(
        if (animate) c.accent else c.textSecondary,
        androidx.compose.animation.core.tween(ThinkMotion.SETTLE_MS), label = "orbitTint",
    )
    val phase = remember { androidx.compose.runtime.mutableFloatStateOf(ThinkMotion.ORBIT_REST) }
    LaunchedEffect(animate) {
        if (!animate) { phase.floatValue = ThinkMotion.ORBIT_REST; return@LaunchedEffect }
        var lastNs = 0L
        var seenLen = text().length
        var winNs = 0L; var winTok = 0f
        var tps = 0f
        var period = ThinkMotion.periodMs(0f)
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (lastNs != 0L) {
                    val dt = (now - lastNs).coerceAtMost(100_000_000L)
                    val t = text()
                    if (t.length > seenLen) { winTok += ThinkMotion.tokens(t, seenLen); seenLen = t.length }
                    else if (t.length < seenLen) seenLen = t.length
                    winNs += dt
                    if (winNs >= ThinkMotion.RATE_WINDOW_NS) {
                        val inst = winTok * 1e9f / winNs
                        tps += (inst - tps) * ThinkMotion.RATE_SMOOTH
                        winNs = 0L; winTok = 0f
                    }
                    // 周期也做平滑，速度变化时不会突然跳。
                    period += (ThinkMotion.periodMs(tps) - period) * ThinkMotion.PERIOD_SMOOTH
                    phase.floatValue = (phase.floatValue + dt / 1e6f / period) % 1f
                }
                lastNs = now
            }
        }
    }
    androidx.compose.foundation.Canvas(Modifier.size(ActionIcons.SIZE_DP.dp)) {
        val p = phase.floatValue
        val u = size.minDimension / 18f
        val cx = size.width / 2f; val cy = size.height / 2f
        val rx = 7.8f * u; val ry = 2.8f * u
        val pivot = androidx.compose.ui.geometry.Offset(cx, cy)
        val tails = if (animate) ThinkMotion.TAIL else 0
        // 先画恒星后面的（含拖尾），再画恒星，再画前面的。
        for (front in listOf(false, true)) {
            if (front) drawCircle(tint, radius = 2.5f * u, center = pivot)
            for (i in ThinkMotion.ORBIT_TILTS.indices) {
                for (k in tails downTo 0) {
                    val pl = ThinkMotion.planets(p - k * ThinkMotion.TAIL_STEP)[i]
                    if ((pl.z >= 0f) != front) continue
                    val fade = 1f - k.toFloat() / (tails + 1)
                    drawPlanet(pl, cx, cy, rx, ry, u, tint, if (k == 0) 1f else 0.45f * fade, if (k == 0) 1f else 0.4f + 0.4f * fade)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlanet(
    pl: ThinkMotion.Planet, cx: Float, cy: Float, rx: Float, ry: Float, u: Float, tint: Color, alphaK: Float, sizeK: Float,
) {
    val x = pl.x * rx; val y = pl.y * ry
    val rad = Math.toRadians(pl.tilt.toDouble())
    val px = cx + (x * Math.cos(rad) - y * Math.sin(rad)).toFloat()
    val py = cy + (x * Math.sin(rad) + y * Math.cos(rad)).toFloat()
    val depth = (pl.z + 1f) / 2f // 0 远 … 1 近
    drawCircle(tint.copy(alpha = (0.5f + 0.5f * depth) * alphaK),
        radius = 1.8f * u * (0.72f + 0.42f * depth) * sizeK,
        center = androidx.compose.ui.geometry.Offset(px, py))
}

/** 3.1.1 消息里的小图标统一尺寸。 */
object ActionIcons {
    const val SIZE_DP = 20 // 3.7.8（RJ 12-20）：稍微放大一点（18 → 20）
    /** 3.3.5：操作按钮触控区（原 40 dp，收紧防小屏超宽）。 */
    const val BUTTON_DP = 38 // 3.7.8：36 → 38
    /** 一行放下 [count] 个按钮所需宽度（dp）。 */
    fun rowWidthDp(count: Int): Int = BUTTON_DP * count
}

/** 生成中的思考标题：一道淡淡的高光从左扫到右（只画在文字上，不改布局）。 */
@Composable
private fun Modifier.thinkShimmer(enabled: Boolean): Modifier {
    if (!enabled) return this // 生成中 LocalDecorativeMotion 为 false，这里不看它，否则流光永远不出现
    val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "thinkShimmer")
    val t by tr.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(ThinkMotion.SHIMMER_MS, easing = androidx.compose.animation.core.LinearEasing)),
        label = "thinkShimmerT",
    )
    val hi = Iris.colors.text
    return this
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val cx = size.width * ThinkMotion.shimmerX(t)
            val half = size.width * 0.32f
            drawRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Color.Transparent, hi.copy(alpha = 0.22f), hi.copy(alpha = 0.5f), hi.copy(alpha = 0.22f), Color.Transparent), startX = cx - half, endX = cx + half,
                ),
                blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop,
            )
        }
}

/**
 * Thinking text as one Text per paragraph: finished paragraphs keep the same String, so Compose
 * skips them and never lays them out again; only the last paragraph re-wraps as text streams in.
 */
@Composable
private fun ThinkingParagraphs(text: () -> String, animate: Boolean, modifier: Modifier = Modifier) {
    val c = Iris.colors
    val shown by rememberRevealedText(text, animate)
    val splitter = remember { ParagraphSplitter() }
    val paragraphs = remember(shown) { splitter.split(shown) }
    val style = IrisType.secondary.copy(lineHeight = IrisType.message.lineHeight.times(0.88f)).chatScaled()
    val lineMin = with(androidx.compose.ui.platform.LocalDensity.current) { style.lineHeight.toDp() }
    Column(modifier.heightIn(min = if (animate) lineMin else 0.dp), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
        paragraphs.forEachIndexed { i, p ->
            androidx.compose.runtime.key(i) { Text(p, style = style, color = c.textSecondary) }
        }
    }
}

/**
 * Wraps one chat message. Messages created just now rise and fade into place; messages loaded
 * from history (or recycled while scrolling) render immediately. graphicsLayer only.
 */
@Composable
fun MessageRow(message: ChatMessage, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduce = LocalReduceMotion.current
    val fresh = remember(message.id) { !reduce && System.currentTimeMillis() - message.createdAt < 1500 }
    val rise = remember(message.id) { Animatable(if (fresh) 0f else 1f) }
    if (fresh) LaunchedEffect(message.id) { rise.animateTo(1f, IrisMotion.Gentle.float()) }
    val user = message.role == Role.USER
    Box(
        modifier
            .fillMaxWidth()
            .widthIn(max = IrisDimens.messageMaxWidth)
            .padding(horizontal = IrisSpace.L)
            .graphicsLayer {
                val v = rise.value
                alpha = v.coerceIn(0f, 1f)
                translationY = (1f - v) * 14.dp.toPx()
                if (user) {
                    val s = 0.94f + 0.06f * v
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(1f, 1f)
                }
            },
    ) { content() }
}

fun ChatMessage.isUser() = role == Role.USER

/** 2.0.x: labels of the message-version switcher and the new message actions. */
object VersionText {
    val PREV: String get() = I18n.s(R.string.chat_b54f81)
    val NEXT: String get() = I18n.s(R.string.chat_4630a8)
    val EDIT_REPLY: String get() = I18n.s(R.string.chat_3d23ae)
    val EDITED: String get() = I18n.s(R.string.chat_9b7287)
    val REMEMBER: String get() = I18n.s(R.string.chat_15bc4e)
    /** 0-based [active] of [count] → "2/3". */
    fun label(active: Int, count: Int): String = "${active + 1}/$count"
}

/** 2.0.x: compact ‹ 2/3 › under a message with more than one version; nothing otherwise. */
@Composable
fun VersionSwitcher(message: ChatMessage, onSwitch: (Int) -> Unit, modifier: Modifier = Modifier) {
    val n = MessageVersions.count(message)
    if (n < 2) return
    val i = MessageVersions.active(message)
    val c = Iris.colors
    Row(modifier.height(IrisDimens.space32), verticalAlignment = Alignment.CenterVertically) {
        PressableIcon(
            IrisIcons.ChevronLeft, VersionText.PREV, size = IrisDimens.space32, iconSize = IrisDimens.space16,
            tint = c.textSecondary, enabled = i > 0, haptic = true,
        ) { onSwitch(i - 1) }
        Text(VersionText.label(i, n), style = IrisType.caption, color = c.textSecondary, maxLines = 1)
        PressableIcon(
            IrisIcons.ChevronRight, VersionText.NEXT, size = IrisDimens.space32, iconSize = IrisDimens.space16,
            tint = c.textSecondary, enabled = i < n - 1, haptic = true,
        ) { onSwitch(i + 1) }
    }
}

/** texts of the 「记住？」 chip. */
internal object MemoryChipText {
    val DISMISS: String get() = I18n.s(R.string.chat_c0d5d6)
    fun label(text: String): String { val t = if (text.length > 24) text.take(23) + Typography.ellipsis else text; return I18n.s(R.string.chat_664f6a, t) }
}

/** 「＋ 记住？「…」」 under a finished reply: tap saves, ✕ / long press ignores. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MemorySuggestionChip(text: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val c = Iris.colors
    Row(
        Modifier
            .padding(top = IrisDimens.space4)
            .clip(IrisRadius.pillShape)
            .background(c.accentContainer)
            .combinedClickable(onClick = onAccept, onLongClick = onDismiss)
            .heightIn(min = 32.dp)
            .padding(start = IrisDimens.space12, end = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            MemoryChipText.label(text), style = IrisType.secondary, color = c.onAccentContainer, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        PressableIcon(IrisIcons.Close, MemoryChipText.DISMISS, size = 32.dp, iconSize = 16.dp, tint = c.onAccentContainer, onClick = onDismiss)
    }
}

/** D4: 「出处：租房合同.md · 第 3 段」 chips; a tap shows the snippet. */
/** D: 「来源」 under a web_search answer — number + title + domain, tap opens the page. */
@Composable
private fun WebSourceChips(sources: List<Citations.Source>) {
    val c = Iris.colors
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    // 3.5.3：来源不再横排一行，改成「来源 · N ▾」折叠，展开后一条一行
    SourceFold(sources.size) {
        sources.forEach { s ->
            SourceLine("${s.n}", s.title, s.domain) { runCatching { uri.openUri(s.url) } }
        }
    }
}

/** 3.5.3：引用来源折叠块，默认收起；点标题展开成竖排列表。 */
@Composable
private fun SourceFold(count: Int, content: @Composable () -> Unit) {
    val c = Iris.colors
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "srcFold")
    Column(Modifier.fillMaxWidth().padding(top = IrisDimens.space4)) {
        Row(
            Modifier
                .clip(IrisRadius.pillShape)
                .background(c.surfaceVariant)
                .clickable { open = !open }
                .heightIn(min = 32.dp)
                .padding(start = IrisDimens.space12, end = IrisDimens.space8, top = IrisDimens.space4, bottom = IrisDimens.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${I18n.s(R.string.chat_26ca20)} · $count", style = IrisType.caption, color = c.textSecondary, maxLines = 1)
            Icon(
                IrisIcons.ChevronDown, null, tint = c.textTertiary,
                modifier = Modifier.padding(start = 2.dp).size(16.dp).graphicsLayer { rotationZ = turn },
            )
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().padding(top = IrisDimens.space4)) { content() }
        }
    }
}

@Composable
private fun SourceLine(num: String, title: String, sub: String?, onClick: () -> Unit) {
    val c = Iris.colors
    Row(
        Modifier.fillMaxWidth().clip(IrisRadius.pillShape).clickable(onClick = onClick)
            .heightIn(min = 36.dp).padding(horizontal = IrisDimens.space8, vertical = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(num, style = IrisType.caption, color = c.textTertiary, modifier = Modifier.widthIn(min = 20.dp))
        Text(
            title, style = IrisType.caption, color = c.text, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!sub.isNullOrEmpty()) Text(
            "  ·  $sub", style = IrisType.caption, color = c.textTertiary, maxLines = 1,
        )
    }
}

@Composable
private fun KbSourceChips(sources: List<String>, all: List<String> = sources) {
    val c = Iris.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    // 3.5.3：和网页来源一样改成折叠，展开后一条一行
    SourceFold(sources.size) {
        sources.forEach { label ->
            val n = all.indexOf(label) + 1
            SourceLine(if (n > 0) "$n" else "·", KbSource.display(label), null) { open = label }
        }
    }
    open?.let { label ->
        val text by androidx.compose.runtime.produceState<String?>(null, label) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val (file, idx) = KbSource.parse(label)
                runCatching { (context.applicationContext as IrisApp).container.agent.knowledge.chunksOf(file).getOrNull(idx) }.getOrNull().orEmpty()
            }
        }
        IrisDialog(
            onDismiss = { open = null }, title = KbSource.display(label), confirmText = I18n.s(R.string.ui_b15d91), onConfirm = { open = null }, dismissText = null,
        ) {
            androidx.compose.foundation.layout.Box(Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(
                    when (val t = text) { null -> I18n.s(R.string.chat_62a33a); "" -> I18n.s(R.string.chat_9a6156); else -> t },
                    style = IrisType.body, color = c.text,
                )
            }
        }
    }
}

/** 思考自动收起：何时收起。纯函数，单测覆盖。 */
/** 4.0.3 半折叠思考：进行中只露 [LINES] 行，点开看全部。纯函数，单测。 */
internal object ThinkPeek {
    const val LINES = 4
    fun active(streaming: Boolean, thinking: Boolean, full: Boolean): Boolean = streaming && thinking && !full
}

internal object ThinkFold {
    fun shouldFold(enabled: Boolean, streaming: Boolean, answerStarted: Boolean): Boolean = enabled && streaming && answerStarted
    /** 3.1.2：思考块初始是否展开——「思考默认折叠」打开时一律收起。 */
    fun initialExpanded(requested: Boolean, foldByDefault: Boolean): Boolean = requested && !foldByDefault
}

@Composable
private fun rememberFoldThinkingByDefault(): Boolean {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? IrisApp ?: return false
    val s by app.container.settings.settings.collectAsStateWithLifecycle()
    return s.foldThinkingByDefault
}

@Composable
private fun rememberAutoFoldThinking(): Boolean {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? IrisApp ?: return false
    val s by app.container.settings.settings.collectAsStateWithLifecycle()
    return s.autoFoldThinking
}
