package com.iris.localai.v35

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.DrawerMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.4 第 1 包（3050401）：输入框两层 + 速度进模型菜单（I-050）、监控卡进度条（I-051）。 */
class V3050401Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050401) // 3.5.4 起; assertTrue(g.contains("versionName = \"3.5.4\""))
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.4" }
        assertEquals("3.5.4", r.version); assertTrue(r.items.size in 1..5)
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            for (i in 1..3) assertTrue("$d b354_n$i", root("app/src/main/res/$d/strings.xml").contains("name=\"b354_n$i\""))
    }

    @Test fun twoLayerComposer() {
        val d = HomeLayout.DEFAULT
        assertEquals(listOf(HomeItem.AGENT, HomeItem.SKILLS, HomeItem.THINK), d.start(HomeLayout.Row.UPPER))
        assertTrue(d.start(HomeLayout.Row.LOWER).isEmpty())
        assertEquals(listOf(HomeItem.VOICE), d.end(HomeLayout.Row.LOWER))
        assertTrue(HomeItem.SPEED.retired)
        // old saved layout with SPEED: dropped, everything else kept
        val old = HomeLayout.parse("v2|TOP:MENU.MODEL.CHARACTER/NEW_CHAT|UPPER:AGENT.SKILLS/ATTACH|LOWER:THINK.SPEED/VOICE")
        assertEquals(null, old.placeOf(HomeItem.SPEED))
        assertEquals(listOf(HomeItem.THINK), old.start(HomeLayout.Row.LOWER))
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("layout.start(HomeLayout.Row.LOWER)")) // 3.6.5：新输入框分支在前
        assertFalse(c.contains("SpeedChip("))
        assertFalse(src("ui/tour/Tour.kt").contains("TourStep(TourId.SPEED"))
    }

    @Test fun speedInModelMenu() {
        val t = src("ui/chat/ChatTopBar.kt")
        assertTrue(t.contains("ModelMenuSpeed(speedTier, enabled = expanded, onSpeedTier)"))
        assertTrue(t.indexOf("ModelMenuSpeed(speedTier") < t.indexOf("ModelMenuText.MODELS_AND_LOADING"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("onSpeedTier = vm::setResourceTier"))
    }

    @Test fun monitorBars() {
        assertEquals(0.2f, DrawerMonitor.cpuFraction(20f)!!, 1e-4f)
        assertEquals(1f, DrawerMonitor.cpuFraction(250f)!!, 1e-4f)
        assertNull(DrawerMonitor.cpuFraction(null)); assertNull(DrawerMonitor.cpuFraction(Float.NaN))
        assertEquals(0.75f, DrawerMonitor.memFraction(2L, 8L)!!, 1e-4f)
        assertNull(DrawerMonitor.memFraction(null, 8L)); assertNull(DrawerMonitor.memFraction(2L, 0L))
        assertEquals("43%", DrawerMonitor.percent(0.43f)); assertEquals("—", DrawerMonitor.percent(null))
        val h = src("ui/chat/HistoryDrawer.kt")
        assertTrue(h.contains("MonitorBar(\"CPU\"") && h.contains("MonitorBar(\"RAM\""))
        assertFalse(h.contains("FitText(cpu, style = IrisType.micro"))
    }
}
