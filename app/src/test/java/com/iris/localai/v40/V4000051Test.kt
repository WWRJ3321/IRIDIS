package com.iris.localai.v40

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta8（4000051）：悬浮窗返回键先关自己；悬浮球闲置不透明度可调。 */
class V4000051Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    @Test fun backClosesFloating() {
        val back = src("floating/BackLayout.kt")
        assertTrue(back.contains("KeyEvent.KEYCODE_BACK") && back.contains("onBack()"))
        val fs = src("floating/FloatingService.kt")
        assertTrue(fs.contains("BackLayout(this) { hideMenu() }") && fs.contains("BackLayout(this) { hidePanel() }"))
        val menu = fs.substringAfter("private fun showMenu()").substringBefore("private fun hideMenu()")
        assertTrue(menu.contains("FLAG_NOT_TOUCH_MODAL") && !menu.contains("FLAG_NOT_FOCUSABLE"))
    }

    @Test fun idleAlpha() {
        assertEquals(60, AppSettings().floatAlpha)
        val fs = src("floating/FloatingService.kt")
        assertTrue(fs.contains("floatAlpha.coerceIn(20, 100)") && !fs.contains("alpha(0.6f)"))
        assertTrue(src("ui/toolbox/ToolboxPage.kt").contains("R.string.b8_fl_alpha"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (k in listOf("b8_fl_alpha", "b801_n1", "b801_n2", "b801_n3")) assertTrue("$dir $k", xml.contains("name=\"$k\""))
        }
    }

    @Test fun releaseNote() {
        val r = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta8" } // 正式版起 4.0.0 在最前
        assertEquals("4.0.0 Beta8", r.version)
        assertTrue(r.items.isNotEmpty() && r.items.all { it.res != 0 })
        val g = File(root, "app/build.gradle.kts").readText()
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta8)?\"").containsMatchIn(g) && Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000051)
    }
}
