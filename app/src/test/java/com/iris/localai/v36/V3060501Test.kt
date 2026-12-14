package com.iris.localai.v36

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import com.iris.localai.ui.chat.ComposerModernStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.5：新输入框（方案 E）。 */
class V3060501Test {
    private fun src(rel: String) = File("src/main/java/com/iris/localai/$rel").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun toolsFollowLayout() {
        assertEquals(listOf(HomeItem.AGENT, HomeItem.SKILLS, HomeItem.THINK), ComposerModernStyle.tools(HomeLayout.DEFAULT))
        val moved = HomeLayout.DEFAULT.move(HomeItem.THINK, HomeLayout.Row.UPPER, false, 0)
        assertEquals(HomeItem.THINK, ComposerModernStyle.tools(moved).first())
        assertFalse(HomeItem.VOICE in ComposerModernStyle.tools(moved))
        assertEquals(3, ComposerModernStyle.tools(HomeLayout(emptyMap())).size)
    }

    @Test fun dotMask() {
        val m = ComposerModernStyle.mask(3, 2, { x, y -> if (x == y) 255 else 0 })
        assertTrue(m[0][0] && !m[0][1] && m[1][1] && !m[1][2])
    }

    @Test fun wired() {
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("modern: Boolean = false") && c.contains("showEar = !modern") && c.contains("AttachPlus("))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("modern = !settings.classicComposer"))
        assertTrue(src("ui/chat/ComposerAttachTray.kt").contains("if (showEar) Box("))
        assertTrue(src("data/Models.kt").contains("val classicComposer: Boolean = false"))
    }
}
