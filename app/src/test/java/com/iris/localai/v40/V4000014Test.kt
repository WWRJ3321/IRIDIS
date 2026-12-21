package com.iris.localai.v40

import com.iris.localai.components.MissingRules
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.TextPolish
import com.iris.localai.ui.v4.V4YearEgg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 4.0.0 Beta3 第 1 包（4000014）：语音输入整理成句（润色）、缺组件弹窗一键下载、2027 V4 彩蛋。 */
class V4000014Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun release() {
        assertEquals("4.0.0 Beta3", UpdateNotes.RELEASES.first().version)
        assertTrue(src("app/build.gradle.kts").contains("versionName = \"4.0.0 Beta3\""))
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            listOf("b403_n1", "b403_n2", "b403_n3", "b403_cmp_need_msg", "b403_egg_title", "v4i_h6").forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) }
        }
    }

    @Test fun dictationPolish() {
        assertEquals("今天天气很好。", TextPolish.clean("<think>想一想</think>\n整理后：「今天天气很好。」"))
        assertEquals("Hello there.", TextPolish.clean("\"Hello there.\""))
        assertEquals("他说「好」然后走了", TextPolish.clean("他说「好」然后走了"))
        assertNull(TextPolish.clean("  <think>x</think> "))
        assertTrue(TextPolish.accepts("买两个鸡缸")); assertFalse(TextPolish.accepts("好的")); assertFalse(TextPolish.accepts("字".repeat(301)))
        assertTrue(TextPolish.SYSTEM.contains("# 规则") && TextPolish.SYSTEM.contains("鸡缸"))
        assertEquals(48, TextPolish.maxTokens("")); assertEquals(512, TextPolish.maxTokens("x".repeat(1000)))
        assertTrue(TextPolish.plausible("买两个鸡缸", "买两个鸡蛋。")); assertFalse(TextPolish.plausible("鸡缸", "鸡蛋是一种常见食材，富含蛋白质。"))
        // 只用已加载的模型：VM 里不调 load；＋ 菜单的润色已删
        val vm = src("app/src/main/java/com/iris/localai/ui/chat/ChatViewModel.kt")
        assertTrue(vm.contains("if (c.engine.state.value !is EngineState.Ready) return false"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/chat/Composer.kt").contains("onPolish"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt").contains("vm.polishDictation(raw) { out -> if (input == setTo)"))
    }

    @Test fun missingComponentPrompt() {
        assertTrue(MissingRules.shouldAsk(dismissedThisRun = false, downloading = false))
        assertFalse(MissingRules.shouldAsk(dismissedThisRun = true, downloading = false))
        assertFalse(MissingRules.shouldAsk(dismissedThisRun = false, downloading = true))
        val c = src("app/src/main/java/com/iris/localai/components/Components.kt")
        assertTrue(c.contains("{ askMissing(Id.LITERT); return MISSING_LITERT }") && c.contains("{ askMissing(Id.VOICE); return MISSING_VOICE }"))
        assertTrue(src("app/src/main/java/com/iris/localai/engine/llama/LlamaHtp.kt").contains("askMissing(com.iris.localai.components.Components.Id.NPU)"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("ComponentMissingPrompt()"))
    }

    @Test fun yearEgg() {
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2026, 12, 31), "4.0.0 Beta3-full", false))
        assertTrue(V4YearEgg.shouldShow(LocalDate.of(2027, 1, 1), "4.0.0-full", false))
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2027, 3, 1), "4.0.2-full", true))
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2027, 3, 1), "5.0.0-full", false))
    }
}
