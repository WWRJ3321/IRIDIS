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

    /** [speakerWav] not empty = clone the voice in that audio file (3.2.0), else preset [voice]. */
    fun speak(handle: Long, text: String, voice: Int, speed: Float, seed: Int, sink: ZonosSink, speakerWav: String = ""): Boolean =
        handle != 0L && runCatching {
            nativeTtsSpeak(handle, text.toByteArray(Charsets.UTF_8), voice, speakerWav.toByteArray(Charsets.UTF_8), speed, seed, sink)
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

    /** 3.2.0：选了预设音色 [preset]（设置 › 语音 › 音色）就用它，否则照旧按女 / 男声。 */
    fun index(names: List<String>, preset: String, speakerId: Int): Int =
        names.indexOf(preset).takeIf { preset.isNotEmpty() && it >= 0 } ?: index(names, speakerId)

    /** ZONOS3-Mini 的 27 个预设音色（模型 rev 932e429e 里的顺序），中文两个排最前。 */
    val ALL: List<String> = listOf(
        FEMALE, MALE,
        "Imogen_en-British_F_1", "Rupert_en-British_M_1", "Savannah_en-American_F_1", "Wyatt_en-American_M_1",
        "Sakura_en-anime_F_1", "Jett_en-energetic_M_1", "Willow_en-asrm_F_1", "Thaddeus_en-announcervoice_M_1",
        "Morgana_en-witch_F_1", "Cillian_en-Irish_M_1",
        "Seoyeon_ko_F_1", "Minjun_ko_M_1", "Liesel_de_F_1", "Wolfgang_de_M_1", "Gaspard_fr_M_1",
        "Ginevra_it_F_1", "Lorenzo_it_M_1", "Ximena_es_F_1", "Rodrigo_es_M_1", "Leonor_pt_F_1", "Thiago_pt_M_1",
        "Ananya_hi_F_1", "Arjun_hi_M_1", "Sravya_te_F_1", "Chaitanya_te_M_1",
    )

    private val LANG_ZH = mapOf("zh" to "中文", "en" to "英语", "ko" to "韩语", "de" to "德语", "fr" to "法语", "it" to "意大利语", "es" to "西班牙语", "pt" to "葡萄牙语", "hi" to "印地语", "te" to "泰卢固语")
    private val LANG_EN = mapOf("zh" to "Chinese", "en" to "English", "ko" to "Korean", "de" to "German", "fr" to "French", "it" to "Italian", "es" to "Spanish", "pt" to "Portuguese", "hi" to "Hindi", "te" to "Telugu")
    private val STYLE_ZH = mapOf("energetic" to "活力", "British" to "英式", "American" to "美式", "anime" to "动漫", "asrm" to "轻声", "announcervoice" to "播音", "witch" to "女巫", "Irish" to "爱尔兰")
    private val STYLE_EN = mapOf("asrm" to "whisper", "announcervoice" to "announcer")

    /** 「Meilin · 中文女声 · 活力」 / 「Meilin · Chinese female · energetic」. Pure. */
    fun label(name: String, zh: Boolean): String {
        val parts = name.split('_')
        if (parts.size < 3) return name
        val lang = parts[1].substringBefore('-')
        val style = parts[1].substringAfter('-', "")
        val female = parts[2] == "F"
        val l = (if (zh) LANG_ZH else LANG_EN)[lang] ?: lang
        val g = if (zh) (if (female) "女声" else "男声") else (if (female) "female" else "male")
        val st = if (style.isEmpty()) "" else (if (zh) STYLE_ZH[style] ?: style else STYLE_EN[style] ?: style)
        val head = if (zh) "$l$g" else "$l $g"
        return listOf(parts[0], head, st).filter { it.isNotEmpty() }.joinToString(" · ")
    }
}
