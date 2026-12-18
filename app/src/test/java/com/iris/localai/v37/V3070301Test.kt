package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.ModelOverrides
import com.iris.localai.data.SemanticPad
import com.iris.localai.data.UpdateNotes
import com.iris.localai.data.retired373
import com.iris.localai.ui.chat.LiveParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.3（3070301，RJ 12-18 19:43「先砍功能」）：冷门参数去掉并回到默认、智能体工具收起、提示词 / 更新历史归位、去多余小字。 */
class V3070301Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun retiredValuesGoBackToDefault() {
        val d = AppSettings()
        val old = d.copy(
            minP = 0.2f, repeatLastN = 256, presencePenalty = 0.6f, frequencyPenalty = 0.4f, seed = 42, thinkingBudget = 512,
            chatDefaultModelFile = "a.gguf", agentDefaultModelFile = "b.gguf", visionSide = 1024, temperature = 0.9f,
        )
        val r = old.retired373()
        assertEquals(d.minP, r.minP, 0f); assertEquals(d.repeatLastN, r.repeatLastN)
        assertEquals(d.presencePenalty, r.presencePenalty, 0f); assertEquals(d.frequencyPenalty, r.frequencyPenalty, 0f)
        assertEquals(-1, r.seed); assertEquals(d.thinkingBudget, r.thinkingBudget)
        assertEquals("", r.chatDefaultModelFile); assertEquals("", r.agentDefaultModelFile); assertEquals(512, r.visionSide)
        assertEquals(0.9f, r.temperature, 0f) // 还能调的不动
        // 只在读设置时作废；sanitized（API 每次请求也走它）不动这些值
        assertTrue(src("data/SettingsRepository.kt").contains("?.migrated()\n        ?.retired373()\n        ?.sanitized()"))
    }

    @Test fun perModelOverridesDropped() {
        val o = ModelOverrides(minP = 0.1f, repeatLastN = 128, presencePenalty = 0.3f, frequencyPenalty = 0.2f, seed = 7, temperature = 0.5f).sanitized()
        assertNull(o.minP); assertNull(o.repeatLastN); assertNull(o.presencePenalty); assertNull(o.frequencyPenalty); assertNull(o.seed)
        assertEquals(0.5f, o.temperature!!, 0f)
    }

    @Test fun padNoLongerTouchesRetired() {
        val m = SemanticPad.GLOBAL_MASK
        assertFalse(m.minP); assertFalse(m.repeatLastN); assertFalse(m.presence); assertTrue(m.repeatPenalty)
        val s = AppSettings()
        val (_, p) = SemanticPad.map(1f, 1f)
        val n = SemanticPad.apply(s, p)
        assertEquals(p.temperature, n.temperature, 0f); assertEquals(p.repeatPenalty, n.repeatPenalty, 0f)
        assertEquals(s.minP, n.minP, 0f); assertEquals(s.repeatLastN, n.repeatLastN); assertEquals(s.presencePenalty, n.presencePenalty, 0f)
        // 板子中心仍认得默认值
        assertTrue(SemanticPad.invert(SemanticPad.of(AppSettings()), m) != null)
    }

    @Test fun liveParamsNoMinP() {
        assertFalse(LiveParams.Param.MIN_P in LiveParams.shown(remote = false, minP = true))
        assertTrue(LiveParams.Param.REPEAT_PENALTY in LiveParams.shown(remote = false))
    }

    @Test fun settingsPagesTrimmed() {
        val st = src("ui/settings/SettingsScreens.kt")
        for (gone in listOf("SliderRow(\"Min-P\"", "R.string.settings_e4596e", "R.string.settings_8f9adc", "R.string.settings_4de5f1",
            "R.string.settings_8d2639", "R.string.settings_1727e1", "ModeDefaultModelRow", "VisionQualityRow", "R.string.settings_69a45f"))
            assertFalse(gone, st.contains(gone))
        // 自定义指令 → 提示词页；更新历史 → 关于页
        assertFalse(st.contains("R.string.settings_fba64a"))
        assertTrue(src("ui/prompts/PromptsPage.kt").contains("R.string.settings_fba64a"))
        val about = st.substring(st.indexOf("fun AboutPage("))
        assertTrue(about.contains("R.string.v255_notes_history"))
        val home = st.substring(st.indexOf("fun SettingsHome("), st.indexOf("fun SettingsHome(") + 6000)
        assertFalse(home.contains("R.string.v255_notes_history)"))
        // 性能浮窗只剩开发者选项一处
        assertEquals(1, Regex("copy\\(perfOverlay = on\\)").findAll(st).count())
        val ms = src("ui/models/ModelConfigSheet.kt")
        for (gone in listOf("OvSlider(\"Min-P\"", "editSeed", "R.string.settings_e4596e", "R.string.settings_8f9adc")) assertFalse(gone, ms.contains(gone))
        // 多余小字
        for (k in listOf("settings_b6c8f1", "settings_1a7844", "v316_autothreads_sub", "settings_18c5b3", "splash351_sub", "settings_c5c770", "settings_3666d0"))
            assertFalse(k, st.contains("subtitle = I18n.s(R.string.$k)"))
    }

    @Test fun agentToolsCollapsed() {
        val a = src("ui/agent/AgentSettingsPage.kt")
        assertFalse(a.contains("AdvancedFold(\"agent-mode\")"))
        assertFalse(a.contains("private fun ToolRow("))
        assertTrue(a.contains("R.string.b373_tool_perm") && a.contains("R.string.b373_tool_each"))
        assertTrue(a.contains("fun withAllAllowed("))
    }

    @Test fun stringsAndNotes() {
        for (l in LANGS) {
            val r = res("$l/strings.xml")
            for (k in listOf("b373_tool_perm", "b373_tool_ask", "b373_tool_allow", "b373_tool_each", "b373_tool_each_sub", "b373_n1", "b373_n2", "b373_n3", "b373_n4"))
                assertTrue("$l $k", r.contains("name=\"$k\""))
        }
        assertEquals("3.7.3", UpdateNotes.RELEASES.first().version)
        assertEquals(4, UpdateNotes.RELEASES.first().items.size)
    }
}
