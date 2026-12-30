package com.iris.localai.ui.chat


import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.tools.RecallTool
import com.iris.localai.context.Compactor
import com.iris.localai.context.ContextAssembly
import com.iris.localai.data.AttachmentKind
import com.iris.localai.data.ContextStrategy
import com.iris.localai.data.MessageVersions
import com.iris.localai.data.TurnRefs
import com.iris.localai.engine.BackendCapabilities
import com.iris.localai.engine.LengthRule
import com.iris.localai.engine.ThinkLevel
import com.iris.localai.engine.ThinkSwitch
import com.iris.localai.knowledge.KbChat
import com.iris.localai.service.GenerationMonitor
import com.iris.localai.service.GenerationService
import com.iris.localai.util.ContextPlan
import com.iris.localai.util.ContextPlanner
import com.iris.localai.util.ContextRequest
import com.iris.localai.util.TokenEstimator
import com.iris.localai.util.VisionPrompt
import com.iris.localai.util.io.Attachments
import com.iris.localai.util.streaming.ReplyTimer
import com.iris.localai.util.streaming.StopTokenFilter
import com.iris.localai.util.thinking.ThinkOnlyPolicy
import com.iris.localai.util.thinking.ThinkingBudget
import com.iris.localai.util.title.TitleGen
import com.iris.localai.voice.VoiceRouting
import com.iris.localai.voice.VoiceStyle
import com.iris.localai.data.plusPass
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iris.localai.IrisApp
import com.iris.localai.memory.kindFor
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.Conversation
import com.iris.localai.data.LocalModel
import com.iris.localai.data.Role
import com.iris.localai.engine.EngineState
import com.iris.localai.engine.GenEvent
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.Requester
import com.iris.localai.engine.StopReason
import com.iris.localai.util.thinking.StreamingThinkSplitter
import com.iris.localai.util.thinking.ThinkParser
import com.iris.localai.util.streaming.StopPolicy
import com.iris.localai.voice.Dictation
import com.iris.localai.voice.PcmPlayer
import com.iris.localai.voice.VoiceChatBridge
import com.iris.localai.voice.VoiceController
import com.iris.localai.util.streaming.SentenceSplitter
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.iris.localai.ui.chat.ChatViewModel.Companion.FRAME_MS
import com.iris.localai.ui.chat.ChatViewModel.Companion.GEN_TAG
import com.iris.localai.ui.chat.ChatViewModel.Companion.RELOADING_STATUS
import com.iris.localai.ui.chat.ChatViewModel.Companion.LOADING_STATUS
import com.iris.localai.ui.chat.ChatViewModel.Companion.LOAD_FAILED
import com.iris.localai.ui.chat.ChatViewModel.Companion.STALL_ERROR
import com.iris.localai.ui.chat.ChatViewModel.Companion.PERSIST_MS

// split out of ChatViewModel.kt unchanged (extensions on ChatViewModel) — reply pipeline: start / run a reply, its plan, summaries, the watchdog, titles, images.

/**
 * the pictures of the newest user message go to the engine with that message, when the
 * model can see. Older pictures stay as a short text note.
 */
internal suspend fun ChatViewModel.withImages(messages: List<PromptMessage>): List<PromptMessage> {
    val ready = c.engine.state.value as? EngineState.Ready ?: return messages
    val vision = ready.details.supportsVision == true
    val hear = ready.details.supportsAudio == true
    if (!vision && !hear) return messages
    val lastUser = conversation.value.messages.lastOrNull { it.role == Role.USER } ?: return messages
    val originals = if (vision) lastUser.attachments.filter { it.kind == AttachmentKind.IMAGE }.map { it.path } else emptyList()
    // 3.6.3：音频附件转成 16 kHz WAV 交给听得见的模型
    // 3.6.4：视频画面抽帧（看得见时）
    val videos = lastUser.attachments.filter { it.kind == AttachmentKind.VIDEO }
    val frames = if (vision && videos.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val fs = VisionPrompt.maxSide(ready.details.visionMaxSide, c.settings.current.visionSide)
        val ctx = ready.details.contextLength.takeIf { it > 0 } ?: c.engine.effective(ready.model).contextLength
        videos.zip(VideoInput.budgets(videos.size, VideoInput.framesFor(ctx))).flatMap { (a, budget) -> videoFrames(a.path, budget, fs) }
    } else emptyList()
    var cut = false
    val sounds = if (hear) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        lastUser.attachments.filter { it.kind == AttachmentKind.AUDIO || it.kind == AttachmentKind.VIDEO }.mapNotNull { a ->
            runCatching {
                val out = java.io.File(AudioInput.hearPath(a.path))
                val cutMark = java.io.File(out.path + ".cut")
                if (!out.exists()) {
                    val pcm = com.iris.localai.voice.AudioFileDecoder.decode(getApplication(), android.net.Uri.fromFile(java.io.File(a.path)), maxSec = AudioInput.MAX_HEAR_SEC, targetRate = AudioInput.RATE)
                    // 3.6.4：先写 .tmp 再改名，写到一半被杀不会留下坏文件
                    val tmp = java.io.File(out.path + ".tmp")
                    tmp.writeBytes(AudioInput.wav(com.iris.localai.voice.CloneAudio.resample(pcm.samples, pcm.sampleRate, AudioInput.RATE)))
                    if (pcm.truncated) cutMark.writeText("1") else cutMark.delete()
                    tmp.renameTo(out)
                }
                if (cutMark.exists()) cut = true
                out.path
            }.onFailure { android.util.Log.w(GEN_TAG, "audio ${a.name}: ${it.message}") }.getOrNull()
        }
    } else emptyList()
    if (originals.isEmpty() && frames.isEmpty() && sounds.isEmpty()) return messages
    // hand the model a scaled copy (2.1.1: per engine; 2.1.7: 「识图清晰度」 384/512/1024, MNN capped at 512).
    val side = VisionPrompt.maxSide(ready.details.visionMaxSide, c.settings.current.visionSide)
    // 3.3.6（3030603）：外部模型给原图路径，RemoteEngine 自己缩到长边 1568 + JPEG 85（不受「识图清晰度」限制）。
    val imgs = (if (ready.model.isRemote) originals else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        originals.map { Attachments.visionCopy(it, side) }
    }) + frames
    // 3.6.4：只听不看的模型不能被告知「有画面」
    val text = TurnRefs.userText(lastUser.content, Attachments.promptBlock(lastUser.attachments, vision), lastUser.refs)
    val i = VisionPrompt.targetIndex(messages, text)
    if (i < 0) {
        android.util.Log.w(GEN_TAG, "withImages: newest user message not found in the prompt → ${imgs.size} picture(s) not sent")
        return messages
    }
    if (cut) notice.value = I18n.s(R.string.b364_audio_cut, (AudioInput.MAX_HEAR_SEC / 60).toInt())
    return messages.toMutableList().also { it[i] = it[i].copy(images = imgs + sounds, content = it[i].content + if (cut) AudioInput.cutNote(AudioInput.MAX_HEAR_SEC) else "") }
}

/** 3.6.4：按时间均匀抽 [budget] 帧存成 JPEG（长边不超过识图清晰度上限）；已抽过就直接用。 */
internal fun videoFrames(path: String, budget: Int, side: Int = Attachments.VISION_MAX_SIDE): List<String> {
    if (budget <= 0) return emptyList()
    val r = android.media.MediaMetadataRetriever()
    return try {
        r.setDataSource(path)
        val dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val n = VideoInput.frameCount(dur, budget)
        (0 until n).mapNotNull { i ->
            val out = java.io.File(VideoInput.framePath(path, i, side))
            if (out.exists() && out.length() > 0) return@mapNotNull out.path
            val t = VideoInput.frameTimeUs(dur, i, n)
            val bmp = r.getScaledFrameAtTime(t, android.media.MediaMetadataRetriever.OPTION_CLOSEST, side, side)
                ?: r.getFrameAtTime(t, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { big ->
                    // 兜底帧是原尺寸（4K 就 3840 宽），先缩到 side 再存
                    val k = side.toFloat() / maxOf(big.width, big.height)
                    if (k >= 1f) big else android.graphics.Bitmap.createScaledBitmap(big, (big.width * k).toInt().coerceAtLeast(1), (big.height * k).toInt().coerceAtLeast(1), true).also { big.recycle() }
                } ?: return@mapNotNull null
            val tmp = java.io.File(out.path + ".tmp")
            tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            bmp.recycle()
            tmp.renameTo(out)
            out.path
        }
    } catch (t: Throwable) {
        android.util.Log.w(GEN_TAG, "video frames ${java.io.File(path).name}: ${t.message}")
        emptyList()
    } finally { runCatching { r.release() } }
}

/**
 * 「一发送就卡住」: the reply [job] showed no sign of life past the watchdog's limit. The
 * bubble says so, the engine and the job are cancelled and the screen is free again; a job that
 * does not end within [ReplyWatchdog.DETACH_WAIT_MS] is detached (busy cleared anyway).
 */
internal suspend fun ChatViewModel.onReplyStalled(job: Job, verdict: ReplyWatchdog.Verdict, replyId: String?) {
    android.util.Log.w(GEN_TAG, "watchdog: ${verdict.phase} silent ${verdict.idleMs}ms → stopping the reply (${verdict.message})")
    if (replyId != null) {
        stalledIds.add(replyId)
        // 2.7.6 r2：已流出的正文只在 _stream 里（下面会清掉），先写回消息，免得卡住被停后正文消失（与 2.7.4 智能体 carry 同理）。
        val shown = _stream.value?.takeIf { it.id == replyId }?.text
        conversation.update { conv ->
            conv.copy(messages = conv.messages.map { if (it.id == replyId) it.copy(content = StallKeep.content(it.content, shown), error = STALL_ERROR) else it })
        }
        persist()
    } else notice.value = STALL_ERROR
    stopAsked = true
    warmJob?.cancel()
    c.engine.cancel(engineOwner)
    job.cancel()
    if (replyId != null && streamingId.value == replyId) streamingId.value = null
    if (replyId != null && _stream.value?.id == replyId) _stream.value = null
    _replyStatus.value = null
    awaitingEngine = false
    act(null)
    val ended = kotlinx.coroutines.withTimeoutOrNull(ReplyWatchdog.DETACH_WAIT_MS) { job.join() } != null
    if (!ended && genJob === job) {
        android.util.Log.w(GEN_TAG, "watchdog: reply did not end ${ReplyWatchdog.DETACH_WAIT_MS}ms after cancel → detached")
        genJob = null
        agentRunning = false
        if (replyWatchdog != null) replyWatchdog = null
        adoptViewing()
        drainQueue()
    }
}

/** after the first reply the loaded model writes a short title (first user line stays otherwise). */
internal suspend fun ChatViewModel.autoTitle() {
    val conv = conversation.value
    val users = conv.messages.filter { it.role == Role.USER }
    val answer = conv.messages.lastOrNull { it.role == Role.ASSISTANT && it.error == null && it.content.isNotBlank() }
    if (!TitleGen.due(users.size, answer != null, conv.titled)) return
    // 4.0.0 Beta8：无痕对话不起标题（不进历史，也不为它多发一次请求，外部模型时尤其如此）
    if (IncognitoRule.blocksSave(conv.id, incognitoId.value)) return
    if (c.engine.state.value !is EngineState.Ready || viewingOther()) return
    conversation.update { it.copy(titled = true) }
    val out = StringBuilder()
    val ok = runCatching {
        kotlinx.coroutines.withTimeoutOrNull(20_000) {
            c.engine.generate(
                TitleGen.messages(users.first().content, ThinkParser.parse(answer!!.content).answer),
                c.engine.samplingFor(disableThinking = true).copy(temperature = 0.2f, maxNewTokens = TitleGen.MAX_TOKENS, contextShift = false),
                Requester.CHAT, engineOwner,
            ).collect { ev -> if (ev is GenEvent.Piece) out.append(ev.text) }
            true
        } == true
    }.getOrDefault(false)
    val title = if (ok) TitleGen.clean(ThinkParser.parse(out.toString()).answer) else null
    if (conversation.value.id == conv.id) {
        if (title != null) conversation.update { it.copy(title = title) }
        persist()
    } else if (title != null) runCatching { c.conversations.rename(conv.id, title) }
}

/** Fits [conv] into the loaded model's window with the conversation's (or global) strategy. */
internal fun ChatViewModel.planFor(conv: Conversation, ready: EngineState.Ready?, voice: Boolean, thinkingBudget: Int = 0, agent: Boolean = false, maxNewOverride: Int? = null): ContextPlan {
    val s = c.settings.current
    val eff = c.engine.effective(ready?.model).let { e -> if (maxNewOverride != null) e.copy(maxNewTokens = maxNewOverride) else e }
    // in a voice call the instruction is appended to the system prompt at send time
    // (VoiceStyle.withVoiceSystem), so the history stays as stored and the KV prefix holds.
    val baseSystem = withLang(cardSystem(conv, eff.systemPrompt, ready).trim())
    // 智能体 history carries earlier tool steps (rolled up); a compaction summary replaces
    // the folded messages; the frozen long-term memory joins the system prompt.
    val active = ContextAssembly.active(conv.messages, conv.contextStartAfterId, withTools = agent, vision = ready?.details?.supportsVision == true)
    val compaction = Compactor.applicable(conv.compaction, active)
    val memory = ContextAssembly.memoryBlock(conv, memoryInjectFor(agent && !voice), contextTokensFor(ready), c.agent.memorySettings.current.epoch)
    val system = ContextAssembly.system(baseSystem, memory)
    // every message keeps the knowledge block it was answered with, so the history the
    // engine sees next turn is the one it already holds (KV-cache reuse).
    val msgs = ContextAssembly.forPlanner(active, compaction, withTools = agent)
        // plus each message's 【相关记忆】 (memory FACTs), both modes.
        .let { m -> KbChat.attachAll(m, if (agent || !s.knowledgeInChat) memOnly(conv) else turnBlocks(conv, ready?.details?.contextLength?.takeIf { it > 0 } ?: eff.contextLength)) }
    return ContextPlanner.plan(
        ContextRequest(
            system = system,
            messages = msgs,
            // the compaction summary leads the history (system prompt stays cacheable).
            // 智能体 with recall → the summary says the folded originals can be searched.
            lead = ContextAssembly.lead(compaction), // Beta6 第5包：recall 已退入旧工具表、不再给模型，压缩摘要后不再叫模型用 recall
            strategy = ContextStrategy.of(conv.contextStrategy ?: s.contextStrategy),
            contextTokens = ready?.details?.contextLength?.takeIf { it > 0 } ?: eff.contextLength,
            // room for the reasoning budget too (the planner caps the reserve at half the window).
            maxNewTokens = eff.maxNewTokens + thinkingBudget.coerceAtLeast(0),
            keepTurns = s.contextKeepTurns,
            summary = conv.summary,
            summaryUpToId = conv.summaryUpToId,
            summaryTriggerPercent = s.summaryTriggerPercent,
            // Already applied by ContextAssembly.active (1.10.0).
            startAfterId = null,
            engineCanShift = BackendCapabilities.contextShiftUnsupported(ready?.model?.format) == null,
        ),
    )
}

/**
 * 自动摘要: folds [plan.toSummarize] (plus any older summary) into one paragraph with the loaded
 * model and stores it on the conversation. Returns false when it failed (the reply then goes
 * ahead with plain token-budget trimming).
 */
internal suspend fun ChatViewModel.summarize(plan: ContextPlan): Boolean {
    if (plan.toSummarize.isEmpty()) return true
    summarizing.value = true
    act(I18n.s(R.string.chat_42e4d5))
    try {
        val conv = conversation.value
        val cfg = c.engine.effective().let { it.copy(temperature = 0.3f, maxNewTokens = 512, repeatPenalty = 1.05f) }
        val out = StringBuilder()
        var ok = true
        val summaryPrompt = ContextPlanner.summaryPrompt(conv.summary, plan.toSummarize)
        replyWatchdog?.prompt(summaryPrompt.sumOf { TokenEstimator.message(it.content) })
        c.engine.generate(
            summaryPrompt,
            c.engine.samplingFor(disableThinking = true, cfg = cfg),
            Requester.CHAT,
            engineOwner,
        ).collect { ev ->
            when (ev) {
                is GenEvent.Piece -> { replyWatchdog?.touch(); out.append(ev.text) }
                is GenEvent.Done -> if (ev.reason == StopReason.ERROR || ev.reason == StopReason.CANCELLED) ok = false
            }
        }
        val text = ThinkParser.parse(out.toString()).answer.trim()
        if (!ok || text.isBlank()) return false
        conversation.update { it.copy(summary = text, summaryUpToId = plan.toSummarize.last().id) }
        persist()
        return true
    } finally {
        summarizing.value = false
    }
}

/**
 * Streams a reply into the conversation. UI updates are coalesced to ~30 fps: re-laying out
 * Markdown for every single token is the biggest avoidable battery cost of a chat app.
 */
internal fun ChatViewModel.startReply(requester: Requester, onAnswerDelta: ((String) -> Unit)? = null): Job {
    stopAsked = false
    // 2.0.x: regenerate — the new bubble carries the previous reply's versions.
    val base = nextReplyBase.also { nextReplyBase = null }
    // 4.0.0 Beta2 长任务：接着写进原来那条消息，不新建气泡。
    val cont = continueBubble.also { continueBubble = null }
    // a reply that shows no sign of life is ended with a reason (ReplyWatchdog).
    val watchdog = ReplyWatchdog()
    replyWatchdog = watchdog
    val bubbleId = java.util.concurrent.atomic.AtomicReference<String?>(null)
    val st0 = c.engine.state.value
    val modelPending = st0 !is EngineState.Ready
    if (modelPending) watchdog.waitingForModel()
    // no model ready (loading, or loaded on demand): the bubble shows right away with
    // 「正在加载模型…」 so 停止 is there. Nothing to load at all keeps the old notice path.
    val showLoading = modelPending && (st0 is EngineState.Loading || c.engine.readyModel != null || c.engine.defaultModel() != null)
    val job = viewModelScope.launch {
        // the reply bubble exists as soon as there is something to show: right away when a
        // tier reload makes the request wait (with 「正在重载模型…」), otherwise once the model is ready.
        var bubble: ChatMessage? = null
        fun bubble(): ChatMessage = bubble ?: cont?.also { r ->
            bubble = r
            streamingId.value = r.id
            bubbleId.set(r.id)
        } ?: ChatMessage(
            role = Role.ASSISTANT, content = "",
            modelName = c.engine.readyModel?.displayName ?: (c.engine.state.value as? EngineState.Loading)?.model?.displayName,
        ).let { fresh -> if (base != null) MessageVersions.asNewVersionOf(base, fresh) else fresh }.also { r ->
            bubble = r
            conversation.update { it.copy(messages = it.messages + r) }
            streamingId.value = r.id
            bubbleId.set(r.id)
        }
        awaitingEngine = true
        var started = false
        try {
            if (showLoading) { bubble(); _replyStatus.value = LOADING_STATUS }
            // One registered request from here to the end of the reply: a tier reload cannot slip
            // in between ensureLoaded and generate any more; one that is running is waited for.
            c.engine.request(onWaiting = { waiting ->
                if (waiting) { bubble(); watchdog.waitingForModel(); _replyStatus.value = RELOADING_STATUS } else _replyStatus.value = null
            }) {
                val loaded = c.engine.ensureLoaded(modeDefault = com.iris.localai.data.DefaultModels.fileFor(c.agent.settings.current.agentMode, c.settings.current))
                if (_replyStatus.value == LOADING_STATUS) _replyStatus.value = null
                if (!loaded) {
                    val failed = (c.engine.state.value as? EngineState.Failed)?.message
                    val b = bubble
                    if (b != null) {
                        // The user saw a bubble waiting: end it with the reason instead of leaving it.
                        conversation.update { conv ->
                            conv.copy(messages = conv.messages.map {
                                if (it.id != b.id) it
                                else if (modelPending) it.copy(error = failed?.let { m -> I18n.s(R.string.chat_b9fef6, LOAD_FAILED, m) } ?: LOAD_FAILED)
                                else it.copy(error = failed?.let { m -> I18n.s(R.string.chat_615c32, m) } ?: I18n.s(R.string.chat_5d0468))
                            })
                        }
                        if (streamingId.value == b.id) streamingId.value = null
                        persist()
                    } else {
                        notice.value = failed?.let { I18n.s(R.string.chat_fedfea, it) } ?: I18n.s(R.string.chat_1ae88d)
                    }
                    return@request
                }
                started = true
                watchdog.prompt()
                // 智能体 mode. 2.1.7: voice uses tools too — 智能体 on, or a spoken task (VoiceRouting).
                val agentOn = c.agent.settings.current.agentMode
                // r5：手机指令的临时工具只用这一轮（取走即清空）。
                // 4000043：联网开关在这里按当前状态重算（和 agentOn 一样），重新生成 / 改了再发也带上或去掉联网
                val oneShot = TurnAgent.replyTools(requester == Requester.CHAT, turnTools, agentOn,
                    c.settings.current.chatWebSearch, webUsable())
                turnTools = null
                val viaAgent = when (requester) {
                    // 「帮我打开设置把亮度调最高」 in 对话 mode runs once through the 智能体 (`screen`).
                    Requester.CHAT -> TurnAgent.viaAgent(agentOn, oneShot == null && guiTurn(conversation.value.messages.lastOrNull { it.role == Role.USER }?.content.orEmpty()), oneShot)
                    Requester.VOICE -> VoiceRouting.useAgent(
                        conversation.value.messages.lastOrNull { it.role == Role.USER }?.content.orEmpty(), agentOn)
                    else -> false
                }
                if (viaAgent && cont == null) runAgentReply(bubble(), voiceOut = if (requester == Requester.VOICE) (onAnswerDelta ?: {}) else null, only = oneShot)
                else runReply(requester, bubble(), onAnswerDelta)
            }
        } finally {
            awaitingEngine = false
            _replyStatus.value = null
            act(null)
            // Cancelled while waiting for the model: drop the empty bubble instead of leaving it.
            val b = bubble
            if (!started && b != null && streamingId.value == b.id) {
                // 2.0.x: a regenerated reply that never started gives the previous version back.
                conversation.update { conv ->
                    conv.copy(messages = conv.messages.mapNotNull {
                        if (it.id == b.id && it.content.isEmpty() && it.error == null) MessageVersions.dropActive(it) else it
                    })
                }
                streamingId.value = null
                persist()
            }
            // 2.0.x: no bubble at all (model failed to load / cancelled early): the old reply goes back.
            if (b == null && base != null && conversation.value.messages.none { it.id == base.id }) {
                conversation.update { conv -> conv.copy(messages = conv.messages + base) }
                persist()
            }
        }
    }
    genJob = job
    job.invokeOnCompletion {
        if (replyWatchdog === watchdog) replyWatchdog = null
        viewModelScope.launch {
            if (genJob === job || genJob?.isActive != true) adoptViewing()
            // answer what was queued while this reply ran.
            if (genJob === job) drainQueue()
            if (genJob?.isActive != true) autoTitle()
        }
    }
    // watch the reply until it ends; load progress counts as a sign of life.
    viewModelScope.launch {
        val loadTouch = launch { c.engine.state.collect { if (it is EngineState.Loading) watchdog.touch() } }
        val verdict = try { watchdog.watch(job) } finally { loadTouch.cancel() }
        if (verdict != null) onReplyStalled(job, verdict, bubbleId.get())
    }
    return job
}

/**
 * Streams a reply into [reply] (already in the conversation and marked streaming). UI updates
 * are coalesced to ~30 fps: re-laying out Markdown for every single token is the biggest
 * avoidable battery cost of a chat app.
 */
internal suspend fun ChatViewModel.runReply(requester: Requester, reply: ChatMessage, onAnswerDelta0: ((String) -> Unit)?) {
        ensureTranscripts() // 3.6.4：听不见的模型，生成前把音视频转成文字
        val s = c.settings.current
        // 3.7.5（GitHub #29）：文字对话自动朗读 = 边生成边读（以前是整条生成完才开始读）。
        val live = if (requester == Requester.CHAT && s.autoSpeak) startLiveSpeak(reply.id) else null
        val onAnswerDelta: ((String) -> Unit)? = if (live == null) onAnswerDelta0 else { d -> onAnswerDelta0?.invoke(d); live.push(d) }
        val details = (c.engine.state.value as? EngineState.Ready)?.details
        val disableThinking = requester == Requester.VOICE || !c.engine.effective().thinking
        streamingId.value = reply.id

        val raw = StringBuilder()
        // 4.0.0 Beta2 长任务：接着写——已写的内容留着，后面只追加正文。
        val continuing = continuingId == reply.id && reply.content.isNotBlank()
        if (continuingId == reply.id) continuingId = null
        // Real timing of this reply, whatever the engine: first output → end (also when stopped).
        val timer = ReplyTimer().also { liveTimer = it }
        val splitter = StreamingThinkSplitter(startInThinking = details?.thinkingPrefilled == true && !disableThinking)
        val prefix = if (details?.thinkingPrefilled == true && !disableThinking && !continuing) "<think>" else ""
        if (continuing) raw.append(com.iris.localai.engine.resources.LongTask.closeThinking(reply.content))
        val carriedAnswer = if (continuing) ThinkParser.parse(raw.toString(), expectThinking = false).answer.trim() else ""
        val stopFilter = StopTokenFilter()
        var stopRequested = false
        var lastPublish = 0L
        var thinkStart = 0L
        var thinkMs = 0L
        var result: GenEvent.Done? = null
        /** shown under a reply that has reasoning but no answer (never silent). */
        var thinkOnlyNote: String? = null

        val background = requester == Requester.CHAT && s.backgroundGeneration
        val convId = conversation.value.id
        if (background) {
            GenerationMonitor.begin(convId, conversation.value.title, stop = { stop() })
            GenerationService.start(getApplication())
        }
        var lastPersist = System.currentTimeMillis()

        fun publish(done: Boolean) {
            // 思考关：模型仍写出的推理（强制思考的模板）不显示、不存。
            val text = (prefix + raw.toString()).let { if (disableThinking) ThinkSwitch.hideThinking(it) else it }
            if (!done) {
                _stream.value = StreamingText(reply.id, text)
                if (background) GenerationMonitor.progress(timer.chars)
                // Saved every few seconds, so a reply survives the process being killed in the
                // background (it reloads as an interrupted reply with the text written so far).
                val now = System.currentTimeMillis()
                if (now - lastPersist >= PERSIST_MS) {
                    lastPersist = now
                    val snap = conversation.value.let { conv ->
                        conv.copy(messages = conv.messages.map { if (it.id == reply.id) it.copy(content = text, interrupted = true) else it })
                    }
                    save(snap)
                }
                return
            }
            conversation.update { conv ->
                conv.copy(messages = conv.messages.map {
                    if (it.id != reply.id) it
                    else it.copy(
                        // a spoken reply loses its boilerplate opener / closer in the bubble too.
                        content = if (requester == Requester.VOICE && !text.contains("<think")) VoiceStyle.polish(text) else text.trim(),
                        thinkingMs = if (continuing) it.thinkingMs else if (disableThinking) 0L else thinkMs,
                        stats = result?.stats,
                        outputChars = timer.chars,
                        outputMs = if (done) timer.outputMs() else 0L,
                        totalMs = if (done) timer.totalMs() else 0L,
                        interrupted = result?.reason == StopReason.CANCELLED,
                        error = thinkOnlyNote ?: result?.takeIf { f -> f.reason == StopReason.ERROR || f.reason == StopReason.CONTEXT_FULL }?.error
                            ?.takeIf { raw.isBlank() }
                            ?: it.error.takeIf { _ -> reply.id in stalledIds },
                    )
                })
            }
            _stream.value = null
        }

        val ready = c.engine.state.value as? EngineState.Ready
        // planned (and summarised) inside the try below. Before, a stop during 自动摘要
        // threw out of here past the finally: the reply stayed "streaming" for good (no more
        // sends possible) and the background-generation service + wakelock never stopped.
        var plan: ContextPlan? = null
        // reasoning budget on top of the answer's limit (0 = shared limit, ≤ 1.7.7).
        val eff0 = c.engine.effective()
        val budget = if (!disableThinking && details?.supportsThinking == true) ThinkLevel.budget(s.thinkLevel, s.thinkingBudget, details.thinkEffort)
 else 0
        var thinkBudgetHit = false

        /**
         * One engine call into this reply. [answerOnly] (the 1.7.7 continuation): reasoning the
         * model may still produce goes nowhere, only answer text is appended.
         */
        suspend fun pass(noThinking: Boolean, answerOnly: Boolean) {
            val passSplitter = if (answerOnly) StreamingThinkSplitter(startInThinking = details?.thinkingPrefilled == true && !noThinking) else splitter
            val passStop = if (answerOnly) StopTokenFilter() else stopFilter
            var passStopRequested = false
            // only the first pass (reasoning on) is metered; the continuation has thinking off.
            val meter = if (!answerOnly && !noThinking && budget > 0)
                ThinkingBudget(budget, eff0.maxNewTokens, details?.thinkingPrefilled == true) else null
            var meterStop: ThinkingBudget.Verdict? = null
            fun accept(clean: String) {
                if (clean.isEmpty() || stopAsked) return
                passSplitter.push(clean).forEach { p ->
                    act(if (p.thinking) I18n.s(R.string.chat_dc269a) else I18n.s(R.string.chat_2ee53b))
                    if (p.thinking) {
                        if (!answerOnly) { raw.append(p.text); if (thinkStart == 0L) thinkStart = System.currentTimeMillis() }
                    } else {
                        if (thinkStart != 0L && thinkMs == 0L) thinkMs = System.currentTimeMillis() - thinkStart
                        raw.append(p.text)
                        onAnswerDelta?.invoke(p.text)
                    }
                }
            }
            val p0 = plan!!
            // 接着写：把已写的正文当作助手的话，再加一句「接着写」（只给模型看）。
            val p = if (continuing && carriedAnswer.isNotEmpty()) p0.copy(messages = p0.messages.dropLastWhile { it.role == PromptMessage.ASSISTANT } +
                PromptMessage(PromptMessage.ASSISTANT, carriedAnswer) + PromptMessage(PromptMessage.USER, com.iris.localai.engine.resources.LongTask.CONTINUE_PROMPT))
                else if (continuing) p0.copy(messages = p0.messages.dropLastWhile { it.role == PromptMessage.ASSISTANT }) else p0
            val sampling = c.engine.samplingFor(noThinking, contextShift = p.contextShift, keepTokens = p.keepTokens)
            promptLog.record(reply.id, if (requester == Requester.VOICE) VoiceStyle.withVoiceSystem(p.messages) else p.messages)
            replyWatchdog?.prompt(p.estimatedTokens)
            act(if (answerOnly) I18n.s(R.string.chat_dd9f3c) else if (p.messages.lastOrNull { it.role == PromptMessage.USER }?.let { pickImages(it) } == true) I18n.s(R.string.chat_5ab804) else I18n.s(R.string.chat_8a3813))
            c.engine.generate(
                withImages(cardTurn(conversation.value, if (requester == Requester.VOICE) VoiceStyle.withVoiceSystem(p.messages) else p.messages)),
                if (meter != null) sampling.copy(maxNewTokens = meter.engineLimit()) else sampling,
                requester,
                engineOwner,
            ).collect { ev ->
                when (ev) {
                    is GenEvent.Piece -> {
                        GenerationMonitor.tick()
                        replyWatchdog?.output()
                        if (meter != null && meterStop == null) {
                            val v = meter.onPiece(ev.text)
                            if (v != ThinkingBudget.Verdict.NONE) {
                                meterStop = v
                                android.util.Log.i(GEN_TAG, "budget: $v (thinking≈${meter.thinkingPieces}/${meter.budget}, answer≈${meter.answerPieces}/${meter.answerLimit}) → stopping this pass")
                                c.engine.cancel(engineOwner)
                            }
                        }
                        val clean = passStop.push(ev.text)
                        if (passStop.stopped && !passStopRequested) { passStopRequested = true; c.engine.cancel(engineOwner) }
                        // text arriving after 停止 is dropped here too.
                        if (clean.isEmpty() || stopAsked) return@collect
                        timer.onText(clean)
                        if (answerOnly) accept(clean) else {
                            // The stored text keeps the tags exactly as streamed (ThinkParser reads them).
                            raw.append(clean)
                            passSplitter.push(clean).forEach { p ->
                                act(if (p.thinking) I18n.s(R.string.chat_dc269a) else I18n.s(R.string.chat_2ee53b))
                                if (p.thinking) {
                                    if (thinkStart == 0L) thinkStart = System.currentTimeMillis()
                                } else {
                                    if (thinkStart != 0L && thinkMs == 0L) thinkMs = System.currentTimeMillis() - thinkStart
                                    onAnswerDelta?.invoke(p.text)
                                }
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastPublish >= FRAME_MS) { lastPublish = now; publish(false) }
                    }
                    is GenEvent.Done -> {
                        passStop.flush().takeIf { it.isNotEmpty() }?.let { tail ->
                            timer.onText(tail)
                            if (answerOnly) accept(tail) else {
                                raw.append(tail)
                                passSplitter.push(tail).forEach { if (!it.thinking) onAnswerDelta?.invoke(it.text) }
                            }
                        }
                        passSplitter.flush().forEach { p ->
                            if (answerOnly) { if (!p.thinking) { raw.append(p.text); onAnswerDelta?.invoke(p.text) } }
                            else if (!p.thinking) onAnswerDelta?.invoke(p.text)
                        }
                        if (thinkStart != 0L && thinkMs == 0L) thinkMs = System.currentTimeMillis() - thinkStart
                        result = when {
                            passStopRequested && ev.reason == StopReason.CANCELLED -> ev.copy(reason = StopReason.END)
                            // our own budget stop is a length limit, not a user stop.
                            meterStop != null && ev.reason == StopReason.CANCELLED -> {
                                if (meterStop == ThinkingBudget.Verdict.THINKING_EXHAUSTED) thinkBudgetHit = true
                                ev.copy(reason = StopReason.MAX_TOKENS)
                            }
                            else -> ev
                        }
                        // a reply cut off by a full context says so (with what to do), instead
                        // of looking like an ordinary length limit. Shown as a notice: an error on the
                        // message would also drop the partial answer from the history.
                        if (ev.reason == StopReason.CONTEXT_FULL && raw.isNotBlank()) {
                            notice.value = ev.error ?: LengthRule.contextFullMessage(ev.stats?.generatedTokens ?: 0, eff0.maxNewTokens)
                        }
                        if (ev.stats?.droppedMessages ?: 0 > 0) {
                            notice.value = I18n.s(R.string.chat_6c919b, ev.stats!!.droppedMessages)
                        }
                        recordUsage(convId, p, ev.stats, raw.toString(), ready)
                    }
                }
            }
        }

        if (requester == Requester.CHAT) com.iris.localai.engine.resources.LongTask.replyRunning = true
        try {
            if (continuing) {
                plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { planFor(conversation.value, ready, voice = false) }
                awaitingEngine = false
                pass(noThinking = true, answerOnly = true)
                return
            }
            plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { prepareKnowledge(requester, reply.id); if (requester != Requester.API) prepareTurnMemory(agentMode = false, ready = ready); planFor(conversation.value, ready, voice = requester == Requester.VOICE, thinkingBudget = budget) }
            // frozen memory + deterministic compaction (typed chat only); planned again when either changed.
            // 第10包：语音也拍记忆快照（记忆一改 epoch 就变，语音不重拍会整块没有「关于你/偏好」）；压缩仍只在打字对话
            if (requester != Requester.API) {
                val hadSnapshot = conversation.value.memorySnapshot
                freezeMemory(agentMode = false, ready = ready)
                val n = if (requester == Requester.CHAT) compactIfNeeded(agentMode = false, ready = ready, maxNew = eff0.maxNewTokens + budget, manual = false) else 0
                if (n > 0) notice.value = ContextText.compactNotice(n)
                if (n > 0 || hadSnapshot != conversation.value.memorySnapshot) plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { planFor(conversation.value, ready, voice = requester == Requester.VOICE, thinkingBudget = budget) }
            }
            if (plan.toSummarize.isNotEmpty() && requester == Requester.CHAT) {
                if (summarize(plan)) plan = planFor(conversation.value, ready, voice = false, thinkingBudget = budget)
                else notice.value = I18n.s(R.string.chat_469284)
            }
            awaitingEngine = false
            pass(disableThinking, answerOnly = false)
            // reasoning but no answer (EOS right after </think>, or the reasoning used up the
            // reply limit) → write the answer once more with thinking off; still nothing → say so.
            val maxNew = c.engine.effective().maxNewTokens
            val first = result
            if (!disableThinking && first != null) {
                val parts = ThinkParser.parse(prefix + raw.toString(), expectThinking = prefix.isNotEmpty())
                val v = ThinkOnlyPolicy.decide(parts, first.reason, first.error, alreadyContinued = false, maxNewTokens = maxNew)
                when (v.action) {
                    ThinkOnlyPolicy.Action.CONTINUE -> {
                        if (thinkBudgetHit) android.util.Log.i(GEN_TAG, "thinking budget ($budget) used up → answer written with thinking off")
                        android.util.Log.i(GEN_TAG, "think-only reply (reason=${com.iris.localai.util.thinking.ReplyAccounting.reasonName(first.reason)}) → continuing once with thinking off")
                        raw.append(ThinkOnlyPolicy.bridge(parts))
                        publish(false)
                        pass(noThinking = true, answerOnly = true)
                        result = result?.let { r -> r.copy(stats = first.stats.plusPass(r.stats)) } // tok/s over both passes
                        val again = ThinkParser.parse(prefix + raw.toString(), expectThinking = prefix.isNotEmpty())
                        val r2 = result ?: first
                        val v2 = ThinkOnlyPolicy.decide(again, r2.reason, r2.error, alreadyContinued = true, maxNewTokens = maxNew)
                        thinkOnlyNote = v2.message
                        android.util.Log.i(GEN_TAG, "think-only continuation: reason=${com.iris.localai.util.thinking.ReplyAccounting.reasonName(r2.reason)} answerChars=${again.answer.length}" +
                            (v2.message?.let { " → notice: $it" } ?: ""))
                    }
                    ThinkOnlyPolicy.Action.NOTICE -> {
                        thinkOnlyNote = v.message
                        android.util.Log.i(GEN_TAG, "think-only reply → notice: ${v.message}")
                    }
                    ThinkOnlyPolicy.Action.NONE -> Unit
                }
            }
        } finally {
            if (requester == Requester.CHAT) com.iris.localai.engine.resources.LongTask.replyRunning = false
            if (result == null) result = GenEvent.Done(StopReason.CANCELLED, null)
            timer.finish()
            publish(true)
            if (streamingId.value == reply.id) streamingId.value = null
            if (background) GenerationMonitor.finish(convId, timer.chars, result?.reason == StopReason.CANCELLED)
            result?.takeIf { requester == Requester.CHAT && it.reason != StopReason.CANCELLED }
                ?.let { _replyFinished.tryEmit(it.reason != StopReason.ERROR && it.error == null) }
            conversation.update { it.copy(updatedAt = System.currentTimeMillis()) }
            persist()
            // 「记住？」 after the reply is complete (never before the first token).
            if (requester == Requester.CHAT && raw.isNotBlank() && result?.reason != StopReason.CANCELLED && result?.reason != StopReason.ERROR) suggestMemory(convId, reply.id)
            if (live != null) {
                // 正常写完：把最后半句也读掉；停止 / 出错 / 没写出字：读到哪停到哪。
                if (raw.isNotBlank() && result?.reason != StopReason.CANCELLED && result?.reason != StopReason.ERROR) live.finish()
                else { live.cancel(); if (raw.isBlank() || result?.reason == StopReason.CANCELLED) stopSpeaking() }
            }
        }
}
