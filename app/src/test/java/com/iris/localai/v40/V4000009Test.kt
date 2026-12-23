package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.resources.LongTask
import com.iris.localai.ui.v4.ChristmasSnow
import com.iris.localai.ui.chat.DrawerStack
import com.iris.localai.ui.v4.WorkshopNav
import com.iris.localai.voice.DictationPolish
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 4.0.0 Beta2 第1包（4000009）：工坊（第二主页）、长任务模式、语音输入美化、六角雪花。 */
class V4000009Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun release() {
        // Beta3 起首位换成 Beta3；Beta2 那条仍在第二位
        assertEquals("4.0.0 Beta2", UpdateNotes.RELEASES[UpdateNotes.RELEASES.indexOfFirst { it.version == "4.0.0 Beta3" } + 1].version) // 按位置找，不随新版本移动
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            listOf("b402_n1", "b402_n4", "b402_lt_title", "b402_lt_paused", "b402_dp_title", "b402_ws", "b402_ws_u1p", "b402_ws_l6s", "b402_ws_card").forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) }
        }
    }

    @Test fun longTaskThresholds() {
        assertTrue(LongTask.shouldPause(42.5f, true, true))   // Beta4 第3包：43 → 42.5
        assertFalse(LongTask.shouldPause(42.4f, true, true))
        assertFalse(LongTask.shouldPause(45f, false, true))
        assertFalse(LongTask.shouldPause(45f, true, false))
        assertFalse(LongTask.shouldPause(Float.NaN, true, true))
        assertEquals(39.5f, LongTask.resumeAt(0), 0f)   // Beta4 第3包：40 → 39.5
        assertEquals(39.5f, LongTask.resumeAt(48), 0f)
        assertEquals(38f, LongTask.resumeAt(40), 0f)   // 终止温度 40 时得再低 2°C，不然一加载就被拒
        assertTrue(LongTask.canResume(39.5f, 0)); assertFalse(LongTask.canResume(40f, 0))
    }

    @Test fun longTaskCycle() {
        LongTask.enabled = true; LongTask.replyRunning = true; LongTask.cancel()
        assertNull(LongTask.check(42f, 0))
        assertTrue(LongTask.check(43.2f, 0) is LongTask.Event.Pause)
        LongTask.replyRunning = false
        assertNull(LongTask.check(41f, 0))
        assertNull(LongTask.check(39.8f, 0))
        assertTrue(LongTask.check(39.4f, 0) is LongTask.Event.Resume)
        assertFalse(LongTask.cooling)
        LongTask.enabled = false; assertNull(LongTask.check(50f, 0))
    }

    @Test fun closeThinking() {
        assertEquals("<think>abc\n</think>\n\n", LongTask.closeThinking("<think>abc"))
        assertEquals("<think>a</think>答", LongTask.closeThinking("<think>a</think>答"))
    }

    @Test fun continuationWired() {
        val r = src("app/src/main/java/com/iris/localai/ui/chat/ChatViewModelReply.kt")
        assertTrue(r.contains("LongTask.CONTINUE_PROMPT"))
        assertTrue(r.contains("if (viaAgent && cont == null)"))
        val app = src("app/src/main/java/com/iris/localai/IrisApp.kt")
        assertTrue(app.contains("lt.check(tc)"))
    }

    @Test fun dictationPolish() {
        assertEquals("我想去北京。", DictationPolish.polish("嗯我想我想去北京"))
        assertEquals("你吃饭了吗？", DictationPolish.polish("呃 你吃饭了吗"))
        assertEquals("今天天气很好，我们出去玩吧。", DictationPolish.polish("今天天气很好 我们出去玩吧"))
        assertEquals("哈哈哈太好笑了。", DictationPolish.polish("哈哈哈太好笑了"))
        assertEquals("我要去", DictationPolish.polish("我我我要去"))   // 不足 4 字不补句号
        assertEquals("hello world", DictationPolish.polish("hello world"))
        assertEquals("为什么天是蓝的？", DictationPolish.polish("为什么天是蓝的"))
        assertEquals("好的。", DictationPolish.polish("好的。"))
        assertEquals("嗯", DictationPolish.polish("嗯")) // Beta3：整句只有嗯 / 呃就保留
    }

    @Test fun workshopStack() {
        // RJ 16:15：不要左滑进工坊；侧边栏监控卡和工坊卡堆叠，上下滑换
        assertTrue(DrawerStack.flips(30f, 100f)); assertFalse(DrawerStack.flips(10f, 100f))
        assertTrue(DrawerStack.flips(5f, 100f, -2000f)); assertFalse(DrawerStack.flips(50f, 0f))
        assertEquals(1, DrawerStack.next(0)); assertEquals(0, DrawerStack.next(1))
        assertEquals(5, WorkshopNav.USEFUL.size); assertEquals(3, WorkshopNav.FUN.size); assertEquals(6, WorkshopNav.LESSONS.size)
        val main = src("app/src/main/java/com/iris/localai/ui/MainActivity.kt")
        assertFalse(main.contains("HomePager(")); assertTrue(main.contains("Route.WORKSHOP -> com.iris.localai.ui.v4.WorkshopScreen("))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/HistoryDrawer.kt").contains("MonitorWorkshopStack("))
    }

    @Test fun snowflakes() {
        val f = ChristmasSnow.flakes()
        val n = f.count { it.crystal }
        assertTrue("$n", n in 10..30)
        assertTrue(f.filter { it.crystal }.all { it.r >= 4.5f })
    }

    @Test fun tourPageSwitch() {
        val t = src("app/src/main/java/com/iris/localai/ui/tour/Tour.kt")
        assertTrue(t.contains("if (pageChange && !reduce) delay(TourLogic.PAGE_SLIDE_MS)"))
        assertTrue(t.contains("if (reduce || shown == null) null else rememberInfiniteTransition"))
        assertTrue(t.contains("if (hasHole) CompositingStrategy.Offscreen else CompositingStrategy.Auto"))
    }

    @Test fun liteRt021Component() {
        val s = com.iris.localai.components.Components.LITERT
        assertEquals("0.21.0", s.version)
        assertEquals(listOf("libLiteRt.so", "libLiteRtClGlAccelerator.so", "liblitertlm_jni.so"), s.files.map { it.name })
        assertEquals("components-4.0.1", com.iris.localai.components.Components.BRANCH)
        assertTrue(com.iris.localai.components.Components.isOldDir("litert-0.18.0", s))
        assertFalse(com.iris.localai.components.Components.isOldDir("litert-0.21.0", s))
        assertFalse(com.iris.localai.components.Components.isOldDir("voice-1.13.8", s))
        val g = src("app/build.gradle.kts")
        assertTrue(g.contains("\"**/libLiteRt.so\"") && g.contains("\"**/libLiteRtClGlAccelerator.so\""))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("ComponentUpdatePrompt()"))
    }
}
