package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.task.TaskProgress
import com.iris.localai.ui.chat.GlitchInput
import com.iris.localai.ui.chat.MenuCapsule
import com.iris.localai.ui.components.TitleLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.5 第 1 包（3050501）：故障输入（I-057）、标题胶囊显示加载（I-058）、☰ 一条（I-059）。 */
class V3050501Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(g.contains("versionName = \"3.5.5\""))
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050501)
        assertEquals("3.5.5", UpdateNotes.RELEASES.first().version)
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            for (i in 1..3) assertTrue("$d b355_n$i", root("app/src/main/res/$d/strings.xml").contains("name=\"b355_n$i\""))
    }

    @Test fun glitchLogic() {
        assertEquals(5 until 8, GlitchInput.newRange("hello", "hello wo".substring(0, 8)))
        assertNull(GlitchInput.newRange("hello", "hell"))
        assertNull(GlitchInput.newRange("abc", "abc"))
        assertEquals(2 until 4, GlitchInput.newRange("abX", "abYZ"))
        val long = "x".repeat(40)
        assertEquals(40 - GlitchInput.MAX_CHARS until 40, GlitchInput.newRange("", long))
        assertEquals(0f, GlitchInput.glyphAlpha(0.2f)); assertEquals(1f, GlitchInput.glyphAlpha(1f))
        assertEquals(1f, GlitchInput.overlayAlpha(0.3f)); assertEquals(0f, GlitchInput.overlayAlpha(1f))
        assertEquals("x: 12 y: 34", GlitchInput.label(12, 34))
        for (f in 0..20) assertTrue(GlitchInput.cellKind(7, 3, f) in 0..2)
        assertEquals(0f, GlitchInput.jitter(7, 3, 5, 1f, 10f))
        val composer = src("ui/chat/Composer.kt")
        assertTrue(composer.contains("rememberGlitch(state.text, typedText, voice = recording, enabled = !reduce)"))
        assertTrue(composer.contains("visualTransformation = glitchTransformation(glitch)") && composer.contains("glitchOverlay(glitch"))
    }

    @Test fun titleLoad() {
        val t = TaskProgress.Task("model_load", TaskProgress.Kind.OTHER, "x", "m", 10, 100)
        assertEquals(TitleLoad.State.TITLE, TitleLoad.state(null, false))
        assertEquals(TitleLoad.State.LOADING, TitleLoad.state(t, false))
        assertEquals(TitleLoad.State.DONE, TitleLoad.state(t.copy(phase = TaskProgress.Phase.DONE), true))
        assertEquals(TitleLoad.State.FAILED, TitleLoad.state(t.copy(phase = TaskProgress.Phase.FAILED), true))
        assertEquals(TitleLoad.State.TITLE, TitleLoad.state(t.copy(phase = TaskProgress.Phase.DONE), false))
        assertEquals(TitleLoad.State.TITLE, TitleLoad.state(t.copy(phase = TaskProgress.Phase.STOPPED), true))
        assertTrue(src("ui/components/Kit.kt").contains("TitleLoadPill(title"))
        // 加载不再上黑岛（所有页面）
        assertTrue(src("ui/MainActivity.kt").contains("            add(com.iris.localai.task.TaskProgress.Kind.OTHER)"))
    }

    @Test fun menuStrip() {
        assertEquals(52, MenuCapsule.WIDTH_DP)
        val chat = src("ui/chat/ChatScreen.kt")
        assertFalse(chat.contains("MenuCapsule.recent(summaries, ui.conversation.id),"))
        val ui = src("ui/chat/MenuCapsule.kt")
        assertTrue(ui.contains("semantics { contentDescription = label }"))
    }
}
