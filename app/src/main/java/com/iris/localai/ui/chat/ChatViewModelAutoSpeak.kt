package com.iris.localai.ui.chat

import android.app.ActivityManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.util.streaming.SpeechText
import com.iris.localai.voice.AutoSpeakStream
import com.iris.localai.voice.PcmPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

// 3.6.6：普通聊天自动朗读 — 边生成边读（answer deltas of runReply 句子化后逐条送到合成/播放，
// 而不是在生成完毕后再调用 speak()）。

/**
 * 3.6.6：一次自动朗读会话的容器。每个 reply 各持一个实例，由 runReply 捕获后传给
 * startAutoSpeakJob / finishAutoSpeak，避免快速切换对话时，旧回话的 finishAutoSpeak
 * 把新回话的 channel/job 误清。
 */
internal class AutoSpeakSession(
    val stream: AutoSpeakStream,
    val sentences: Channel<String>,
) {
    /** Feed one answer delta; completed sentences go to [sentences]. */
    val sink: (String) -> Unit = { delta -> stream.push(delta).forEach { sentences.trySend(it) } }
}

/**
 * 3.6.6：为正在运行的回复启动自动朗读的合成/播放协程。句子抵达 [session.sentences]；
 * 合成与播放解耦（第 N+1 句在合成时第 N 句正在播放），镜像 VoiceController.replyInner。
 * 准备合成器与回复的 prefill 重叠，而不是在最后再加载。
 */
internal fun ChatViewModel.startAutoSpeakJob(replyId: String?, session: AutoSpeakSession) {
    stopSpeaking()
    val sentences = session.sentences
    val token = Any()
    // Claim before publishing the token/id: claiming stops the previous owner,
    // whose stopSpeaking() would otherwise wipe the new values just assigned.
    c.synthesizer.claim(token) { stopSpeaking() }
    speakToken = token
    _speakingMessageId.value = replyId
    speakJob = viewModelScope.launch {
        var player: PcmPlayer? = null
        try {
            c.synthesizer.prepare()
            val out = PcmPlayer(c.synthesizer.sampleRate).also { speakPlayer = it }
            player = out
            val s = c.settings.current
            val pcm = Channel<FloatArray>(Channel.UNLIMITED)
            val playback = launch(Dispatchers.IO) {
                for (chunk in pcm) if (!out.write(chunk)) break
            }
            try {
                for (raw in sentences) {
                    val clean = SpeechText.speakable(raw)
                    if (clean.none { it.isLetterOrDigit() }) continue
                    c.synthesizer.speak(clean, c.synthesizer.speaker(s.ttsSpeakerId), s.ttsSpeed) { chunk ->
                        pcm.trySend(chunk.copyOf())
                        playback.isActive
                    }
                }
            } finally {
                pcm.close()
            }
            playback.join()
            out.drain() // the last ~0.5 s is still queued when the final write returns
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.w("ChatViewModel", "auto speak failed", t)
            notice.value = I18n.s(R.string.chat_21ec6b, t.message ?: t.javaClass.simpleName)
        } finally {
            // Same ownership-checked cleanup as speakText: a newer read-aloud must not be wiped.
            player?.release()
            if (speakPlayer === player) speakPlayer = null
            if (speakToken === token) { _speakingMessageId.value = null; speakToken = null }
            c.synthesizer.unclaim(token)
        }
    }
}

/**
 * 3.6.6：顶栏自动朗读开关。关时立即停止合成并丢弃缓冲；无语音模型时打开下载提示，
 * 设置保持关闭。回复生成中途打开，只读随后产生的句子（会话已把之前的丢掉）。
 */
fun ChatViewModel.setAutoSpeak(on: Boolean) {
    if (on) {
        if (!c.synthesizer.isAvailable) {
            if (c.synthesizer.systemSelected()) notice.value = I18n.s(R.string.chat_5b9c6c) else ttsSetup.value = true
            return
        }
        c.settings.update { it.copy(autoSpeak = true) }
        val session = autoSpeakSession
        if (session != null && genJob?.isActive == true && !session.stream.isEnabled()) {
            startAutoSpeakJob(streamingId.value, session)
            session.stream.setEnabled(true)
        }
        // 显示剩余内存提示
        val am = ContextCompat.getSystemService(getApplication(), ActivityManager::class.java) ?: return
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val availMb = (memInfo.availMem / 1024 / 1024).toString()
        android.widget.Toast.makeText(getApplication(), "自动播放已开启，可用内存 $availMb MB", android.widget.Toast.LENGTH_SHORT).show()
    } else {
        c.settings.update { it.copy(autoSpeak = false) }
        autoSpeakSession?.stream?.setEnabled(false)
        stopSpeaking()
    }
}

/**
 * 3.6.6：为纯聊天回复创建自动朗读会话及其 delta 沉槽。返回 null 给语音/智能体回复（各自走原路径）。
 * 沉槽由 runReply 喂正文增量，思考块不进入朗读队列。
 */
internal fun ChatViewModel.autoSpeakSink(
    requester: com.iris.localai.engine.Requester,
    replyId: String,
): AutoSpeakSession? {
    if (requester != com.iris.localai.engine.Requester.CHAT) return null
    val stream = AutoSpeakStream(enabledInitially = c.settings.current.autoSpeak && c.synthesizer.isAvailable)
    val sentences = Channel<String>(Channel.UNLIMITED)
    val session = AutoSpeakSession(stream, sentences)
    autoSpeakSession = session
    if (stream.isEnabled()) startAutoSpeakJob(replyId, session)
    return session
}

/**
 * 3.6.6：结束自动朗读会话。已入队的完整句子仍会播放完；尾片段正常结束时补发一次，
 * 取消/失败则丢弃。仅 CANCELLED 立即停播放（点了停止生成就应立刻安静）；ERROR 不打断，
 * 让已合成待播的句子自然播完。
 * 仅当传入的会话仍是当前活跃会话时，才会清空字段——防止前一条回复迟收尾覆盖掉后一条。
 */
internal fun ChatViewModel.finishAutoSpeak(
    reason: com.iris.localai.engine.StopReason?,
    session: AutoSpeakSession?,
) {
    if (session == null) return
    val stream = session.stream
    val tail = if (reason == com.iris.localai.engine.StopReason.CANCELLED || reason == com.iris.localai.engine.StopReason.ERROR) {
        stream.discard()
        emptyList<String>()
    } else {
        stream.finish()
    }
    tail.forEach { session.sentences.trySend(it) }
    session.sentences.close()
    if (reason == com.iris.localai.engine.StopReason.CANCELLED) stopSpeaking()
    if (autoSpeakSession === session) autoSpeakSession = null
}
