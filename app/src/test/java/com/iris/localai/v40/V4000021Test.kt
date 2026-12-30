package com.iris.localai.v40

import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.web.SearchProvider
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.resources.LongTask
import com.iris.localai.util.io.BackgroundGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta4 第 3 包（4000021）：设置页精简、长任务 42.5/39.5°C、雪层 z 序。 */
class V4000021Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun main(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000021) // 第4包：放宽
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        val items = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items
        assertTrue(items.any { it.text.contains("42.5°C") && it.text.contains("39.5°C") })
        assertTrue(items.any { it.text.startsWith("圣诞雪") })
        assertFalse(items.any { it.text.contains("未测试") })
        LANGS.forEach { l -> listOf("b406_n1", "b406_n2", "b406_n3").forEach { k -> assertTrue("$l $k", value(l, k) != null) } }
        listOf("b406_n1", "b406_n2", "b406_n3").forEach { k -> assertTrue(k, items.any { it.text == value("values", k) }) }
    }

    // 1. 后台运行那一行：已允许就隐藏，回到页面重查
    @Test fun backgroundRowHidesWhenExempt() {
        assertTrue(BackgroundGuard.showExemptRow(backgroundGeneration = true, exempt = false))
        assertFalse(BackgroundGuard.showExemptRow(backgroundGeneration = true, exempt = true))
        assertFalse(BackgroundGuard.showExemptRow(backgroundGeneration = false, exempt = false))
        val perf = main("ui/settings/SettingsScreens.kt").substringAfter("fun PerformancePage").substringBefore("fun AboutPage")
        assertTrue(perf.contains("Fold(BackgroundGuard.showExemptRow(s.backgroundGeneration, exempt))"))
        assertTrue(perf.contains("LifecycleResumeEffect(Unit)") && perf.contains("exempt = BackgroundGuard.isExempt(context)"))
    }

    // 2. 生成页：没有深度思考开关，保留思考默认折叠；加载选项不再折叠
    @Test fun generationPage() {
        val gen = main("ui/settings/SettingsScreens.kt").substringAfter("fun GenerationPage").substringBefore("fun DevContextMemoryPage")
        assertFalse(gen.contains("deepThinking = on"))
        assertFalse(gen.contains("R.string.models_1d878d"))
        assertTrue(gen.contains("foldThinkingByDefault = on"))
        assertFalse(gen.contains("AdvancedFold(\"load\""))
        assertTrue(gen.contains("Flash Attention") && gen.contains("warmup = on"))
        // 对话页输入框的快捷开关还在
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt").contains("deepThinking") ||
            File(root, "app/src/main/java/com/iris/localai/ui/chat").listFiles()!!.any { it.readText().contains("deepThinking") })
    }

    // 3. 长任务 42.5 / 39.5
    @Test fun longTaskThresholds() {
        assertEquals(42.5f, LongTask.PAUSE_C, 0f)
        assertEquals(39.5f, LongTask.RESUME_C, 0f)
        assertTrue(LongTask.shouldPause(42.5f, true, true))
        assertFalse(LongTask.shouldPause(42.4f, true, true))
        assertTrue(LongTask.canResume(39.5f, 0)); assertFalse(LongTask.canResume(39.6f, 0))
        assertEquals(37f, LongTask.resumeAt(39), 0f)
        LANGS.forEach { l ->
            val v = value(l, "b402_lt_sub")!!
            assertTrue(l, v.contains("42.5") || v.contains("42,5")); assertTrue(l, v.contains("39.5") || v.contains("39,5"))
            assertFalse(l, Regex("(?<![\\d.,])43(?![\\d.,])").containsMatchIn(v))
        }
    }

    // 4. 智能体页：说明精简、去掉自建搜索，旧值安全回落
    @Test fun agentTextsShort() {
        for (k in listOf("agent_0413be", "agent_96cd4a", "agent_2696c0", "agent_fd59e1", "agent_7e9e37", "agent_0a2fb8", "agent_add6ac"))
            assertTrue(k, value("values", k)!!.length <= 24)
        LANGS.forEach { l -> assertTrue(l, value(l, "agent_2696c0")!!.contains("IRIDIS GUI")) }
        LANGS.forEach { l -> assertFalse(l, value(l, "agent_add6ac")!!.contains("SearXNG")) }
    }

    @Test fun selfHostedSearchRemoved() {
        assertEquals(listOf(SearchProvider.GOOGLE_BROWSER, SearchProvider.BING_BROWSER), SearchProvider.LISTED)
        assertFalse(SearchProvider.SEARXNG in SearchProvider.LISTED)
        // 旧值读得出来，生效按默认
        assertEquals(SearchProvider.SEARXNG, SearchProvider.parse("SEARXNG"))
        assertEquals(SearchProvider.DEFAULT, SearchProvider.effective(SearchProvider.SEARXNG))
        assertEquals(SearchProvider.GOOGLE_BROWSER, SearchProvider.shownAs(SearchProvider.SEARXNG))
        assertEquals(SearchProvider.BING_BROWSER, SearchProvider.shownAs(SearchProvider.BING_BROWSER))
        val old = AgentSettings(searchProvider = "SEARXNG", searchProviderChosen = true, searxUrl = "https://s.example")
        assertEquals(SearchProvider.DEFAULT, old.search)
        val m = old.migrated()
        assertEquals(SearchProvider.DEFAULT.name, m.searchProvider)
        assertEquals("https://s.example", m.searxUrl)   // 留着不用，无害
        // 其他选过的不动
        assertEquals("BING_BROWSER", AgentSettings(searchProvider = "BING_BROWSER", searchProviderChosen = true).migrated().searchProvider)
        assertEquals(SearchProvider.DEFAULT, AgentSettings(searchProvider = "garbage").search)
        val ui = main("ui/agent/AgentExtras.kt")
        assertFalse(ui.contains("SearchProvider.SEARXNG") || ui.contains("R.string.agent_a31d9b"))
    }

    // 5. 雪层：在对话页内容里，顶栏 / 输入框之前画（在它们下面），抽屉包在外面
    @Test fun snowLayerOrder() {
        val ma = main("ui/MainActivity.kt")
        assertFalse(ma.contains("ChristmasSnowOverlay("))
        assertTrue(ma.contains("SnowGate.on = snowOn"))
        val chat = main("ui/chat/ChatScreen.kt")
        val snow = chat.indexOf("ChristmasSnowOverlay(")
        assertTrue(snow > 0)
        assertTrue(chat.indexOf("ModalNavigationDrawer(") in 0 until snow)
        assertTrue(snow < chat.indexOf("// ---- Top bar"))
        assertTrue(snow < chat.indexOf("                Composer(\n"))
        assertTrue(snow > chat.indexOf("// ---- Message list"))
        assertTrue(chat.substring(snow - 400, snow).contains("SnowGate") || chat.substring(snow, snow + 200).contains("SnowGate.on"))
    }
}
