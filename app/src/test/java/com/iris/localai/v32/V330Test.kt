package com.iris.localai.v32

import com.iris.localai.data.UpdateCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.2.3 vc330：检查更新（解析 + 比较）、非商用语音包移除、侧栏去掉「模型」。 */
class V330Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    @Test fun normalize() {
        assertEquals("3.1.6", UpdateCheck.normalize("v3.1.6"))
        assertEquals("3.1.6", UpdateCheck.normalize("V3.1.6"))
        assertEquals("3.2.3", UpdateCheck.normalize("3.2.3-full"))
        assertEquals("3.2.3", UpdateCheck.normalize("3.2.3-compat"))
        assertEquals("3.2.3", UpdateCheck.normalize(" 3.2.3+5 "))
        assertTrue(UpdateCheck.isVersion("v3.3"))
        assertFalse(UpdateCheck.isVersion("latest"))
        assertFalse(UpdateCheck.isVersion(""))
    }

    @Test fun compareNumerically() {
        assertTrue(UpdateCheck.compare("3.10.0", "3.9.9") > 0)          // not string order
        assertEquals(0, UpdateCheck.compare("v3.2", "3.2.0"))
        assertTrue(UpdateCheck.compare("3.2.3", "3.2.4") < 0)
        assertTrue(UpdateCheck.isNewer("v3.2.4", "3.2.3-full"))
        assertTrue(UpdateCheck.isNewer("v4.0.0", "3.99.99"))
        assertFalse(UpdateCheck.isNewer("v3.2.3", "3.2.3-full"))
        assertFalse(UpdateCheck.isNewer("v3.1.6", "3.2.3-compat"))
        assertFalse(UpdateCheck.isNewer("nightly", "3.2.3"))
    }

    @Test fun parseGithubLatest() {
        val body = """{"url":"x","html_url":"https://github.com/WWRJ3321/IRIDIS/releases/tag/v3.3.0","tag_name":"v3.3.0","name":"IRIDIS 3.3.0","draft":false,"prerelease":false,"assets":[]}"""
        val r = UpdateCheck.parse(body)!!
        assertEquals("v3.3.0", r.tag); assertEquals("3.3.0", r.version)
        assertEquals("https://github.com/WWRJ3321/IRIDIS/releases/tag/v3.3.0", r.url)
        assertTrue(UpdateCheck.judge(r, "3.2.3-full") is UpdateCheck.Result.Newer)
        assertEquals(UpdateCheck.Result.UpToDate, UpdateCheck.judge(r, "3.3.0"))
        // no html_url → the releases page
        assertEquals(UpdateCheck.RELEASES, UpdateCheck.parse("""{"tag_name":"3.3.1"}""")!!.url)
        assertNull(UpdateCheck.parse("""{"tag_name":"v3.4.0","prerelease":true}"""))
        assertNull(UpdateCheck.parse("""{"message":"Not Found"}"""))
        assertNull(UpdateCheck.parse("not json"))
        assertTrue(UpdateCheck.judge(null, "3.2.3") is UpdateCheck.Result.Failed)
    }

    @Test fun autoOncePerDayAndSkip() {
        val day = UpdateCheck.AUTO_INTERVAL_MS
        assertTrue(UpdateCheck.autoDue(true, 0L, 1_000L))
        assertFalse(UpdateCheck.autoDue(false, 0L, 1_000L))
        assertFalse(UpdateCheck.autoDue(true, 10_000L, 10_000L + day - 1))
        assertTrue(UpdateCheck.autoDue(true, 10_000L, 10_000L + day))
        assertTrue(UpdateCheck.autoDue(true, 10_000L, 5_000L)) // clock moved back
        val newer = UpdateCheck.Result.Newer(UpdateCheck.Release("v3.3.0", "3.3.0", UpdateCheck.RELEASES))
        assertTrue(UpdateCheck.shouldPrompt(newer, ""))
        assertFalse(UpdateCheck.shouldPrompt(newer, "v3.3.0"))
        assertFalse(UpdateCheck.shouldPrompt(newer, "3.3.0"))
        assertTrue(UpdateCheck.shouldPrompt(newer, "v3.2.9"))
        assertFalse(UpdateCheck.shouldPrompt(UpdateCheck.Result.UpToDate, ""))
        assertFalse(UpdateCheck.shouldPrompt(UpdateCheck.Result.Failed("x"), ""))
        assertTrue(com.iris.localai.data.AppSettings().autoUpdateCheck)
    }

    @Test fun legacyCloneMigratesToZonos() {
        val V = com.iris.localai.ui.settings.VoiceChoice
        val s = com.iris.localai.data.AppSettings(cloneVoiceId = "abc", ttsPack = "kokoro-int8-multi-lang-v1_1")
        val z = V.migrateLegacyClone(s, cloneExists = true, zonosInstalled = true)
        assertEquals("zonos3-mini-q8", z.ttsPack); assertEquals("abc", z.zonosClone); assertEquals("", z.cloneVoiceId)
        val gone = V.migrateLegacyClone(s, cloneExists = true, zonosInstalled = false)
        assertEquals("", gone.cloneVoiceId); assertEquals("kokoro-int8-multi-lang-v1_1", gone.ttsPack)
        assertEquals("", V.migrateLegacyClone(s, cloneExists = false, zonosInstalled = true).cloneVoiceId)
        val none = com.iris.localai.data.AppSettings()
        assertEquals(none, V.migrateLegacyClone(none, cloneExists = true, zonosInstalled = true))
    }

    @Test fun removedPacksAreGone() {
        val P = com.iris.localai.voice.VoicePack
        for (id in P.REMOVED_IDS) assertNull(id, P.byId(id))        // old ids in settings → null, never a crash
        assertEquals(listOf(com.iris.localai.voice.VoiceKind.ASR, com.iris.localai.voice.VoiceKind.TTS), com.iris.localai.voice.VoiceKind.entries.toList())
        for (id in P.REMOVED_IDS) assertFalse(File("app/src/main/assets/voice/$id.json").exists() || File("src/main/assets/voice/$id.json").exists())
        val speech = root("app/src/main/java/com/iris/localai/voice/SpeechEngines.kt")
        assertFalse(speech.contains("ZipVoice") || speech.contains("xiao_ya") || speech.contains("model-steps-3"))
        val about = root("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt")
        assertFalse(about.contains("\"ZipVoice\" to") || about.contains("\"Matcha baker\" to") || about.contains("\"Piper xiao_ya\" to"))
    }

    @Test fun drawerHasNoModelsButton() {
        val d = root("app/src/main/java/com/iris/localai/ui/chat/HistoryDrawer.kt")
        assertFalse(d.contains("DrawerNavText.MODELS"))
        assertFalse(d.contains("onModels"))
        assertTrue(d.contains("tourTarget(TourId.DRAWER_NAV)"))
        for (dir in listOf("values", "values-zh-rTW")) {
            val x = root("app/src/main/res/$dir/strings.xml")
            val b = Regex("name=\"tour253_drawer_b\">([^<]*)<").find(x)!!.groupValues[1]
            assertFalse(dir, b.startsWith("模型"))
        }
    }
}
