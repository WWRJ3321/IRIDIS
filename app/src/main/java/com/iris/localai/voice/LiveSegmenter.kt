package com.iris.localai.voice

/**
 * 4.0.0 Beta4 第 2 包：从 [Dictation] 的实时识别里抽出来的「VAD 分句 + 识别」一步，听写和同声翻译共用。
 *
 * 每次 [step] 喂进新录到的音频：说话检测把已说完的句子切出来，逐句识别成定稿（[Step.finals]）；
 * [tentative] 为真时，正在说的那句（最多最后 15 s）再解码一次作暂定字（[Step.tentative]）。
 * 只留最近 15 s 的音频（暂定句用），不随录音时长增长。不是线程安全的：一个协程独占使用，用完 [release]。
 */
class LiveSegmenter(
    private val recognizer: SpeechRecognizer,
    private val tentative: Boolean,
    minSilenceSec: Float = 0.4f,
) {
    private val vad = recognizer.newVad(minSilenceSec)
    private val pending = FloatArray(VAD_WINDOW)
    private var pendingSize = 0
    private val window = FloatArray(VAD_WINDOW)
    private val recent = SampleWindow(MAX_TENTATIVE)

    /** 已送进 VAD 的样本数。 */
    var fed = 0
        private set
    /** 已定稿到的样本位置（之后的音频属于正在说的句子）。 */
    var doneUpTo = 0
        private set

    data class Final(val text: String, val end: Int)
    /** [tentative]：正在说的句子；"" = 没在说；null = 这次不变（太短没解码）。 */
    data class Step(val finals: List<Final>, val tentative: String?)

    suspend fun step(fresh: List<FloatArray>): Step {
        for (f in fresh) {
            recent.add(f)
            var o = 0
            while (o < f.size) {
                val n = minOf(VAD_WINDOW - pendingSize, f.size - o)
                f.copyInto(pending, pendingSize, o, o + n)
                pendingSize += n; o += n
                if (pendingSize == VAD_WINDOW) {
                    pending.copyInto(window)
                    vad.acceptWaveform(window)
                    fed += VAD_WINDOW
                    pendingSize = 0
                }
            }
        }
        val finals = drain()
        val tent: String? = when {
            !tentative -> ""
            vad.isSpeechDetected() -> {
                val from = maxOf(doneUpTo, fed - MAX_TENTATIVE)
                val clip = recent.slice(from, fed)
                if (clip.size >= ASR_SAMPLE_RATE / 4) recognizer.transcribe(clip).trim() else null
            }
            else -> ""
        }
        return Step(finals, tent)
    }

    /** 暂停 / 换音源时：把正在说的那句也定稿，然后从头计数。 */
    suspend fun flush(): List<Final> {
        vad.flush()
        val out = drain()
        vad.reset()
        recent.clear(); pendingSize = 0; fed = 0; doneUpTo = 0
        return out
    }

    private suspend fun drain(): List<Final> {
        if (vad.empty()) return emptyList()
        val out = ArrayList<Final>()
        while (!vad.empty()) {
            val seg = vad.front(); vad.pop()
            val end = seg.start + seg.samples.size
            doneUpTo = maxOf(doneUpTo, end)
            val t = recognizer.transcribe(seg.samples).trim()
            if (t.isNotEmpty()) out += Final(t, end)
        }
        return out
    }

    fun release() = vad.release()

    companion object {
        /** 暂定句最多重解码最后 15 s。 */
        const val MAX_TENTATIVE = 15 * ASR_SAMPLE_RATE
    }
}

/** 最近 [capacity] 个样本的环形缓冲，按绝对样本序号取片段。Pure，单测。 */
class SampleWindow(private val capacity: Int) {
    private val buf = FloatArray(capacity)
    /** 一共加进来的样本数（绝对序号的上界）。 */
    var total = 0L
        private set

    fun add(f: FloatArray) {
        for (x in f) { buf[(total % capacity).toInt()] = x; total++ }
    }

    /** 绝对序号 [from, to) 的样本；超出保留范围的部分被裁掉。 */
    fun slice(from: Int, to: Int): FloatArray {
        val lo = maxOf(from.toLong(), total - capacity, 0L)
        val hi = minOf(to.toLong(), total)
        if (hi <= lo) return FloatArray(0)
        return FloatArray((hi - lo).toInt()) { i -> buf[((lo + i) % capacity).toInt()] }
    }

    fun clear() { total = 0 }
}
