package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.LiveSpeak
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.5（3070501，RJ 12-19 14:18）：#39 语音模型卸载 / 不预加载；#29 自动朗读边生成边读。 */
class V3070501Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun preloadDefaultOnAndRespected() {
        assertTrue(AppSettings().voicePreload)
        val vm = src("ui/chat/ChatViewModel.kt")
        val warm = vm.substring(vm.indexOf("Load + warm the speech models"), vm.indexOf("c.synthesizer.prepare() } }"))
        assertTrue(warm.contains("if (!s.voicePreload) return@launch"))
    }

    @Test fun unloadRowOnVoicePage() {
        val v = src("ui/settings/VoiceAndApiPages.kt")
        assertTrue(v.contains("R.string.b375_mem") && v.contains("R.string.b375_unload") && v.contains("vm::unloadVoice"))
        val s = src("ui/settings/SettingsViewModel.kt")
        val u = s.substring(s.indexOf("fun unloadVoice()"))
        assertTrue(u.contains("c.recognizer.release()") && u.contains("c.synthesizer.release()") && u.contains("c.translator.release()"))
        assertTrue(src("voice/SpeechEngines.kt").contains("val isLoaded: Boolean get() = tts != null || zonos != 0L"))
    }

    @Test fun liveSpeakSplitsAsItStreams() = runBlocking {
        val l = LiveSpeak()
        l.push("你好，")
        l.push("今天天气不错。明天")
        val first = l.sentences.tryReceive().getOrNull()
        assertTrue("$first", first != null && first.contains("你好"))
        l.push("会下雨")
        l.finish()
        val rest = ArrayList<String>()
        for (x in l.sentences) rest += x
        assertTrue(rest.toString(), rest.joinToString("").contains("下雨"))
        assertTrue(l.closed)
        l.push("不再接收。")
        assertTrue(l.sentences.tryReceive().isFailure)
    }

    @Test fun cancelDropsTheTail() = runBlocking {
        val l = LiveSpeak()
        l.push("半句话")
        l.cancel()
        val got = ArrayList<String>()
        for (x in l.sentences) got += x
        assertFalse(got.joinToString("").contains("半句话"))
    }

    @Test fun replyFeedsLiveSpeak() {
        val r = src("ui/chat/ChatViewModelReply.kt")
        assertTrue(r.contains("startLiveSpeak(reply.id)") && r.contains("live.push(d)") && r.contains("live.finish()"))
        assertFalse(r.contains("c.settings.current.autoSpeak && raw.isNotBlank()) {\n                speak(reply.id)"))
    }

    @Test fun stringsAndNotes() {
        for (l in LANGS) {
            val r = res("$l/strings.xml")
            for (k in listOf("b375_mem", "b375_preload", "b375_preload_sub", "b375_unload", "b375_unload_on", "b375_unload_off", "b375_autospeak_sub", "b375_n1", "b375_n2"))
                assertTrue("$l $k", r.contains("name=\"$k\""))
        }
        assertEquals("3.7.5", UpdateNotes.RELEASES.first().version)
        assertEquals(2, UpdateNotes.RELEASES.first().items.size)
    }
}
