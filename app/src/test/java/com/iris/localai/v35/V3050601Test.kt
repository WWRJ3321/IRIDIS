package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.task.TaskProgress
import com.iris.localai.ui.chat.AttachTrayStyle
import com.iris.localai.ui.chat.ComposerInline
import com.iris.localai.ui.chat.GlitchInput
import com.iris.localai.ui.chat.MenuCapsule
import com.iris.localai.ui.chat.ShareDraft
import com.iris.localai.ui.components.TitleLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.6 第 1 包（3050601）：12-13 代码审查 12 条的修复。 */
class V3050601Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        // 3.5.7 起不再是首位：只核对 3.5.6 那条还在、版本号没倒退
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050601)
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.6" }
        assertEquals("3.5.6", r.version)
        assertTrue(r.items.size in 1..3)
        assertTrue(r.items.all { it.tag == UpdateNotes.Tag.FIX && it.res != 0 })
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b356_n1", "b356_n2", "b356_n3", "b356_expand", "b356_collapse")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.6\n") in 0 until ch.indexOf("## 3.5.5\n"))
    }

    // 1 / 10：标题胶囊只在亲眼看到在跑的那一次结束时停留；进度未知不显示数字
    @Test fun titleLinger() {
        val run = TaskProgress.Task("model_load", TaskProgress.Kind.OTHER, "x", "m", 10, 100, serial = 7)
        val done = run.copy(phase = TaskProgress.Phase.DONE)
        assertTrue(TitleLoad.lingerOnFinish(7, done))
        assertTrue(TitleLoad.lingerOnFinish(7, run.copy(phase = TaskProgress.Phase.FAILED)))
        assertFalse(TitleLoad.lingerOnFinish(null, done))      // 进页面时槽里是旧的已完成任务：不闪
        assertFalse(TitleLoad.lingerOnFinish(6, done))         // 看到的是别的任务
        assertFalse(TitleLoad.lingerOnFinish(7, run))          // 还在跑
        assertFalse(TitleLoad.lingerOnFinish(7, null))
        assertNull(TitleLoad.percentText(-1))
        assertEquals("0%", TitleLoad.percentText(0))
        assertEquals("42%", TitleLoad.percentText(42))
        assertNull(TitleLoad.percentText(run.copy(total = 0).percent))
        val pill = src("ui/components/TitleLoadPill.kt")
        assertTrue(pill.contains("Modifier.weight(1f, fill = false)"))
        assertTrue(pill.contains("role = Role.Button") && pill.contains("onClickLabel ="))
        assertFalse(pill.contains("\"\$pct%\""))
    }

    // 2 / 8：抽屉收起不可点、不给读屏；耳朵状态跟着 open
    @Test fun trayHidden() {
        assertTrue(AttachTrayStyle.panelHidden(open = false, frac = 0f, dragging = false))
        assertTrue(AttachTrayStyle.panelHidden(open = true, frac = 0f, dragging = false))
        assertTrue(AttachTrayStyle.panelHidden(open = false, frac = 0.4f, dragging = false)) // 正在收回
        assertFalse(AttachTrayStyle.panelHidden(open = false, frac = 0.4f, dragging = true))
        assertFalse(AttachTrayStyle.panelHidden(open = true, frac = 1f, dragging = false))
        assertTrue(AttachTrayStyle.earHidden(open = true, frac = 1f))
        assertTrue(AttachTrayStyle.earHidden(open = false, frac = 0.6f))
        assertFalse(AttachTrayStyle.earHidden(open = false, frac = 0f))
        val t = src("ui/chat/ComposerAttachTray.kt")
        assertTrue(t.contains("clip = true") && t.contains("clearAndSetSemantics"))
        assertTrue(t.contains("stateDescription = I18n.s(if (open) R.string.chat_9db7a8 else R.string.chat_9c5850)"))
    }

    // 3 / 4 / 5：故障效果
    @Test fun glitch() {
        val w = GlitchInput.VoiceWindow()
        assertFalse(w.counts(1000))                     // 从没录过音
        assertTrue(w.update(true, 1000))                // 新一次听写
        assertTrue(w.counts(1000))
        assertFalse(w.update(false, 2000))
        assertTrue(w.counts(2000 + GlitchInput.AFTER_RECORDING_MS))
        assertFalse(w.counts(2001 + GlitchInput.AFTER_RECORDING_MS))
        assertFalse(w.update(false, 2500))              // 重复调不改停止时刻
        assertTrue(w.counts(2000 + GlitchInput.AFTER_RECORDING_MS))
        assertTrue(w.update(true, 9000) && !w.update(true, 9001))
        assertEquals("b", GlitchInput.plainChar(StringBuilder("abc"), 1))
        val g = src("ui/chat/ComposerGlitch.kt")
        assertFalse(g.contains("voiceUntil"))
        assertTrue(g.contains("from = g.last") && g.contains("fun reset()")) // 3.6.2：追踪线拿掉
    }

    // 7：文字区保底宽度
    @Test fun textMinWidth() {
        assertEquals(120, ComposerInline.TEXT_MIN_DP)
        assertEquals(400f - 56f - 120f, ComposerInline.startMaxDp(400f, 56f), 0f)
        assertEquals(0f, ComposerInline.startMaxDp(150f, 56f), 0f)
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("widthIn(min = ComposerInline.TEXT_MIN_DP.dp)"))
        assertTrue(c.contains("startCap.horizontalScroll(rememberScrollState())"))
    }

    // 9：分享接在草稿后面
    @Test fun shareAppends() {
        assertEquals("hi", ShareDraft.merge("", "hi"))
        assertEquals("draft\nhi", ShareDraft.merge("draft", "hi"))
        assertEquals("draft\nhi", ShareDraft.merge("draft\n\n", "hi"))
        assertEquals("draft", ShareDraft.merge("draft", "  "))
        val m = src("ui/MainActivity.kt")
        assertTrue(m.contains("getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()") && m.contains("chat.appendDraft(sharedText)"))
    }

    // 11 / 12：死代码与注释
    @Test fun deadCodeGone() {
        assertFalse(file("app/src/main/java/com/iris/localai/ui/chat/AttachToggle.kt").exists())
        assertEquals(
            listOf(MenuCapsule.Kind.INCOGNITO, MenuCapsule.Kind.EXPORT, MenuCapsule.Kind.CHAT_FILES, MenuCapsule.Kind.RENAME, MenuCapsule.Kind.DELETE) /* 3.7.0 加「本对话的文件」 */,
            MenuCapsule.Kind.values().filterNot { it.isTool }, // 3.5.7 加了工具段；对话段仍是这四个、没有 RECENT
        )
        assertEquals(listOf(true, false, false, false, false), MenuCapsule.entries(hasCurrent = false, incognito = false, busy = false).map { it.enabled })
        val logic = src("ui/chat/MenuCapsuleLogic.kt")
        assertFalse(logic.contains("MAX_RECENT") || logic.contains("最近 3 个对话"))
        assertFalse(src("ui/chat/MenuCapsule.kt").contains("areaW"))
        assertFalse(src("ui/chat/ChatScreen.kt").contains("remember(summaries, ui.conversation.id"))
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("ComposerTray.shownPx.intValue = 0"))
        assertFalse(c.contains("输入框背后左上角"))
    }
}
