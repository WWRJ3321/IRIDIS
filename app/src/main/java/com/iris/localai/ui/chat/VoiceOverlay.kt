package com.iris.localai.ui.chat

import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import com.iris.localai.voice.VoiceUiState
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.compositeOver
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.feedback.FeedbackVoice
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisDimens
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import android.media.AudioManager
import android.app.Activity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.motion.motionSpec
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion
import com.iris.localai.ui.motion.motion
import com.iris.localai.ui.components.StatusDot
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import com.iris.localai.voice.VoicePhase
import kotlin.math.PI
import kotlin.math.cos
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/** Full-screen hands-free voice conversation, ChatGPT-voice style. */
@Composable
fun VoiceOverlay(
    vm: ChatViewModel,
    onClose: () -> Unit,
    /** 3.1.3：语音按钮「抛出」的进度（[VoiceThrow]）；落地（1）前光球不显示，由飞行中的按钮代替。 */
    landing: () -> Float = { 1f },
    /** 3.1.3：光球画布在根布局里的位置（飞行终点）。 */
    onOrbBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** 3.2.0：true = 对话条样式（聊天记录留在屏幕上，底部一条语音条），false = 全屏。 */
    bar: Boolean = false,
) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    val state by vm.voice.state.collectAsStateWithLifecycle()
    var muted by rememberSaveable { mutableStateOf(false) }
    // 3.0 双模式：免提（自动断句）/ 按住说话；记在设置里，下次进来沿用。
    // Beta2：去掉按住说话模式，语音聊天只保留免提（自动断句）
    val ptt = false
    LaunchedEffect(ptt) { vm.voice.setPushToTalk(ptt); vm.setVoicePushToTalk(ptt) }
    // 3.0 进入动画：圆从小到大弹出、一圈波纹散开，文字和按钮随后升起。
    val appear = remember { Animatable(if (reduce) 1f else 0f) }
    // 3.1.3：从按钮抛进来时光球已经是满尺寸，波纹 / 按钮升起等到落地再开始。
    val thrown = remember { landing() < 1f }
    val landed by remember { androidx.compose.runtime.derivedStateOf { landing() >= 1f } }
    LaunchedEffect(landed) { if (!reduce && landed) appear.animateTo(1f, IrisMotion.Gentle.float()) }

    // The microphone only runs while this overlay is visible and the app is in the foreground.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        vm.voice.start()
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) onClose() }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            vm.voice.stop()
        }
    }
    BackHandler(onBack = onClose)
    // A light tick when the end of what you said was caught, so you know you were heard
    // without looking at the screen.
    val haptic = com.iris.localai.ui.feedback.rememberIrisFeedback()
    DisposableEffect(Unit) {
        FeedbackVoice.overlayOpen = true
        onDispose { FeedbackVoice.overlayOpen = false }
    }
    val bargeIns0 = remember { state.bargeIns }
    LaunchedEffect(state.bargeIns) { if (state.bargeIns > bargeIns0) haptic.perform(FeedbackEvent.BARGE_IN) }
    var lastPhase by remember { mutableStateOf(state.phase) }
    LaunchedEffect(state.phase) {
        val p = state.phase
        if (p == VoicePhase.RECOGNIZING && lastPhase == VoicePhase.LISTENING) {
            haptic.perform(FeedbackEvent.LISTEN_STOP)
        }
        if (p == VoicePhase.LISTENING && lastPhase == VoicePhase.PREPARING) haptic.perform(FeedbackEvent.LISTEN_START)
        if (p == VoicePhase.ERROR && lastPhase != VoicePhase.ERROR) haptic.perform(FeedbackEvent.ERROR)
        lastPhase = p
    }
    // Volume keys adjust media volume (where the reply plays) while the voice screen is open.
    val activity = LocalContext.current as? Activity
    val voiceComm = remember { vm.settings.value.bargeInVoiceComm }
    DisposableEffect(activity, voiceComm) {
        val prev = activity?.volumeControlStream ?: AudioManager.USE_DEFAULT_STREAM_TYPE
        activity?.volumeControlStream = if (voiceComm) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
        // 「更易打断」: replies play as a call. Put the phone in communication mode and keep the
        // loudspeaker (not the earpiece) unless a headset / Bluetooth device is connected.
        val am = activity?.getSystemService(AudioManager::class.java)
        if (voiceComm && am != null) runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            val devices = am.availableCommunicationDevices
            val external = devices.any {
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            if (!external) devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
        }
        onDispose {
            activity?.volumeControlStream = prev
            if (voiceComm && am != null) runCatching { am.clearCommunicationDevice(); am.mode = AudioManager.MODE_NORMAL }
        }
    }

    val accent = c.accent // HyperOS blue (was indigo)
    val phaseColor = when (state.phase) {
        VoicePhase.LISTENING -> if (muted) c.textTertiary else c.success
        VoicePhase.RECOGNIZING, VoicePhase.THINKING -> c.warning
        VoicePhase.SPEAKING -> accent
        VoicePhase.ERROR -> c.danger
        VoicePhase.PREPARING -> c.textTertiary
    }
    val phaseText = when (state.phase) {
        VoicePhase.PREPARING -> I18n.s(R.string.v311_vc_prep)
        VoicePhase.LISTENING -> if (muted) I18n.s(R.string.chat_557582) else I18n.s(R.string.chat_5cca6a)
        VoicePhase.RECOGNIZING -> I18n.s(R.string.chat_b77edf)
        VoicePhase.THINKING -> I18n.s(R.string.chat_1b0a9d)
        // 3.1.1: short status words; how to interrupt is in the 打断 button below.
        VoicePhase.SPEAKING -> if (state.awaitingAudio) I18n.s(R.string.v311_vc_next) else I18n.s(R.string.v311_vc_speak)
        VoicePhase.ERROR -> I18n.s(R.string.v311_vc_err)
    }

    if (bar) {
        VoiceBar(
            state = state, muted = muted, phaseColor = phaseColor, phaseText = phaseText, accent = accent,
            onMute = { muted = !muted; vm.voice.setMuted(muted) },
            onInterrupt = { vm.voice.interrupt() },
            onOrb = { if (state.phase == VoicePhase.ERROR) vm.voice.start() else vm.voice.interrupt() },
            onClose = onClose,
        )
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.chatBackground)
            .background(
                Brush.verticalGradient(
                    0f to accent.copy(alpha = if (c.isDark) 0.18f else 0.10f),
                    0.55f to Color.Transparent,
                    1f to accent.copy(alpha = if (c.isDark) 0.08f else 0.05f),
                ),
            )
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Status pill
            Spacer(Modifier.height(IrisDimens.space20))
            Row(
                Modifier
                    .background(c.surfaceVariant.copy(alpha = 0.7f), IrisRadius.pillShape)
                    .padding(horizontal = IrisSpace.M, vertical = IrisDimens.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dotColor by animateColorAsState(phaseColor, IrisMotion.standard(), label = "phaseColor")
                StatusDot(dotColor, active = state.phase != VoicePhase.PREPARING && !muted)
                Spacer(Modifier.size(IrisDimens.space8))
                AnimatedContent(
                    targetState = phaseText,
                    transitionSpec = { motion(reduce) { IrisMotion.crossfade() } },
                    label = "phaseText",
                ) { t -> Text(t, style = IrisType.labelSmall, color = c.text) }
            }
            if (state.phase == VoicePhase.ERROR && !state.error.isNullOrBlank()) {
                Text(
                    state.error.orEmpty(), style = IrisType.caption, color = c.danger, textAlign = TextAlign.Center,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = IrisDimens.space32, vertical = IrisSpace.S),
                )
            }

            Spacer(Modifier.weight(1f))
            VoiceOrb(
                modifier = Modifier.size(220.dp).onGloballyPositioned { onOrbBounds(it.boundsInRoot()) }.graphicsLayer {
                    if (thrown) {
                        scaleX = 1f; scaleY = 1f; alpha = if (landing() >= 1f) 1f else 0f
                    } else {
                        val a = appear.value
                        scaleX = 0.35f + 0.65f * a; scaleY = scaleX; alpha = a.coerceIn(0f, 1f)
                    }
                }.clickable(
                    remember { MutableInteractionSource() }, indication = null,
                    enabled = state.phase == VoicePhase.ERROR || state.phase == VoicePhase.SPEAKING,
                ) {
                    // Tap the disc: retry after an error, or cut a reply short.
                    if (state.phase == VoicePhase.ERROR) vm.voice.start() else vm.voice.interrupt()
                },
                phase = state.phase,
                waiting = state.waiting,
                color = if (state.phase == VoicePhase.ERROR) c.danger else if (muted && state.phase == VoicePhase.LISTENING) c.textTertiary else accent,
                level = if (state.phase == VoicePhase.SPEAKING) state.outputLevel else if (muted) 0f else state.micLevel,
                ripple = { appear.value },
            )
            Spacer(Modifier.weight(1f))

            // Transcript
            Column(
                Modifier.fillMaxWidth().padding(horizontal = IrisSpace.XL).height(190.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (state.lastHeard.isNotBlank()) {
                    Text(
                        "“${state.lastHeard}”", style = IrisType.secondary, color = c.textSecondary,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(IrisDimens.space12))
                }
                val reply = state.reply.trim()
                if (reply.isNotEmpty()) {
                    // Full reply in a scrolling box that follows the end. The old "last 120 chars,
                    // 3 lines, centred" view re-wrapped every token, so the subtitle jumped around.
                    val scroll = rememberScrollState()
                    LaunchedEffect(reply.length) { scroll.animateScrollTo(scroll.maxValue) }
                    Box(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll)) {
                        Text(
                            reply,
                            style = IrisType.voiceReply,
                            color = c.text,
                            textAlign = if (reply.length <= 24) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (state.lastHeard.isBlank()) {
                    Text(
                        if (state.phase == VoicePhase.LISTENING && !muted) I18n.s(R.string.v311_vc_hint) else "",
                        style = IrisType.secondary, color = c.textTertiary, textAlign = TextAlign.Center,
                    )
                }
            }

            // Controls
            Row(
                Modifier.graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 60f }.fillMaxWidth().padding(top = IrisDimens.space20, bottom = IrisSpace.XL, start = IrisDimens.space24, end = IrisDimens.space24),
                horizontalArrangement = Arrangement.spacedBy(VoiceLayout.GAP_DP.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Top,
            ) {
                VoiceControl(if (muted) I18n.s(R.string.chat_6e1019) else I18n.s(R.string.chat_351cb1)) {
                    PressableIcon(
                        if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic, if (muted) I18n.s(R.string.chat_6e1019) else I18n.s(R.string.chat_351cb1),
                        size = VoiceLayout.BUTTON_DP.dp, iconSize = VoiceLayout.ICON_DP.dp,
                        background = if (muted) c.text else c.surfaceVariant,
                        tint = if (muted) c.chatBackground else c.text,
                    ) { muted = !muted; vm.voice.setMuted(muted) }
                }
                VoiceControl(I18n.s(R.string.chat_7c1e51)) {
                    PressableIcon(
                        Icons.Outlined.PanTool, I18n.s(R.string.chat_7c1e51), size = VoiceLayout.BUTTON_DP.dp, iconSize = VoiceLayout.ICON_DP.dp, background = c.surfaceVariant,
                        enabled = state.phase == VoicePhase.SPEAKING || state.phase == VoicePhase.THINKING,
                    ) { vm.voice.interrupt() }
                }
                VoiceControl(I18n.s(R.string.chat_12f1d7)) {
                    PressableIcon(
                        Icons.Outlined.Close, I18n.s(R.string.chat_137760), size = VoiceLayout.BUTTON_DP.dp, iconSize = VoiceLayout.ICON_DP.dp,
                        background = c.danger, tint = Color.White, haptic = true, onClick = onClose,
                    )
                }
            }
        }
    }
}

/** 3.1.1 语音页底栏：三个同尺寸圆钮，等宽标签列，居中等距。 */
object VoiceLayout {
    const val BUTTON_DP = 64
    const val ICON_DP = 24
    const val LABEL_DP = 76
    const val GAP_DP = 20
}

@Composable
private fun VoiceControl(label: String, content: @Composable () -> Unit) {
    Column(Modifier.width(VoiceLayout.LABEL_DP.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Spacer(Modifier.height(IrisDimens.space8))
        Text(label, style = IrisType.caption, color = Iris.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/**
 * A plain disc: one solid circle and one faint halo. It breathes slowly while listening, swells
 * with the voice level, and — while the answer is being prepared ([waiting]: thinking until the
 * first audio, or a gap between sentences) — clearly floats up and down while breathing.
 * With reduce-motion the disc stays still and only the halo widens to show the waiting state.
 */
@Composable
private fun VoiceOrb(phase: VoicePhase, waiting: Boolean, level: Float, color: Color, modifier: Modifier = Modifier, ripple: () -> Float = { 1f }) {
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "orb")
    val busy = phase == VoicePhase.RECOGNIZING || phase == VoicePhase.PREPARING
    // Read only inside the draw lambda: redraws every frame, never recomposes.
    val breath = if (reduce) null else t.animateFloat(
        0f, 1f,
        infiniteRepeatable(IrisMotion.linearLoop(if (busy) IrisMotion.ORB_BREATH_BUSY_MS else IrisMotion.ORB_BREATH_MS)),
        label = "breath",
    )
    val float = if (reduce) null else t.animateFloat(
        0f, 1f, infiniteRepeatable(IrisMotion.linearLoop(OrbMotion.FLOAT_PERIOD_MS)), label = "float",
    )
    // Eases the float in and out instead of snapping when waiting starts / audio resumes.
    val amount by animateFloatAsState(if (waiting && !reduce) 1f else 0f, motionSpec(IrisMotion.Gentle, reduce, 0.001f), label = "waitAmount")
    val waitHalo by animateFloatAsState(if (waiting) 1f else 0f, motionSpec(IrisMotion.FadeIn, reduce, 0.001f), label = "waitHalo")
    val energy = animateFloatAsState(
        when (phase) {
            VoicePhase.SPEAKING, VoicePhase.LISTENING -> if (level.isFinite()) (level * 10f).coerceIn(0f, 1f) else 0f
            else -> 0f
        },
        motionSpec(IrisMotion.Gentle, reduce, 0.001f), // 3.1.1: softer, no overshoot
        label = "energy",
    )
    val tint by animateColorAsState(color, IrisMotion.standard(), label = "orbColor")

    Canvas(modifier) {
        val b = (breath?.value ?: 0f).let { if (it.isFinite()) it else 0f }
        val f = (float?.value ?: 0f).let { if (it.isFinite()) it else 0f }
        val en = energy.value.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
        val wave = 0.5f - 0.5f * cos(b * 2f * PI.toFloat())
        val r0 = size.minDimension * 0.30f
        if (!r0.isFinite() || r0 < 1f) return@Canvas
        val pulse = if (busy) 0.035f * wave else 0.015f * wave
        val m = OrbMotion.at(f, amount)
        val r = r0 * (1f + pulse + m.scale + 0.12f * en)
        val center = Offset(size.width / 2f, size.height / 2f + m.dy * size.minDimension)
        // 3.1.1: two soft halos fading out + a lit disc (radial light from the upper left), no hard edge.
        val haloR = r * (1.22f + 0.12f * en + 0.10f * waitHalo)
        drawCircle(
            Brush.radialGradient(
                listOf(tint.copy(alpha = 0.16f + 0.10f * en + 0.06f * waitHalo), tint.copy(alpha = 0f)),
                center = center, radius = haloR * 1.25f,
            ),
            radius = haloR * 1.25f, center = center,
        )
        drawCircle(tint.copy(alpha = 0.10f + 0.06f * en), radius = r * (1.08f + 0.06f * en + 0.04f * wave), center = center)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.28f).compositeOver(tint), tint, tint.copy(alpha = 0.92f)),
                center = Offset(center.x - r * 0.35f, center.y - r * 0.4f), radius = r * 1.6f,
            ),
            radius = r, center = center,
        )
        // 3.0 进入波纹：一圈细环从圆边散开淡出（只在进入时，ripple 到 1 后不画）。
        val rp = ripple()
        if (rp < 1f) drawCircle(
            tint.copy(alpha = 0.45f * (1f - rp)), radius = r * (1f + 0.9f * rp), center = center,
            style = Stroke(width = 3.dp.toPx() * (1f - rp) + 0.5f),
        )
    }
}

/** 3.0 免提 / 按住说话 两段切换（Pill 样式）。 */
@Composable
private fun VoiceModeSwitch(ptt: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = Iris.colors
    Row(modifier.background(c.surfaceVariant.copy(alpha = 0.7f), IrisRadius.pillShape).padding(IrisDimens.space4)) {
        for ((on, label) in listOf(false to I18n.s(R.string.v30_mode_free), true to I18n.s(R.string.v30_mode_ptt))) {
            val sel = on == ptt
            val bg by animateColorAsState(if (sel) c.surface else Color.Transparent, IrisMotion.standard(), label = "modeBg")
            Box(
                Modifier.background(bg, IrisRadius.pillShape)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { if (!sel) onChange(on) }
                    .padding(horizontal = IrisSpace.M, vertical = IrisDimens.space8),
            ) { Text(label, style = IrisType.labelSmall, color = if (sel) c.text else c.textSecondary) }
        }
    }
}

/** 3.2.0 对话条样式的尺寸（栅格：4/8/12/16/24/32/40）。纯值，单测用。 */
object VoiceBarLayout {
    const val ORB_DP = 40
    const val BUTTON_DP = 40
    const val ICON_DP = 20
    const val GAP_DP = 8
    const val PAD_DP = 12
}

/**
 * 3.2.0 对话条式语音聊天：聊天记录留在屏幕上（语音的每一轮照常写进对话），底部一条语音条代替输入框：
 * 小光球 + 状态 / 听到的话，右边 静音、打断、挂断。点光球 = 出错重试 / 打断回答。
 */
@Composable
private fun VoiceBar(
    state: VoiceUiState,
    muted: Boolean,
    phaseColor: Color,
    phaseText: String,
    accent: Color,
    onMute: () -> Unit,
    onInterrupt: () -> Unit,
    onOrb: () -> Unit,
    onClose: () -> Unit,
) {
    val c = Iris.colors
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = IrisDimens.screenMargin, vertical = IrisDimens.space8)
                .fillMaxWidth()
                .clip(IrisRadius.composerShape)
                .background(c.surface)
                .border(1.dp, c.outline.copy(alpha = 0.55f), IrisRadius.composerShape)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .padding(VoiceBarLayout.PAD_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VoiceBarLayout.GAP_DP.dp),
        ) {
            VoiceOrb(
                modifier = Modifier.size(VoiceBarLayout.ORB_DP.dp).clickable(
                    remember { MutableInteractionSource() }, indication = null,
                    enabled = state.phase == VoicePhase.ERROR || state.phase == VoicePhase.SPEAKING,
                    onClick = onOrb,
                ),
                phase = state.phase,
                waiting = state.waiting,
                color = if (state.phase == VoicePhase.ERROR) c.danger else if (muted && state.phase == VoicePhase.LISTENING) c.textTertiary else accent,
                level = if (state.phase == VoicePhase.SPEAKING) state.outputLevel else if (muted) 0f else state.micLevel,
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dot by animateColorAsState(phaseColor, IrisMotion.standard(), label = "barDot")
                    StatusDot(dot, active = state.phase != VoicePhase.PREPARING && !muted)
                    Spacer(Modifier.size(IrisDimens.space8))
                    Text(phaseText, style = IrisType.labelSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val sub = when {
                    state.phase == VoicePhase.ERROR && !state.error.isNullOrBlank() -> state.error.orEmpty()
                    state.lastHeard.isNotBlank() -> "“${state.lastHeard}”"
                    else -> ""
                }
                if (sub.isNotEmpty()) Text(
                    sub, style = IrisType.caption,
                    color = if (state.phase == VoicePhase.ERROR) c.danger else c.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            PressableIcon(
                if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic, if (muted) I18n.s(R.string.chat_6e1019) else I18n.s(R.string.chat_351cb1),
                size = VoiceBarLayout.BUTTON_DP.dp, iconSize = VoiceBarLayout.ICON_DP.dp,
                background = if (muted) c.text else c.surfaceVariant,
                tint = if (muted) c.chatBackground else c.text,
                onClick = onMute,
            )
            PressableIcon(
                Icons.Outlined.PanTool, I18n.s(R.string.chat_7c1e51), size = VoiceBarLayout.BUTTON_DP.dp, iconSize = VoiceBarLayout.ICON_DP.dp,
                background = c.surfaceVariant,
                enabled = state.phase == VoicePhase.SPEAKING || state.phase == VoicePhase.THINKING,
                onClick = onInterrupt,
            )
            PressableIcon(
                Icons.Outlined.Close, I18n.s(R.string.chat_137760), size = VoiceBarLayout.BUTTON_DP.dp, iconSize = VoiceBarLayout.ICON_DP.dp,
                background = c.danger, tint = Color.White, haptic = true, onClick = onClose,
            )
        }
    }
}
