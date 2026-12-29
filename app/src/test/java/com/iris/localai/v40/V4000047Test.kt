package com.iris.localai.v40

import com.iris.localai.ui.chat.ComposerCursor
import com.iris.localai.ui.chat.ComposerDraft
import com.iris.localai.ui.chat.ComposerInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第8包（4000047）：工坊点子预填后删光字，输入框撑高回不来；预填光标放末尾。 */
class V4000047Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun file(p: String) = File(root, p).readText()
    private fun src(p: String) = file("app/src/main/java/com/iris/localai/$p")
    private val dirs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @After fun reset() { ComposerCursor.caret = null; ComposerCursor.caretText = null }

    /** strings.xml 里的 \n 转成真的换行（同 aapt）。 */
    private fun prompt(dir: String, key: String): String =
        Regex("<string name=\"$key\">([^<]*)</string>").find(file("app/src/main/res/$dir/strings.xml"))!!.groupValues[1]
            .replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"")

    @Test fun leftoverLineBreaksCountAsEmpty() {
        // 删光「逐段解释这段代码在做什么：\n」看得见的字后剩下的
        assertEquals("", ComposerInput.settle("\n"))
        assertEquals("", ComposerInput.settle("\n\n"))
        assertEquals("", ComposerInput.settle("\r\n"))
        assertEquals("", ComposerInput.settle(" \n "))
        assertEquals("", ComposerInput.settle("\t"))
        // 看不见的字符
        assertEquals("", ComposerInput.settle("\u200B"))
        assertEquals("", ComposerInput.settle("\uFEFF\n"))
        assertEquals("", ComposerInput.settle("\u200D\u2060"))
        assertEquals("", ComposerInput.settle(""))
    }

    @Test fun realTextUntouched() {
        for (t in listOf("a", "逐段解释这段代码在做什么：\n", "第一行\n第二行", "\n代码", "x\u200B", " ", "   ")) {
            assertEquals(t, ComposerInput.settle(t))
        }
        // 多行字照样多行（高度随内容），删掉一行就少一行
        val two = "第一行\n第二行"
        assertEquals(2, ComposerInput.settle(two).lines().size)
        assertEquals(1, ComposerInput.settle(two.substringBefore('\n')).lines().size)
    }

    @Test fun prefillCaretAtEnd() {
        for (d in dirs) for (k in listOf("u1p", "u2p", "u3p", "u4p", "u5p", "f1p", "f2p", "f3p")) {
            val p = prompt(d, "b402_ws_$k")
            val t = ComposerDraft.fill("", p, append = false)
            assertEquals("$d $k", p, t) // 提示词原样（结尾换行保留）
            ComposerCursor.place(t, null)
            assertEquals("$d $k", t.length, ComposerCursor.caretFor(t))
        }
        // 「解释代码」带结尾换行：光标在换行后面（下一行等着贴代码）
        val u5 = prompt("values", "b402_ws_u5p")
        assertTrue(u5.endsWith("：\n"))
        ComposerCursor.place(u5, null)
        assertEquals(u5.length, ComposerCursor.caretFor(u5))
    }

    @Test fun staleCaretIgnored() {
        // 听写定稿时字没变 → 旧版 caret 不清，下一次预填光标就落在提示词中间
        ComposerCursor.place("你好", 1)
        val u5 = "逐段解释这段代码在做什么：\n"
        assertEquals(u5.length, ComposerCursor.caretFor(u5))
        // 给这段字定的光标照用（听写插在光标处）
        ComposerCursor.place("前插后", 2)
        assertEquals(2, ComposerCursor.caretFor("前插后"))
        ComposerCursor.place("短", 9)
        assertEquals(1, ComposerCursor.caretFor("短"))
    }

    @Test fun fillReplacesOrAppends() {
        // 预填整段换掉，原来残留的换行也一起换掉
        assertEquals("新的", ComposerDraft.fill("\n", "新的", append = false))
        assertEquals("新的", ComposerDraft.fill("旧草稿", "新的", append = false))
        // 分享接在后面；残留换行不算草稿
        assertEquals("分享", ComposerDraft.fill("\n", "分享", append = true))
        assertEquals("草稿\n分享", ComposerDraft.fill("草稿\n", "分享", append = true))
        assertEquals("", ComposerDraft.fill("", "\n", append = false))
    }

    @Test fun wiring() {
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("val kept = ComposerInput.settle(raw.text)"))
        assertTrue(c.contains("TextRange(ComposerCursor.caretFor(state.text))"))
        assertTrue(c.contains("if (!recording) ComposerInput.settle(state.text)"))
        val s = src("ui/chat/ChatScreen.kt")
        assertTrue(s.contains("val t = ComposerDraft.fill(input, it, vm.draftAppend); com.iris.localai.ui.chat.ComposerCursor.place(t, null); input = t"))
        assertFalse(s.contains("ComposerCursor.caret = "))
        // 工坊点子仍是放进输入框、不直接发
        assertTrue(src("ui/v4/Workshop.kt").contains("chat.setDraft(I18n.s(p)); onBack()"))
    }

    @Test fun version() {
        val g = file("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000047)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[78])?\"").containsMatchIn(g)) // Beta8 起放宽
        assertTrue(file("CHANGELOG.md").contains("4000047（Beta7 第8包）"))
        assertTrue(src("data/UpdateNotes.kt").contains("R.string.b701_n20"))
        for (d in dirs) assertTrue(d, file("app/src/main/res/$d/strings.xml").contains("name=\"b701_n20\""))
    }
}
