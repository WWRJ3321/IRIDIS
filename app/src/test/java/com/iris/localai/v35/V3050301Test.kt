package com.iris.localai.v35

import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.AdrenoKv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.3 第 1 包（3050301）：开屏跟深色、音色/打断移出高级、来源折叠、南北阁 4.3、高通 GPU 用 F16 KV。 */
class V3050301Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050301)
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.3" }
        assertEquals("3.5.3", r.version); assertTrue(r.items.size in 1..5)
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            for (i in 1..5) assertTrue("$d b353_n$i", res("$d/strings.xml").contains("name=\"b353_n$i\""))
    }

    @Test fun splashFollowsDark() {
        assertTrue(res("values-night/themes.xml").contains("<color name=\"splash_background\">#FF000000</color>"))
        assertTrue(res("values/themes.xml").contains("<color name=\"splash_background\">#FFFFFFFF</color>"))
        val s = src("ui/splash/IridisSplash.kt")
        assertTrue(s.contains("iris.isDark") && s.contains("drawRect(backdrop"))
    }

    @Test fun voiceAdvancedUnfolded() {
        val v = src("ui/settings/VoiceAndApiPages.kt")
        assertFalse(v.contains("\"voice-adv\""))
        assertTrue(v.indexOf("settings_966b10") < v.indexOf("CustomTtsSection(vm)"))
        assertTrue(v.contains("bargeInSensitivity"))
    }

    @Test fun sourcesFold() {
        val m = src("ui/chat/MessageItem.kt")
        assertTrue(m.contains("private fun SourceFold(") && m.contains("rememberSaveable { mutableStateOf(false) }"))
        assertEquals(3, Regex("SourceFold\\(").findAll(m).count()) // 定义 + 网页 + 知识库
    }

    @Test fun nanbeige43() {
        val it = RecommendedCatalog.ITEMS.first { it.id == RecommendedCatalog.NANBEIGE43_REPO + "#Q4_K_M" }
        assertEquals(2_793_675_360L, it.sizeBytes)
        assertEquals("Nanbeige 4.3 3B", it.name)
        assertTrue(src("data/DownloadSources.kt").contains("\"Nanbeige/Nanbeige4.3-3B-GGUF\""))
    }

    @Test fun adrenoKv() {
        assertEquals(0, AdrenoKv.effective(flash = true, kvType = 1, gpu = true, npu = false, qualcomm = true))
        assertEquals(0, AdrenoKv.effective(flash = true, kvType = 2, gpu = true, npu = false, qualcomm = true))
        assertEquals(1, AdrenoKv.effective(flash = true, kvType = 1, gpu = false, npu = false, qualcomm = true))
        assertEquals(2, AdrenoKv.effective(flash = true, kvType = 2, gpu = true, npu = false, qualcomm = false))
        assertEquals(1, AdrenoKv.effective(flash = true, kvType = 1, gpu = true, npu = true, qualcomm = true))
        assertEquals(0, AdrenoKv.effective(flash = false, kvType = 2, gpu = false, npu = false, qualcomm = false))
    }
}
