package com.iris.localai.v35

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import com.iris.localai.ui.chat.AttachTrayStyle
import com.iris.localai.ui.chat.ComposerInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.4 第 2 包：输入框加高、附件抽屉、胶囊挪左、布局页预览同结构、粘贴浮条可收、听写提示一行。 */
class V3050402Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun taller() {
        assertTrue(ComposerInline.FIELD_MIN_DP >= 56)
        // 4.0.0 Beta6（U8）：经典输入框分支删掉，只剩新输入框的最小高度
        assertTrue(src("ui/chat/Composer.kt").contains("ComposerInline.FIELD_MIN_MODERN_DP.dp"))
    }

    @Test fun attachRetiredAndTray() {
        assertTrue(HomeItem.ATTACH.retired)
        assertEquals(null, HomeLayout.DEFAULT.placeOf(HomeItem.ATTACH))
        val old = HomeLayout.parse("v2|TOP:MENU.MODEL.CHARACTER/NEW_CHAT|UPPER:AGENT.SKILLS/ATTACH|LOWER:THINK/VOICE")
        assertEquals(null, old.placeOf(HomeItem.ATTACH))
        val c = src("ui/chat/Composer.kt")
        assertFalse(c.contains("HomeItem.ATTACH ->"))
        assertTrue(c.contains("AttachTray("))
        // 上拉打开、下拉收回、小动作不变
        assertTrue(AttachTrayStyle.afterDrag(false, -40f, 20f))
        assertFalse(AttachTrayStyle.afterDrag(true, 40f, 20f))
        assertTrue(AttachTrayStyle.afterDrag(true, -5f, 20f))
        assertFalse(AttachTrayStyle.afterDrag(false, 5f, 20f))
        val t = src("ui/chat/ComposerAttachTray.kt")
        assertTrue(t.contains(".align(Alignment.BottomEnd)"))
    }

    @Test fun capsulesLeftStacked() {
        val s = src("ui/chat/ChatScreen.kt")
        assertTrue(s.contains("trayStart = trayStart"))
        val a = s.indexOf("ActivityIndicator(ui.engine, act, backdrop, onCancelLoad = vm::cancelLoad, compact = true)")
        val m = s.indexOf("ContextMeter(ui.context")
        // 3.5.4 第 4 包（RJ 23:50）：一行排，上下文在左、状态被挤到右边
        assertTrue(a > 0 && m > 0)
        assertTrue(src("ui/chat/ChatBanners.kt").contains("if (compact) I18n.s(R.string.mon351_loading)"))
    }

    @Test fun layoutPreviewInline() {
        val l = src("ui/settings/LayoutPage.kt")
        assertTrue(l.contains("EditRowInline(shown, dragging, rowRects, itemRects)"))
        assertFalse(l.contains("EditRow(shown, HomeLayout.Row.LOWER"))
    }

    @Test fun pasteBarDismissable() {
        assertTrue(src("ui/chat/SelectionMenu.kt").contains("object ComposerPasteBar"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("ComposerPasteBar.dismiss()"))
        assertTrue(src("ui/chat/Composer.kt").contains("ComposerPasteBar.active = fieldToolbar"))
    }

    @Test fun listeningHintShort() {
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$dir/strings.xml")
            val v = Regex("name=\"chat_c8bcad\">([^<]*)<").find(x)!!.groupValues[1]
            assertTrue("$dir $v", v.length <= 42)
        }
        assertTrue(src("ui/chat/Composer.kt").contains("maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, // 3.5.4 第 2 包：只占一行"))
    }
}
