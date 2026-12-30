package com.iris.localai.v40

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta8 第3包（4000053）：无痕不起标题、只改字不问权限、空错误不显示复制朗读、找文件空结果文案、附件截短提示。 */
class V4000053Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    @Test fun incognitoNoTitle() {
        val t = src("ui/chat/ChatViewModelReply.kt").substringAfter("fun ChatViewModel.autoTitle()").substringBefore("val out = StringBuilder()")
        assertTrue(t.contains("IncognitoRule.blocksSave(conv.id, incognitoId.value)) return"))
    }

    @Test fun editOnlyAsksNothing() {
        val scr = src("ui/chat/ChatScreen.kt").substringAfter("onSend = {").substringBefore("onStop =")
        assertTrue(scr.contains("val generates = id == null || (!editingReply && editMode != EditMode.EDIT)"))
        assertTrue(scr.contains("if (generates) { maybeAskNotifications(); if (askedBefore) maybeAskBattery() }"))
    }

    @Test fun uiBits() {
        val mi = src("ui/chat/MessageItem.kt")
        assertTrue(mi.contains("if (hasText) PressableIcon(") && mi.contains("if (hasText || speaking) PressableIcon("))
        assertTrue(src("ui/toolbox/ToolboxPage.kt").contains("SettingsRow(I18n.s(R.string.b8_fl_noname))"))
        assertTrue(src("ui/chat/AttachmentViews.kt").contains("R.string.b8_att_partial, a.text.length"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (k in listOf("b8_fl_noname", "b8_att_partial", "b801_n5")) assertTrue("$dir $k", xml.contains("name=\"$k\""))
            assertTrue(xml.contains("name=\"b8_att_partial\">") && xml.substringAfter("name=\"b8_att_partial\">").substringBefore("<").contains("%1\$d"))
        }
    }
}
