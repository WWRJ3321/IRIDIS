package com.iris.localai.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * "Hold to talk": records while the button is held, then transcribes the whole clip.
 * Silence is cut by the VAD first, so long pauses cost nothing and never confuse the model.
 *
 * 2.7.0 边说边出字：引擎能快速解码时（[SpeechRecognizer.supportsPartial]），录音期间每
 * [PARTIAL_MS] 用 VAD 切出已说完的句子定稿，正在说的那句反复解码作暂定结果，写进 [partial]；
 * 松手后仍按原方式整段识别一次作为定稿。不支持的引擎 [partial] 一直是 null（原行为）。
 */
class Dictation(private val scope: CoroutineScope, private val recognizer: SpeechRecognizer) {

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    @Volatile private var job: Job? = null
    @Volatile private var liveJob: Job? = null
    private val frames = ArrayList<FloatArray>()

    private val _partial = MutableStateFlow<String?>(null)
    /** 识别中的文字（已定稿句 + 正在说的暂定句）；null = 本次不实时。 */
    val partial: StateFlow<String?> = _partial.asStateFlow()

    /** Language the recogniser is being warmed for while the user is still talking. */
    var warmLanguage: String = "auto"

    fun start() {
        if (job != null) return
        scope.launch { runCatching { recognizer.prepare(warmLanguage) } }
        synchronized(frames) { frames.clear() }
        job = scope.launch {
            try {
                Microphone.frames().collect { f ->
                    _level.value = Microphone.rms(f)
                    synchronized(frames) {
                        if (frames.size < MAX_FRAMES) frames.add(f)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.w("Dictation", "microphone failed", t)
                _level.value = 0f
            }
        }
        if (recognizer.supportsPartial()) liveJob = scope.launch(Dispatchers.Default) { runLive() }
    }

    /** 录音期间的实时识别循环（取消即停；出错只停实时，不影响松手后的定稿）。分句识别在 [LiveSegmenter]（同声翻译共用）。 */
    private suspend fun runLive() {
        val seg = runCatching { LiveSegmenter(recognizer, tentative = true) }.getOrNull() ?: return
        val live = LivePartial()
        var nextFrame = 0
        try {
            runCatching { recognizer.prepare(warmLanguage) }
            while (true) {
                kotlinx.coroutines.delay(PARTIAL_MS)
                val fresh = synchronized(frames) { frames.subList(nextFrame, frames.size).toList() }
                nextFrame += fresh.size
                if (fresh.isEmpty()) continue
                val r = seg.step(fresh)
                for (f in r.finals) live.finalize(f.text, f.end)
                r.tentative?.let { live.tentative(it) }
                _partial.value = live.text().ifBlank { null }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            android.util.Log.w("Dictation", "live partial stopped", t)
        } finally {
            seg.release()
        }
    }

    private fun stopLive() {
        liveJob?.cancel()
        liveJob = null
        _partial.value = null
    }

    fun cancel() {
        stopLive()
        job?.cancel()
        job = null
        _level.value = 0f
        synchronized(frames) { frames.clear() }
    }

    /** Stops recording and returns the recognised text ("" if nothing was said). */
    suspend fun finish(language: String): String {
        liveJob?.let { it.cancel(); it.join() }
        stopLive()
        job?.cancel()
        job?.join()
        job = null
        _level.value = 0f
        val clip = synchronized(frames) {
            val all = FloatArray(frames.sumOf { it.size })
            var o = 0
            for (f in frames) { f.copyInto(all, o); o += f.size }
            frames.clear()
            all
        }
        if (clip.size < ASR_SAMPLE_RATE / 4) return ""
        recognizer.prepare(language)
        // Up to 90 s of audio through the VAD is a few thousand ONNX calls: never on the caller's
        // (usually main) thread.
        val segments = withContext(Dispatchers.Default) {
            val vad = recognizer.newVad(minSilenceSec = 0.4f)
            val found = ArrayList<FloatArray>()
            var lastEnd = 0
            try {
                val window = FloatArray(VAD_WINDOW)
                var i = 0
                while (i + VAD_WINDOW <= clip.size) {
                    clip.copyInto(window, 0, i, i + VAD_WINDOW)
                    vad.acceptWaveform(window)
                    i += VAD_WINDOW
                    while (!vad.empty()) { val f = vad.front(); found.add(f.samples); lastEnd = maxOf(lastEnd, f.start + f.samples.size); vad.pop() }
                }
                val speaking = vad.isSpeechDetected()
                vad.flush()
                while (!vad.empty()) { val f = vad.front(); found.add(f.samples); lastEnd = maxOf(lastEnd, f.start + f.samples.size); vad.pop() }
                // 3.6.2（RJ 12-13 录屏：松手时还在说，末尾「可以帮你的吗」丢了）：VAD 没把最后一段吐出来时，
                // 把最后一段之后的音频（最多 15 s）也送去识别。
                val tail = DictationText.tailStart(speaking, lastEnd, clip.size, ASR_SAMPLE_RATE)
                if (tail >= 0) found.add(clip.copyOfRange(maxOf(tail, clip.size - MAX_TENTATIVE), clip.size))
            } finally {
                vad.release()
            }
            found
        }
        if (segments.isEmpty()) return ""
        return buildString {
            for (segment in segments) DictationText.appendSegment(this, recognizer.transcribe(segment))
        }
    }

    private companion object {
        /** 90 s at 16 kHz / 512-sample frames. */
        const val MAX_FRAMES = 90 * ASR_SAMPLE_RATE / VAD_WINDOW
        /** 实时识别的刷新间隔。 */
        const val PARTIAL_MS = 700L
        /** 暂定句最多重解码最后 15 s。 */
        const val MAX_TENTATIVE = LiveSegmenter.MAX_TENTATIVE
    }
}

/** 实时识别的文字：已定稿句按顺序拼接，末尾是正在说的暂定句（每次刷新整句替换）。 */
class LivePartial {
    private val done = StringBuilder()
    private var pending = ""
    /** 已定稿到的样本位置（之后的音频属于暂定句）。 */
    var doneUpTo = 0
        private set

    fun finalize(text: String, endSample: Int) {
        DictationText.appendSegment(done, text)
        pending = ""
        doneUpTo = maxOf(doneUpTo, endSample)
    }

    fun tentative(text: String) { pending = text.trim() }

    fun text(): String = buildString {
        append(done)
        DictationText.appendSegment(this, pending)
    }
}

/** 把听写文字接到输入框原有内容后面；4000043 起插在光标处（选中一段就替换那段）。 */
object DictationText {
    /** Live preview and final VAD segments use identical word boundaries. */
    fun appendSegment(out: StringBuilder, text: String) {
        val part = text.trim()
        if (part.isEmpty()) return
        val a = out.lastOrNull()
        val b = part.first()
        if (a != null && !isCjk(a) && !isCjk(b) && b.isLetterOrDigit() &&
            (a.isLetterOrDigit() || a in ".,!?;:")) out.append(' ')
        out.append(part)
    }

    /**
     * 4000043：按住说话时输入框的光标 / 选区 → (光标前, 光标后)。选中的一段被替换；光标无效（-1 / 越界）= 接在末尾。RJ 12-26。
     */
    fun splitAt(text: String, start: Int, end: Int): Pair<String, String> {
        if (start < 0 || end < start || end > text.length) return text to ""
        var s = start; var e = end
        if (s in 1 until text.length && Character.isLowSurrogate(text[s])) s--
        if (e in 1 until text.length && Character.isLowSurrogate(text[e])) e++
        return text.substring(0, s) to text.substring(e)
    }

    /** 插到中间时用：中文前后不加空格，英文词之间才补一个。 */
    fun insert(before: String, add: String): String = when {
        add.isBlank() -> before
        before.isEmpty() || before.last().isWhitespace() -> before + add
        isCjk(before.last()) || isCjk(add.first()) -> before + add
        else -> "$before $add"
    }

    private fun isCjk(ch: Char): Boolean = ch.code in 0x2E80..0x9FFF || ch.code in 0xFF00..0xFFEF || ch.code in 0xAC00..0xD7AF

    /** 听写出的整段（光标前 + 新字）。没有光标后内容时保持原来的接法。 */
    fun head(before: String, add: String, tail: String): String = if (tail.isEmpty()) join(before, add) else insert(before, add)

    /**
     * 3.6.2：松手时还在说话（VAD 仍判为说话）而最后吐出的一段离结尾还差 0.5 s 以上 → 从那里起的尾巴要补识别，返回起点；否则 -1。
     * 什么都没吐出（[lastEnd] = 0）时整段从 0 开始。
     */
    fun tailStart(speaking: Boolean, lastEnd: Int, size: Int, rate: Int): Int =
        if (speaking && size - lastEnd > rate / 2) lastEnd else -1

    /**
     * 3.6.2：定稿用哪段字。整段识别结果为空、或只是实时文字的开头一截（明显更短）时，保留实时文字，不让松手后字变少。
     * 比较时忽略标点和空白。
     */
    fun pickFinal(final: String, shown: String?): String {
        val live = shown.orEmpty()
        if (final.isBlank()) return live
        fun core(t: String) = t.filter { it.isLetterOrDigit() }
        val f = core(final); val l = core(live)
        return if (l.length > f.length + 1 && l.startsWith(f)) live else final
    }

    fun join(base: String, add: String): String = when {
        add.isBlank() -> base
        base.isBlank() -> add
        base.endsWith(" ") || base.endsWith("\n") -> base + add
        else -> "$base $add"
    }
}
