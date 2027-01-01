package com.iris.localai.v40

import com.iris.localai.data.ChatMessage
import com.iris.localai.data.MessageVersions
import com.iris.localai.data.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.2 第2包（4000202）：#43 从中间重新生成 + 死代码清理。 */
class V4000202Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p)

    @Test fun regenerateFromMiddle() {
        val u1 = ChatMessage(role = Role.USER, content = "一")
        val a1 = ChatMessage(role = Role.ASSISTANT, content = "答一")
        val u2 = ChatMessage(role = Role.USER, content = "二")
        val a2 = ChatMessage(role = Role.ASSISTANT, content = "答二")
        val msgs = listOf(u1, a1, u2, a2)
        val next = MessageVersions.regenerateFrom(msgs, a1.id)!!
        assertEquals(1, next.size)
        assertEquals("一", next[0].content)
        assertEquals(2, MessageVersions.count(next[0]))
        assertEquals(1, MessageVersions.active(next[0]))
        // 旧版本带着后面的整段对话
        assertEquals(listOf(a1.id, u2.id, a2.id), next[0].versions[0].tail.map { it.id })
        // 切回旧版本，原对话回来
        val back = MessageVersions.switchTo(next, next[0].id, 0)!!
        assertEquals(listOf("一", "答一", "二", "答二"), back.map { it.content })
        assertNull(MessageVersions.regenerateFrom(msgs, u1.id))
        assertNull(MessageVersions.regenerateFrom(listOf(a1), a1.id))
    }

    @Test fun wiring() {
        val m = "app/src/main/java/com/iris/localai/"
        assertTrue(src(m + "ui/chat/ChatScreen.kt").readText().contains("onRegenerate = { vm.regenerateAt(m.id) }"))
        assertTrue(src(m + "ui/chat/MessageItem.kt").readText().contains("if (!isLast) IrisMenuItem(I18n.s(R.string.r402_regen_here)"))
        assertTrue(src(m + "ui/chat/ChatViewModel.kt").readText().contains("fun regenerateAt(assistantId: String)"))
        listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es").forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml").readText()
            assertTrue(l, s.contains("name=\"r402_regen_here\"") && s.contains("name=\"r402_n4\""))
            assertFalse(l, s.contains("name=\"b701_reuse_title\"") || s.contains("name=\"agent_eb0217\""))
        }
        assertFalse(src(m + "ui/chat/ClipSuggest.kt").exists())
        assertFalse(src(m + "agent/gui/OcrDiff.kt").exists())
        assertFalse(src("app/build.gradle.kts").readText().contains("ui.tooling"))
    }
}
