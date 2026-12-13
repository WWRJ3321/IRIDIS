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
