package com.iris.localai.ui.chat

import com.iris.localai.ui.components.IrisMenu
import com.iris.localai.ui.components.IrisMenuItem
import com.iris.localai.ui.components.IrisSheet
import com.iris.localai.ui.components.SheetHeader
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.feedback.FeedbackVoice
import com.iris.localai.ui.theme.IrisSpace
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.localai.data.TurnRef
import com.iris.localai.data.TurnRefKind
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.motion.motion
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion

// ------------------------------------------------------------------ 2.2 voice capsule

/** What a tap on the capsule does. */
enum class CapsuleTap { STOP, SEND, CALL }

/**
 * the one long accent capsule bottom-right (replaces the 1.10.2 mic + round button).
 * Empty input: tap = 语音通话, long-press = 语音输入 (release to finish, slide up to cancel).
 * Text / attachments: 发送. Generating: 停止. Pure (unit-tested).
 */
object VoiceCapsule {
    const val WIDTH_DP = 72f
    const val HEIGHT_DP = 40f
    /** Slide this far up while holding → release cancels the dictation. 3.5.4（RJ 23:53）：56 → 96，稍微动一下不再算取消。 */
    const val CANCEL_DRAG_DP = 96f
    /** Scale while dictating (the capsule swells a little). */
    const val HOLD_SCALE = 1.08f

    fun tap(action: ComposerAction): CapsuleTap = when (action) {
        ComposerAction.STOP -> CapsuleTap.STOP
        ComposerAction.SEND -> CapsuleTap.SEND
        ComposerAction.VOICE -> CapsuleTap.CALL
    }

    /**
     * Long-press dictation: empty input (语音) or, since 4.0.0 Beta6 第6包, with text (发送 — tap still
     * sends, hold dictates and appends after the text; RJ 12-24). While generating, 发送 keeps its
     * 「打断并发送」 hold menu (handled before this check).
     */
    fun canDictate(action: ComposerAction): Boolean = action == ComposerAction.VOICE || action == ComposerAction.SEND

    fun label(action: ComposerAction): String = when (action) {
        ComposerAction.STOP -> ComposerText.STOP
        ComposerAction.SEND -> ComposerText.SEND
        ComposerAction.VOICE -> ComposerText.CALL_HOLD
    }

    /** [upPx] = how far the finger moved up from where it went down (px). */
    fun cancelArmed(upPx: Float, density: Float): Boolean = upPx >= CANCEL_DRAG_DP * density

    /**
     * how far the finger slid up ON SCREEN (px) since the long-press began. Pointer positions
     * are local to the capsule, so when the layout moves under a still finger (the soft keyboard
     * hides and the composer drops 300 px) the local y changes although the finger did not move —
     * that used to read as an upward slide and cancel the dictation. Adding the capsule's own
     * position in the window ([startOriginY] at the press, [originY] now) turns both into window
     * coordinates, so a layout shift alone is 0.
     */
    fun slideUpPx(startFingerY: Float, startOriginY: Float, fingerY: Float, originY: Float): Float =
        (startOriginY + startFingerY) - (originY + fingerY)

    /**
     * D: a dictation shorter than this (finger lifted right after the long-press fired)
     * records nothing useful — discard it instead of sending an empty transcript.
     */
    const val MIN_HOLD_MS = 350L

    enum class HoldEnd { SEND, CANCEL }

    /** How a hold ends: slid up (armed) or too short = cancel, otherwise finish and send. */
    fun holdEnd(armed: Boolean, heldMs: Long): HoldEnd =
        if (armed || heldMs < MIN_HOLD_MS) HoldEnd.CANCEL else HoldEnd.SEND

    /**
     * D: whether the hold is over after an event. Only the finger that started it counts
     * (a second finger landing or lifting no longer ends or cancels it); its change missing from
     * the event means the system took the pointer away (cancel), which also ends the hold.
     */
    fun trackedLifted(trackedPresent: Boolean, trackedPressed: Boolean): Boolean = !trackedPresent || !trackedPressed

    /** [slideUpPx] + [cancelArmed]: the decision the long-press loop makes on every pointer event. */
    fun cancelArmed(startFingerY: Float, startOriginY: Float, fingerY: Float, originY: Float, density: Float): Boolean =
        cancelArmed(slideUpPx(startFingerY, startOriginY, fingerY, originY), density)
}

/** 4000046：发送键的「对勾」脸（不和 [ComposerAction] 的序号撞）。 */
private const val CHECK_FACE = 100

/**
 * 2.2 voice capsule. One gesture detector for all three states, so a long-press can never also fire
 * a tap: VOICE waits for the long-press timeout (tap = call, hold = dictate), SEND / STOP are taps.
 */
/** 3.4.0：停止按钮的反色（纯函数）。底 = 正文色，图标 = 页面底色（不透明）。 */
object ComposerStopStyle {
    fun background(text: androidx.compose.ui.graphics.Color) = text.copy(alpha = 1f)
    fun content(page: androidx.compose.ui.graphics.Color) = page.copy(alpha = 1f)
}

@Composable
internal fun VoiceCapsuleButton(
    action: ComposerAction,
    holding: Boolean,
    micLevel: Float,
    sendEnabled: Boolean,
    cancelArmed: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCall: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    onHoldCancel: () -> Unit,
    onCancelArmed: (Boolean) -> Unit,
    /** a reply is running — a long press on 发送 offers 「打断并发送」. */
    generating: Boolean = false,
    onInterruptSend: () -> Unit = {},
    /** 4000046：改用户消息选了「编辑」→ 发送键画对勾。 */
    sendCheck: Boolean = false,
    /** 4000046：改用户消息时发送键的无障碍说明（保存修改 / 重新发送；null = 照旧「发送」）。 */
    sendLabel: String? = null,
) {
    val c = Iris.colors
    var interruptMenu by remember { mutableStateOf(false) }
    val interruptNow by rememberUpdatedState(onInterruptSend)
    val canInterrupt = generating && action == ComposerAction.SEND
    val reduce = LocalReduceMotion.current
    val haptics = com.iris.localai.ui.feedback.rememberIrisFeedback()
    val tapNow by rememberUpdatedState<() -> Unit> {
        when (VoiceCapsule.tap(action)) {
            CapsuleTap.STOP -> { haptics.perform(FeedbackEvent.TICK); onStop() }
            CapsuleTap.SEND -> if (sendEnabled) onSend()
            CapsuleTap.CALL -> { haptics.perform(FeedbackEvent.TICK); onCall() }
        }
    }
    val start by rememberUpdatedState(onHoldStart)
    val end by rememberUpdatedState(onHoldEnd)
    val cancel by rememberUpdatedState(onHoldCancel)
    val armed by rememberUpdatedState(onCancelArmed)
    val actionNow by rememberUpdatedState(action)
    val canInterruptNow by rememberUpdatedState(canInterrupt)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        when { holding -> VoiceCapsule.HOLD_SCALE; pressed -> IrisMotion.PRESS_SCALE_BUTTON; else -> 1f },
        IrisMotion.Press.float(), label = "capsuleScale",
    )
    val bg by animateColorAsState(
        when {
            cancelArmed -> c.danger
            action == ComposerAction.SEND && !sendEnabled -> c.accent.copy(alpha = 0.35f)
            // 3.4.0：停止与发送一眼分开——停止用反色（深色模式白底、浅色模式黑底）
            action == ComposerAction.STOP -> ComposerStopStyle.background(c.text)
            else -> c.accent
        },
        IrisMotion.Color.spec(), label = "capsuleBg",
    )
    // Ripple ring while dictating: one Animatable looping 0 → 1 (IrisMotion.loop), off with reduce motion.
    val ring = remember { Animatable(0f) }
    LaunchedEffect(holding, reduce) {
        if (!holding || reduce) { ring.snapTo(0f); return@LaunchedEffect }
        while (true) { ring.snapTo(0f); ring.animateTo(1f, IrisMotion.loop(IrisMotion.PULSE_PERIOD_MS * 2)) }
    }
    val shape = IrisRadius.pillShape
    // the capsule's top in window coordinates (a layout shift moves it; see VoiceCapsule.slideUpPx).
    val originY = remember { floatArrayOf(0f) }
    Box(
        Modifier
            .onGloballyPositioned { originY[0] = it.positionInWindow().y }
            .size(VoiceCapsule.WIDTH_DP.dp, VoiceCapsule.HEIGHT_DP.dp)
            .drawBehind {
                if (holding && ring.value > 0f) {
                    val grow = 10.dp.toPx() * ring.value
                    drawRoundRect(
                        bg.copy(alpha = 0.45f * (1f - ring.value)),
                        topLeft = Offset(-grow, -grow),
                        size = Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = CornerRadius(size.height / 2 + grow),
                        style = Stroke(com.iris.localai.ui.theme.IrisStroke.Medium.toPx()), // Beta6（U3）
                    )
                }
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .drawBehind { drawRect(bg) }
            .semantics {
                role = Role.Button
                val l = if (action == ComposerAction.SEND && sendLabel != null) sendLabel else VoiceCapsule.label(action)
                contentDescription = l
                onClick(l) { tapNow(); true }
            }
            .pointerInput(Unit) {
                // D: keyed on Unit — a partial transcript turning the capsule into 发送 mid-hold
                // used to restart this detector, which ended (and sent) the dictation under the finger.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downOrigin = originY[0]
                    pressed = true
                    val action = actionNow
                    val canInterrupt = canInterruptNow
                    if (canInterrupt) {
                        // tap = 发送 (补充 / 「停…」), hold = the 「打断并发送」 menu.
                        var up = false
                        val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            up = waitForUpOrCancellation()?.also { it.consume() } != null
                        } == null
                        pressed = false
                        if (!held) { if (up) tapNow(); return@awaitEachGesture }
                        haptics.perform(FeedbackEvent.TICK)
                        interruptMenu = true
                        waitForUpOrCancellation()?.consume()
                        return@awaitEachGesture
                    }
                    if (!VoiceCapsule.canDictate(action)) {
                        val up = waitForUpOrCancellation()
                        pressed = false
                        if (up != null) { up.consume(); tapNow() }
                        return@awaitEachGesture
                    }
                    var lifted = false
                    val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        lifted = waitForUpOrCancellation()?.also { it.consume() } != null
                    } == null
                    if (!timedOut) { pressed = false; if (lifted) tapNow(); return@awaitEachGesture }
                    // Long-press → dictation until the finger lifts (1.14.1: lifting is the only end, a
                    // layout shift under the finger does not cut it off); slide up = cancel.
                    FeedbackVoice.dictating = true
                    haptics.perform(FeedbackEvent.LISTEN_START)
                    start()
                    val heldFrom = System.currentTimeMillis()
                    var isArmed = false
                    var done = false
                    try {
                        // D: the pointer stays routed to this node wherever it goes on screen
                        // (Main pass, outside the capsule too); positions are turned into window
                        // coordinates, so leaving the button or a layout shift is not a slide.
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Main)
                            e.changes.forEach { it.consume() }
                            val ch = e.changes.firstOrNull { it.id == down.id }
                            if (ch != null) {
                                // window coordinates — the keyboard closing (layout drops) is not a slide.
                                val now = VoiceCapsule.cancelArmed(down.position.y, downOrigin, ch.position.y, originY[0], density)
                                if (now != isArmed) { isArmed = now; armed(now) }
                            }
                            if (VoiceCapsule.trackedLifted(ch != null, ch?.pressed == true)) break
                        }
                    } finally {
                        if (!done) {
                            done = true
                            pressed = false
                            if (isArmed) armed(false)
                            when (VoiceCapsule.holdEnd(isArmed, System.currentTimeMillis() - heldFrom)) {
                                VoiceCapsule.HoldEnd.CANCEL -> cancel()
                                VoiceCapsule.HoldEnd.SEND -> end()
                            }
                            haptics.perform(FeedbackEvent.LISTEN_STOP)
                            FeedbackVoice.dictating = false
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        IrisMenu(expanded = interruptMenu && canInterrupt, onDismiss = { interruptMenu = false }) {
            IrisMenuItem(SendIntent.INTERRUPT_AND_SEND, IrisIcons.Stop) { interruptMenu = false; interruptNow() }
        }
        val face = if (action == ComposerAction.VOICE && holding) -1 else if (action == ComposerAction.SEND && sendCheck) CHECK_FACE else action.ordinal
        AnimatedContent(targetState = face, transitionSpec = { motion(reduce) { IrisMotion.pop() } }, label = "capsuleFace") { f ->
            when (f) {
                -1 -> LevelBars(micLevel, bars = 7, color = c.onAccent)
                ComposerAction.STOP.ordinal -> Icon(IrisIcons.Stop, null, tint = ComposerStopStyle.content(c.background), modifier = Modifier.size(20.dp))
                ComposerAction.SEND.ordinal -> Icon(IrisIcons.Send, null, tint = c.onAccent, modifier = Modifier.size(22.dp))
                CHECK_FACE -> Icon(IrisIcons.Check, null, tint = c.onAccent, modifier = Modifier.size(22.dp))
                else -> Icon(IrisIcons.Voice, null, tint = c.onAccent, modifier = Modifier.size(22.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ 2.2 「技能」 picker

/** One row of the 「技能」 sheet. */
data class RefItem(val ref: TurnRef, val title: String, val subtitle: String)

/** what the 「技能」 sheet lists. [skillToolOff] = the skill tool is disabled (no skills offered). */
data class RefCatalog(val skills: List<RefItem>, val tools: List<RefItem>, val skillToolOff: Boolean = false) {
    val isEmpty: Boolean get() = skills.isEmpty() && tools.isEmpty()
    val size: Int get() = skills.size + tools.size

    /** Case-insensitive match on name, title or description. */
    fun filter(query: String): RefCatalog {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return this
        fun RefItem.hit() = ref.name.lowercase().contains(q) || title.lowercase().contains(q) || subtitle.lowercase().contains(q)
        return copy(skills = skills.filter { it.hit() }, tools = tools.filter { it.hit() })
    }

    companion object {
        /** Show a search field once the list is longer than this. */
        const val SEARCH_FROM = 8
        val EMPTY = RefCatalog(emptyList(), emptyList())
    }
}

/** The picked references as removable chips above the text field. */
@Composable
internal fun RefChips(refs: List<TurnRef>, onRemove: (TurnRef) -> Unit, modifier: Modifier = Modifier) {
    val c = Iris.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(IrisDimens.space6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        refs.forEach { r ->
            Row(
                Modifier
                    .height(26.dp)
                    .clip(IrisRadius.pillShape)
                    .background(c.accentContainer)
                    .padding(start = IrisSpace.S, end = IrisSpace.XS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (r.kind == TurnRefKind.SKILL) IrisIcons.Skill else IrisIcons.Tool, null, tint = c.onAccentContainer, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(IrisDimens.space4))
                Text(r.token, style = IrisType.labelSmall, color = c.onAccentContainer, maxLines = 1)
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(IrisRadius.pillShape)
                        .semantics { contentDescription = ComposerText.removeRef(r.name) }
                        .clickable { onRemove(r) },
                    contentAlignment = Alignment.Center,
                ) { Icon(IrisIcons.Close, null, tint = c.onAccentContainer, modifier = Modifier.size(IrisDimens.space12)) }
            }
        }
    }
}

/** 2.2 「技能」 sheet: installed skills and agent tools; picking one adds a reference to the input. */
@Composable
internal fun SkillPickerSheet(catalog: RefCatalog, onPick: (TurnRef) -> Unit, onDismiss: () -> Unit) {
    val c = Iris.colors
    var query by remember { mutableStateOf("") }
    IrisSheet(onDismiss) {
        SheetHeader(ComposerText.SKILLS)
        if (catalog.size > RefCatalog.SEARCH_FROM) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IrisDimens.pageGutter, vertical = IrisDimens.space4)
                    .height(40.dp)
                    .clip(IrisRadius.pillShape)
                    .background(c.surfaceVariant)
                    .padding(horizontal = IrisDimens.space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(IrisIcons.Search, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(IrisDimens.space8))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(ComposerText.SKILL_SEARCH, style = IrisType.body, color = c.textTertiary)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = IrisType.body.copy(color = c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth())
                }
            }
        }
        val shown = catalog.filter(query)
        if (catalog.isEmpty) {
            Text(ComposerText.SKILLS_EMPTY, style = IrisType.body, color = c.textSecondary, modifier = Modifier.padding(horizontal = IrisDimens.pageGutter, vertical = IrisDimens.space24))
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                item { SectionLabel(ComposerText.SECTION_SKILLS) }
                if (shown.skills.isEmpty()) item {
                    EmptyLine(if (catalog.skillToolOff) ComposerText.SKILL_TOOL_OFF else if (query.isBlank()) ComposerText.NO_SKILLS else ComposerText.NO_MATCH)
                }
                items(shown.skills, key = { "s:" + it.ref.name }) { r -> androidx.compose.foundation.layout.Box(if (LocalReduceMotion.current) androidx.compose.ui.Modifier else androidx.compose.ui.Modifier.animateItem(fadeInSpec = IrisMotion.standard(), placementSpec = IrisMotion.Gentle.offset(), fadeOutSpec = IrisMotion.standard()), propagateMinConstraints = true) { RefRow(r) { onPick(r.ref) } } }
                item { SectionLabel(ComposerText.SECTION_TOOLS) }
                if (shown.tools.isEmpty()) item { EmptyLine(if (query.isBlank()) ComposerText.NO_TOOLS else ComposerText.NO_MATCH) }
                items(shown.tools, key = { "t:" + it.ref.name }) { r -> androidx.compose.foundation.layout.Box(if (LocalReduceMotion.current) androidx.compose.ui.Modifier else androidx.compose.ui.Modifier.animateItem(fadeInSpec = IrisMotion.standard(), placementSpec = IrisMotion.Gentle.offset(), fadeOutSpec = IrisMotion.standard()), propagateMinConstraints = true) { RefRow(r) { onPick(r.ref) } } }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, style = IrisType.labelSmall, color = Iris.colors.textTertiary, modifier = Modifier.padding(start = IrisDimens.pageGutter, top = IrisDimens.space12, bottom = IrisDimens.space4))

@Composable
private fun EmptyLine(text: String) =
    Text(text, style = IrisType.body, color = Iris.colors.textSecondary, modifier = Modifier.padding(horizontal = IrisDimens.pageGutter, vertical = IrisDimens.space8))

@Composable
private fun RefRow(item: RefItem, onClick: () -> Unit) {
    val c = Iris.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = IrisDimens.pageGutter, vertical = IrisSpace.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (item.ref.kind == TurnRefKind.SKILL) IrisIcons.Skill else IrisIcons.Tool, null, tint = c.textSecondary, modifier = Modifier.size(IrisDimens.space20))
        Spacer(Modifier.width(IrisDimens.space12))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = IrisType.body, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, style = IrisType.labelSmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
