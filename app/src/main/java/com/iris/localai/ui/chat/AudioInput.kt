package com.iris.localai.ui.chat

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.6.3（RJ 12-13「3.6.x 加入音频输入」）：附件里的音频怎么交给模型。纯逻辑（单测）。
 * - 模型听得见（mmproj 带音频编码器，如 Gemma 4、Qwen2.5-Omni、Voxtral）：转成 16 kHz 单声道 WAV 交给 llama.cpp（miniaudio 读 wav）。
 * - 听不见：附件进来时用本机语音识别转成文字，作为转写跟着消息走。
 */
internal object AudioInput {
    /** 直接给模型听的最长时长（秒）：音频 token 很占上下文，手机预填也慢。 */
    const val MAX_HEAR_SEC = 120f
    /** 转写的最长时长（秒）。 */
    const val MAX_TRANSCRIBE_SEC = 600f
    const val RATE = 16_000

    /** 3.6.4：截断时告诉模型（它否则会当成全部内容）。 */
    fun cutNote(sec: Float): String = "\n（只附上了前 ${(sec / 60).toInt()} 分钟，后面的没有）"

    /** 16-bit PCM 单声道 WAV。 */
    fun wav(samples: FloatArray, rate: Int = RATE): ByteArray {
        val data = samples.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + data); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1); b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(data)
        for (x in samples) b.putShort((x.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        return b.array()
    }

    /** 给模型听的 WAV 放在原文件旁边：同名 .hear.wav。 */
    fun hearPath(original: String): String = File(original).let { File(it.parentFile, it.nameWithoutExtension + ".hear.wav").path }

    /** 本条消息交给引擎的媒体：图片（看得见时）在前，音频（听得见时）在后。 */
    fun media(images: List<String>, audios: List<String>, vision: Boolean, audio: Boolean): List<String> =
        (if (vision) images else emptyList()) + (if (audio) audios else emptyList())
}

/**
 * 3.6.4（RJ 12-13「3.6.x 加入视频输入」）：视频怎么交给模型。不用 ffmpeg：
 * 画面用系统 MediaMetadataRetriever 按时间均匀抽帧，当多张图给看得见的模型；声轨走 [AudioInput]（听得见就听，听不见就转写）。
 */
internal object VideoInput {
    /** 一条消息里所有视频合计最多抽这么多帧（每帧都是一整张图的 token）。 */
    const val MAX_FRAMES = 8
    /** 大约每秒一帧。 */
    const val SEC_PER_FRAME = 1f

    /** 一段 [durationMs] 长的视频抽几帧（[budget] = 分给它的上限）。 */
    fun frameCount(durationMs: Long, budget: Int): Int {
        if (budget <= 0) return 0
        val byLen = kotlin.math.ceil(durationMs / 1000f / SEC_PER_FRAME).toInt()
        return byLen.coerceIn(1, budget)
    }

    /** 第 [i] 帧（共 [n] 帧）的取帧时刻（微秒）：每段的中点，避开片头黑场。 */
    fun frameTimeUs(durationMs: Long, i: Int, n: Int): Long = ((i + 0.5) / n * durationMs * 1000).toLong()

    /** 每个视频分到的帧数：平均分，余数给前面的。 */
    fun budgets(videos: Int, total: Int = MAX_FRAMES): List<Int> =
        if (videos <= 0) emptyList() else List(videos) { i -> total / videos + if (i < total % videos) 1 else 0 }

    /** 3.6.4：文件名带边长，换识图清晰度后不复用旧尺寸的帧。 */
    fun framePath(original: String, i: Int, side: Int): String = java.io.File(original).let { java.io.File(it.parentFile, it.nameWithoutExtension + ".f${i}s$side.jpg").path }

    /** 3.6.4：按上下文大小限制帧数（每帧按约 300 token 算，最多用掉上下文的四分之一）。 */
    fun framesFor(contextTokens: Int): Int = if (contextTokens <= 0) MAX_FRAMES else (contextTokens / 4 / 300).coerceIn(1, MAX_FRAMES)
}
