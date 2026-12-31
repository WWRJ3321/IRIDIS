package com.iris.localai.v36

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.HomeMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.1 第 1 包（3060101）：动态主页标志 + 打字机问候。 */
class V3060101Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (30[67]|400)\\d{4}").containsMatchIn(g)) // 3.6.2 起不再是第一条；3.7.0 放宽
        val r = UpdateNotes.RELEASES.first { it.version == "3.6.1" }
        assertTrue(r.items.all { it.res != 0 })
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b361_n1", "b361_n2")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.6.1\n") in 0 until ch.indexOf("## 3.6.0\n"))
    }

    @Test fun typewriterPacing() {
        val s = "你好，今天"
        assertEquals(0, HomeMotion.visible(s, 0))
        assertEquals(0, HomeMotion.visible(s, HomeMotion.START_DELAY_MS + HomeMotion.CHAR_MS - 1))
        assertEquals(1, HomeMotion.visible(s, HomeMotion.START_DELAY_MS + HomeMotion.CHAR_MS))
        // 逗号后多停：第 4 个字比没有停顿时晚
        val t3 = HomeMotion.START_DELAY_MS + HomeMotion.CHAR_MS * 3
        assertEquals(3, HomeMotion.visible(s, t3))
        assertEquals(3, HomeMotion.visible(s, t3 + HomeMotion.CHAR_MS))
        assertEquals(s.length, HomeMotion.visible(s, HomeMotion.duration(s)))
        assertEquals(s.length, HomeMotion.visible(s, 99_999))
        assertEquals(HomeMotion.START_DELAY_MS + HomeMotion.CHAR_MS * 5 + HomeMotion.PUNCT_PAUSE_MS, HomeMotion.duration(s))
    }

    @Test fun caretBlinksThenGoes() {
        val s = "Hi"
        assertTrue(HomeMotion.caret(s, 0))
        val d = HomeMotion.duration(s)
        assertFalse(HomeMotion.caret(s, d))
        assertTrue(HomeMotion.caret(s, d + HomeMotion.CARET_BLINK_MS))
        assertFalse(HomeMotion.caret(s, d + HomeMotion.CARET_BLINK_MS * 2 * HomeMotion.CARET_BLINKS + 1))
    }

    @Test fun wired() {
        val p = src("ui/chat/ChatScreenParts.kt")
        assertTrue(p.contains("TypewriterGreeting(HomeMotion.line(greet, idle, tick, lineSeed, poke))")) // 3.7.2 问候轮换
        assertTrue(p.contains("getCursorRect"))
        assertTrue(p.contains("repeat(HomeMotion.FLOAT_CYCLES)"))
        assertTrue(p.contains("squish.snapTo(HomeMotion.SQUISH)"))
        assertTrue(p.contains("SplashHandoff.active"))
    }
}
