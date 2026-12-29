package com.iris.localai.v40

import com.iris.localai.ui.chat.EditDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第6包（4000045，#43）：单击自己的消息 = 编辑后重新发送、退出编辑放回草稿、长按菜单去掉「记住这条」。 */
class V4000045Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun file(p: String) = File(root, p).readText()
    private fun src(p: String) = file("app/src/main/java/com/iris/localai/$p")

    @Test fun tapGoesToEdit() {
        // 空闲时单击进编辑；生成中不进；已经在改这条不覆盖；在改别的消息时可切过来
        assertTrue(EditDraft.tapEdits(generating = false, editingId = null, messageId = "a"))
        assertFalse(EditDraft.tapEdits(generating = true, editingId = null, messageId = "a"))
        assertFalse(EditDraft.tapEdits(generating = false, editingId = "a", messageId = "a"))
        assertTrue(EditDraft.tapEdits(generating = false, editingId = "b", messageId = "a"))
        // 气泡单击接到 onTap，长按仍开菜单
        val item = src("ui/chat/MessageItem.kt")
        val user = item.substringAfter("fun UserMessage(").substringBefore("\n}\n")
        assertTrue(user.contains("onClick = { onTap?.invoke() }, onLongClick = {"))
        assertTrue(user.contains("menu = true"))
        // ChatScreen：单击和长按「编辑」走同一套（收草稿 → editingId → 填内容 → 聚焦）
        val screen = src("ui/chat/ChatScreen.kt")
        val tap = screen.substringAfter("onTap = if (EditDraft.tapEdits(ui.isGenerating, editingId, m.id)) ({").substringBefore("}) else null")
        // 第7包：进编辑时顺带把「编辑｜重发」回到默认
        assertTrue(tap.contains("draftBeforeEdit = EditDraft.stash(input, editingId, draftBeforeEdit); editingId = m.id; editMode = EditMode.DEFAULT; input = m.content"))
        assertTrue(tap.contains("inputFocus.requestFocus()"))
    }

    @Test fun menuHasNoRemember() {
        val item = src("ui/chat/MessageItem.kt")
        val user = item.substringAfter("fun UserMessage(").substringBefore("\n}\n")
        assertFalse(user.contains("VersionText.REMEMBER"))
        assertFalse(user.contains("onRemember"))
        // 编辑、复制、删除还在
        assertTrue(user.contains("R.string.chat_27a36e") && user.contains("R.string.ui_79d3ab") && user.contains("R.string.del244_delete"))
        // 长期记忆其它入口与数据不动：回复 ⋯ 里的记住、记忆对话框仍在
        assertTrue(item.substringAfter("private fun ActionRow(").contains("VersionText.REMEMBER"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("RememberDialog("))
    }

    @Test fun draftRestore() {
        // 进编辑：收起没发的草稿；空白不收
        assertEquals("草稿", EditDraft.stash("草稿", null, null))
        assertNull(EditDraft.stash("  ", null, null))
        // 已在编辑别的消息：沿用最早那份，不把正在改的字当草稿
        assertEquals("草稿", EditDraft.stash("改到一半", "b", "草稿"))
        assertNull(EditDraft.stash("改到一半", "b", null))
        // 退出 / 发出后放回
        assertEquals("草稿", EditDraft.restore("草稿"))
        assertEquals("", EditDraft.restore(null))
        val screen = src("ui/chat/ChatScreen.kt")
        assertTrue(screen.contains("onCancelEdit = { editingId = null; input = EditDraft.restore(draftBeforeEdit); draftBeforeEdit = null }"))
        assertTrue(screen.contains("input = if (id != null) EditDraft.restore(draftBeforeEdit) else \"\""))
        // 发出仍按现有「编辑后重新发送」
        assertTrue(screen.contains("vm.editAndResend(id, input)"))
    }

    @Test fun version() {
        val g = file("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000045) // 第7包：放宽
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[78])?\"").containsMatchIn(g)) // Beta8 起放宽
        assertTrue(file("CHANGELOG.md").contains("4000045（Beta7 第6包）"))
        assertTrue(src("data/UpdateNotes.kt").contains("R.string.b701_n18"))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            assertTrue(d, file("app/src/main/res/$d/strings.xml").contains("name=\"b701_n18\""))
        }
    }
}
