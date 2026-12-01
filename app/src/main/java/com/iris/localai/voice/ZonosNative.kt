package com.iris.localai.voice

import androidx.annotation.Keep
import com.iris.localai.engine.llama.LlamaNative

/** Receives mono F32 PCM from [ZonosNative.nativeTtsSpeak]; return false to stop. */
@Keep
fun interface ZonosSink {
    fun onAudio(pcm: FloatArray): Boolean
}

/**
 * 3.2.0: JNI surface of ZONOS3 语音合成 (app/src/main/cpp/jni_tts.cpp, inside libiris_llama). Library
 * loading goes through [LlamaNative]; the TTS has its own llama_model + context + mmproj and never
 * touches the chat engine. The no-i8mm compat build predates ZONOS3, so every call is guarded.
 */
@Keep
object ZonosNative {
    val unavailableReason: String? get() = LlamaNative.unavailableReason

    @JvmStatic external fun nativeTtsLoad(lmUtf8: ByteArray, mmprojUtf8: ByteArray, threads: Int): Long
    @JvmStatic external fun nativeTtsSampleRate(handle: Long): Int
    @JvmStatic external fun nativeTtsVoices(handle: Long): Array<String>
    @JvmStatic external fun nativeTtsSpeak(handle: Long, textUtf8: ByteArray, voice: Int, speakerWavUtf8: ByteArray, speed: Float, seed: Int, sink: ZonosSink): Boolean
    @JvmStatic external fun nativeTtsCancel(handle: Long)
    @JvmStatic external fun nativeTtsFree(handle: Long)

    /** Handle, or 0 (library missing, an old native build without ZONOS3, or a load failure). */
    fun load(lm: String, mmproj: String, threads: Int): Long =
        if (unavailableReason != null) 0L
        else runCatching { nativeTtsLoad(lm.toByteArray(Charsets.UTF_8), mmproj.toByteArray(Charsets.UTF_8), threads) }.getOrDefault(0L)

    fun sampleRate(handle: Long): Int = if (handle == 0L) 0 else runCatching { nativeTtsSampleRate(handle) }.getOrDefault(0)

    fun voices(handle: Long): List<String> = if (handle == 0L) emptyList() else runCatching { nativeTtsVoices(handle).toList() }.getOrDefault(emptyList())

    fun speak(handle: Long, text: String, voice: Int, speed: Float, seed: Int, sink: ZonosSink): Boolean =
        handle != 0L && runCatching {
            nativeTtsSpeak(handle, text.toByteArray(Charsets.UTF_8), voice, ByteArray(0), speed, seed, sink)
        }.getOrDefault(false)

    fun cancel(handle: Long) { if (handle != 0L) runCatching { nativeTtsCancel(handle) } }

    fun free(handle: Long) { if (handle != 0L) runCatching { nativeTtsFree(handle) } }
}

/** Which ZONOS3 preset voice speaks: the Chinese ones, picked by the 女声 / 男声 switch (Kokoro speaker ranges). */
object ZonosVoices {
    const val FEMALE = "Meilin_zh-energetic_F_1"
    const val MALE = "Haoran_zh-energetic_M_1"

    /** [speakerId] < 58 → 女声 (the Kokoro range the switch writes), else 男声; index in [names], or 0. */
    fun index(names: List<String>, speakerId: Int): Int {
        val want = if (speakerId >= 58) MALE else FEMALE
        return names.indexOf(want).takeIf { it >= 0 } ?: 0
    }
}
