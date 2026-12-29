package com.iris.localai.v40

import com.iris.localai.data.Attachment
import com.iris.localai.data.AttachmentKind
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.MessageVersions
import com.iris.localai.data.Role
import com.iris.localai.ui.chat.EditMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第7包（4000046）：改自己的消息时「编辑｜重发」切换；长按菜单改叫「编辑/重发」。 */
class V4000046Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun file(p: String) = File(root, p).readText()
    private fun src(p: String) = file("app/src/main/java/com/iris/localai/$p")

    private val pic = Attachment(name = "a.jpg", path = "/x/a.jpg", kind = AttachmentKind.IMAGE)
    private fun convo() = listOf(
        ChatMessage(id = "u1", role = Role.USER, content = "第一问"),
        ChatMessage(id = "a1", role = Role.ASSISTANT, content = "第一答"),
        ChatMessage(id = "u2", role = Role.USER, content = "看这张图", attachments = listOf(pic)),
        ChatMessage(id = "a2", role = Role.ASSISTANT, content = "第二答"),
        ChatMessage(id = "u3", role = Role.USER, content = "第三问"),
        ChatMessage(id = "a3", role = Role.ASSISTANT, content = "第三答"),
    )

    @Test fun editOnlyChangesThatText() {
        val old = convo()
        val next = MessageVersions.editTextOnly(old, "u1", "  改过的第一问 ")!!
        // 条数不变、顺序不变、只有 u1 的文字变了（去首尾空白）
        assertEquals(old.size, next.size)
        assertEquals(old.map { it.id }, next.map { it.id })
        assertEquals("改过的第一问", next[0].content)
        for (i in 1 until old.size) assertSame(old[i], next[i])
        // 不留版本、不当成重发（id、时间、版本都不动）
        assertEquals(old[0].copy(content = "改过的第一问"), next[0])
        assertTrue(next[0].versions.isEmpty())
    }

    @Test fun editKeepsAttachments() {
        val next = MessageVersions.editTextOnly(convo(), "u2", "换个说法")!!
        assertEquals("换个说法", next[2].content)
        assertEquals(listOf(pic), next[2].attachments)
        assertEquals(6, next.size)
    }

    @Test fun editRefusesBlankAndWrongTargets() {
        val old = convo()
        assertNull(MessageVersions.editTextOnly(old, "u1", "   "))
        assertNull(MessageVersions.editTextOnly(old, "u1", ""))
        assertNull(MessageVersions.editTextOnly(old, "a1", "改回复"))   // 回复走原来的原地改
        assertNull(MessageVersions.editTextOnly(old, "nope", "x"))
        assertSame(old, MessageVersions.editTextOnly(old, "u1", " 第一问 ")) // 没变：原样
    }

    @Test fun resendUnchanged() {
        // 重发照旧：从这条起截断，旧文字和后面的对话留作版本
        val old = convo()
        val next = MessageVersions.editUser(old, "u2", "重发的", now = 1L)!!
        assertEquals(3, next.size)
        assertEquals("重发的", next.last().content)
        assertEquals(2, MessageVersions.count(next.last()))
        assertEquals(listOf("a2", "u3", "a3"), next.last().versions[0].tail.map { it.id })
    }

    @Test fun vmEditDoesNotGenerate() {
        val vm = src("ui/chat/ChatViewModel.kt")
        val body = vm.substringAfter("fun editTextOnly(messageId: String, newText: String): Boolean {").substringBefore("\n    }\n")
        assertTrue(body.contains("MessageVersions.editTextOnly("))
        assertTrue(body.contains("persist()"))
        assertTrue(body.contains("busy() || newText.isBlank()"))
        assertFalse(body.contains("startReply"))
        assertFalse(body.contains("editAndResend"))
        // 重发仍生成
        assertTrue(vm.substringAfter("fun editAndResend(").substringBefore("\n    }\n").contains("startReply(Requester.CHAT)"))
    }

    @Test fun toggleDefaultsAndWiring() {
        assertEquals(EditMode.RESEND, EditMode.DEFAULT)
        assertEquals(EditMode.RESEND, EditMode.shown(editing = true, editingReply = false, mode = EditMode.RESEND))
        assertNull(EditMode.shown(editing = true, editingReply = true, mode = EditMode.EDIT))
        assertNull(EditMode.shown(editing = false, editingReply = false, mode = EditMode.EDIT))
        assertTrue(EditMode.checkIcon(EditMode.EDIT))
        assertFalse(EditMode.checkIcon(EditMode.RESEND))
        assertFalse(EditMode.checkIcon(null))
        val screen = src("ui/chat/ChatScreen.kt")
        // 发送：编辑 → editTextOnly；重发 → editAndResend
        assertTrue(screen.contains("else if (editMode == EditMode.EDIT) vm.editTextOnly(id, input) else vm.editAndResend(id, input)"))
        // 每次进编辑都回到默认（长按编辑、单击、改回复三处）
        assertTrue(Regex("editingId = m\\.id; editMode = EditMode\\.DEFAULT").findAll(screen).count() >= 3)
        assertTrue(screen.contains("onEditMode = { editMode = it }"))
        // 顶栏切换 + 发送键对勾与无障碍文字
        val composer = src("ui/chat/Composer.kt")
        assertTrue(composer.contains("EditModeToggle(mode, onEditMode)"))
        assertTrue(composer.contains("R.string.b707_save_edit") && composer.contains("R.string.b707_resend"))
        assertTrue(composer.contains("R.string.b707_mode_edit") && composer.contains("R.string.b707_mode_resend"))
        assertTrue(composer.contains("R.string.chat_2fb441")) // 顶栏仍是「编辑消息」
        val capsule = src("ui/chat/ComposerVoiceSkills.kt")
        assertTrue(capsule.contains("CHECK_FACE -> Icon(IrisIcons.Check"))
    }

    @Test fun strings() {
        val zh = file("app/src/main/res/values/strings.xml")
        assertTrue(zh.contains("<string name=\"b707_mode_edit\">编辑</string>"))
        assertTrue(zh.contains("<string name=\"b707_mode_resend\">重发</string>"))
        assertTrue(zh.contains("<string name=\"b707_save_edit\">保存修改</string>"))
        assertTrue(zh.contains("<string name=\"b707_resend\">重新发送</string>"))
        assertTrue(zh.contains("<string name=\"chat_27a36e\">编辑/重发</string>"))
        assertTrue(zh.contains("<string name=\"chat_2fb441\">编辑消息</string>"))
        assertTrue(file("app/src/main/res/values-en/strings.xml").contains("<string name=\"chat_27a36e\">Edit/Resend</string>"))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = file("app/src/main/res/$d/strings.xml")
            for (k in listOf("b707_mode_edit", "b707_mode_resend", "b707_save_edit", "b707_resend", "b701_n19")) assertTrue("$d $k", xml.contains("name=\"$k\""))
        }
        // 菜单条目仍用 chat_27a36e，顶栏用 chat_2fb441（不共用）
        assertTrue(src("ui/chat/MessageItem.kt").contains("IrisMenuItem(I18n.s(R.string.chat_27a36e), IrisIcons.Edit)"))
    }

    @Test fun version() {
        val g = file("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000046)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[78])?\"").containsMatchIn(g)) // Beta8 起放宽
        assertTrue(file("CHANGELOG.md").contains("4000046（Beta7 第7包）"))
        assertTrue(src("data/UpdateNotes.kt").contains("R.string.b701_n19"))
    }
}
