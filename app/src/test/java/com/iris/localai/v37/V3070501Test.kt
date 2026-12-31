package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.LiveSpeak
import com.iris.localai.ui.chat.TurnAgent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.5（3070501，RJ 12-19 14:18 / 15:21）：#39 语音模型卸载 / 不预加载（识别、朗读分开）；#29 自动朗读边生成边读；对话「联网」开关；砍经典输入框、视觉效果。 */
class V3070501Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun preloadSplitAndRespected() {
        assertTrue(AppSettings().asrPreload && AppSettings().ttsPreload)
        val vm = src("ui/chat/ChatViewModel.kt")
        val warm = vm.substring(vm.indexOf("Load + warm the speech models"), vm.indexOf("c.synthesizer.prepare() } }"))
        assertTrue(warm.contains("s.asrPreload && c.recognizer.isAvailable") && warm.contains("s.ttsPreload && c.synthesizer.isAvailable"))
    }

    @Test fun unloadRowsOnVoicePage() {
        val v = src("ui/settings/VoiceAndApiPages.kt")
        assertTrue(v.contains("R.string.b375_mem") && v.contains("vm::unloadAsr") && v.contains("vm::unloadTts"))
        assertTrue(v.contains("R.string.b375_preload_asr") && v.contains("R.string.b375_preload_tts"))
        val s = src("ui/settings/SettingsViewModel.kt")
        assertTrue(s.substring(s.indexOf("fun unloadAsr()")).contains("c.recognizer.release()"))
        assertTrue(s.substring(s.indexOf("fun unloadTts()")).contains("c.synthesizer.release()"))
        assertTrue(src("voice/SpeechEngines.kt").contains("val isLoaded: Boolean get() = tts != null || zonos != 0L"))
    }

    @Test fun webToggleAddsOnlyWebTool() {
        assertEquals(setOf("web"), TurnAgent.withWeb(null, agentOn = false, webOn = true, webUsable = true))
        assertEquals(setOf("phone", "web"), TurnAgent.withWeb(setOf("phone"), agentOn = false, webOn = true, webUsable = true))
        assertEquals(null, TurnAgent.withWeb(null, agentOn = true, webOn = true, webUsable = true)) // 智能体本来就能联网
        assertEquals(null, TurnAgent.withWeb(null, agentOn = false, webOn = false, webUsable = true))
        assertEquals(null, TurnAgent.withWeb(null, agentOn = false, webOn = true, webUsable = false))
        assertFalse(AppSettings().chatWebSearch)
        val comp = src("ui/chat/Composer.kt")
        assertTrue(comp.contains("if (!state.agentMode) ComposerPill(") && comp.contains("ComposerText.WEB"))
        assertTrue(src("ui/chat/ChatViewModel.kt").contains("TurnAgent.withWeb(turnTools"))
    }

    @Test fun classicComposerAndVisualEffectsRemoved() {
        val s = src("ui/settings/SettingsScreens.kt")
        assertFalse(s.contains("R.string.b365_classic)"))
        assertFalse(s.contains("R.string.settings_917205"))
        assertFalse(src("ui/chat/Composer.kt").contains("modern: Boolean = false")) // 4.0.0 Beta6：Composer 只剩新输入框
        assertTrue(src("ui/MainActivity.kt").contains("level = 2,"))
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

    @Test fun composerFoldRules() {
        assertFalse(com.iris.localai.ui.chat.ComposerFold.showTools(focused = false, imeOpen = false, hasText = false, hasAttachOrRefs = false, editing = false, touring = false))
        assertFalse(com.iris.localai.ui.chat.ComposerFold.showTools(focused = true, imeOpen = false, hasText = false, hasAttachOrRefs = false, editing = false, touring = false))
        assertTrue(com.iris.localai.ui.chat.ComposerFold.showTools(focused = true, imeOpen = true, hasText = false, hasAttachOrRefs = false, editing = false, touring = false))
        assertTrue(com.iris.localai.ui.chat.ComposerFold.showTools(focused = false, imeOpen = false, hasText = true, hasAttachOrRefs = false, editing = false, touring = false))
        assertTrue(com.iris.localai.ui.chat.ComposerFold.showTools(focused = false, imeOpen = false, hasText = false, hasAttachOrRefs = false, editing = false, touring = true))
        assertFalse(com.iris.localai.ui.chat.ComposerFold.mayChange(recording = true, menuOpen = false))
        assertFalse(com.iris.localai.ui.chat.ComposerFold.mayChange(recording = false, menuOpen = true))
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("AttachDropMenu(attachMenu") && c.contains("visible = toolsShown") && c.contains("fieldFocused = it.isFocused"))
        assertFalse(c.contains("b375_cam_in")) // 3.7.6 删掉 IRIDIS 相机 / 相册入口
        assertFalse(c.contains("onClick = { trayOpen = !trayOpen }"))
    }

    @Test fun streamFadeRamp() {
        val sf = com.iris.localai.ui.markdown.StreamFade
        assertEquals(sf.MIN_ALPHA, sf.alpha(0, 0f), 1e-4f)
        assertTrue(sf.alpha(0, 0f) < sf.alpha(5, 0f) && sf.alpha(5, 0f) < 1f)
        assertEquals(1f, sf.alpha(sf.TAIL, 0f), 1e-4f)
        assertEquals(1f, sf.alpha(0, 1f), 1e-4f)
        // 单测类路径没有 Compose：apply 只查源码（跳过空白、emoji 不拆、progress≥1 原样返回）
        val m = src("ui/markdown/StreamFade.kt")
        assertTrue(m.contains("progress >= 1f") && m.contains("isWhitespace()") && m.contains("isHighSurrogate()"))
        assertTrue(src("ui/markdown/MarkdownView.kt").contains("fadeTail = streaming && i == blocks.lastIndex"))
    }

    @Test fun stringsAndNotes() {
        for (l in LANGS) {
            val r = res("$l/strings.xml")
            for (k in listOf("b375_mem", "b375_preload_asr", "b375_preload_tts", "b375_preload_sub", "b375_unload_asr", "b375_unload_tts", "b375_unload_on", "b375_unload_off", "b375_autospeak_sub", "b375_web", "b375_web_off", "b375_n1", "b375_n2", "b375_n3", "b375_n4", "b375_n5", "b375_n6", "b375_cam_in", "b375_gal_in"))
                assertTrue("$l $k", r.contains("name=\"$k\""))
        }
        assertEquals(6, UpdateNotes.RELEASES.first { it.version == "3.7.5" }.items.size)
    }
}
