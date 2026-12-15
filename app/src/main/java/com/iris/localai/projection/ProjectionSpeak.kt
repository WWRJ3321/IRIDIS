package com.iris.localai.projection

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 3.6.8 投影翻译：双击取字的轻量 TextToSpeech 封装。
 * 逐段朗读，朗读中再次点击停止；不与已有翻译管线耦合。
 */
object ProjectionSpeak {
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ready = false

    fun prepare(context: Context) {
        if (ready && tts != null) return
        val holder = arrayOfNulls<TextToSpeech>(1)
        val t = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                holder[0]?.let { runCatching { it.setLanguage(Locale.SIMPLIFIED_CHINESE) } }
            }
        }
        holder[0] = t
        tts = t
        ready = true
    }

    fun speak(text: String) {
        val t = tts ?: return
        runCatching { t.stop() }
        runCatching { t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "proj-${System.currentTimeMillis()}") }
    }

    fun stop() { runCatching { tts?.stop() } }
}
