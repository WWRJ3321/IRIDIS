package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.tour.TourLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.4（3070401，RJ 12-19 设置结构）：首页五组、翻译拆出、下载源进模型页、性能去折叠、外观「更多」、小地球两次、新手引导先问。 */
class V3070401Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun homeGroupsInOrder() {
        val s = src("ui/settings/SettingsScreens.kt")
        val home = s.substring(s.indexOf("fun SettingsHome("), s.indexOf("fun ColumnScope.ModelLoadSettings"))
        val order = listOf("b374_grp_model", "b374_grp_use", "b374_grp_ext", "b374_grp_ui", "b374_grp_sys").map { home.indexOf("R.string.$it)") }
        assertTrue(order.toString(), order.all { it > 0 } && order == order.sorted())
        // 下载源不在首页；翻译、生图在扩展组
        assertFalse(home.contains("SettingsPage.DOWNLOAD_SOURCE"))
        assertTrue(home.contains("SettingsPage.TRANSLATE") && home.contains("SettingsPage.IMAGEGEN"))
        // 关于 IRIDIS 在最后
        assertTrue(home.lastIndexOf("SettingsPage.ABOUT") > home.indexOf("SettingsPage.STORAGE"))
    }

    @Test fun globeOnlyTwice() {
        val s = src("ui/settings/SettingsScreens.kt")
        assertTrue(s.contains("s.settingsOpens < 2"))
        assertEquals(0, AppSettings().settingsOpens)
    }

    @Test fun pagesMoved() {
        assertTrue(src("ui/models/ModelsScreen.kt").contains("onOpenSource"))
        val v = src("ui/settings/VoiceAndApiPages.kt")
        assertTrue(v.contains("fun TranslatePage("))
        assertFalse(v.contains("            TranslateSection(vm, s)\n\n        }")) // 语音页不再带翻译
        val s = src("ui/settings/SettingsScreens.kt")
        assertFalse(s.contains("AdvancedFold(\"perf\""))
        val app = s.substring(s.indexOf("fun AppearancePage("), s.indexOf("fun DeveloperPage("))
        val more = app.indexOf("R.string.b374_more")
        assertTrue(more > 0 && app.indexOf("R.string.v30_island") > more && app.indexOf("R.string.b367_solar)") > more && app.indexOf("R.string.b365_classic)") > more)
    }

    @Test fun tourAsksFirstOnFreshInstall() {
        assertTrue(TourLogic.shouldAsk(TourLogic.Mode.FULL, offered = false))
        assertFalse(TourLogic.shouldAsk(TourLogic.Mode.FULL, offered = true))
        assertFalse(TourLogic.shouldAsk(TourLogic.Mode.NEW_ONLY, offered = false))
        assertFalse(AppSettings().tourOffered)
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("it.copy(tour253Done = false, tourOffered = true)"))
    }

    @Test fun stringsAndNotes() {
        for (l in LANGS) {
            val r = res("$l/strings.xml")
            for (k in listOf("b374_grp_model", "b374_grp_use", "b374_grp_ext", "b374_grp_ui", "b374_grp_sys", "b374_voice", "b374_more", "b374_tour_ask", "b374_n1", "b374_n4"))
                assertTrue("$l $k", r.contains("name=\"$k\""))
        }
        assertEquals("3.7.4", UpdateNotes.RELEASES.first().version)
        assertEquals(5, UpdateNotes.RELEASES.first().items.size)
    }

    // 第 2 包（3070402）：离开栈的页丢掉滚动位置，下次进来从顶部开始；还在栈里的保留。
    @Test fun leavingPagesForgetScroll() {
        assertEquals(listOf("VOICE"), com.iris.localai.ui.NavState.dropped(listOf("CHAT", "SETTINGS", "VOICE"), listOf("CHAT", "SETTINGS")))
        assertEquals(listOf("SETTINGS", "VOICE"), com.iris.localai.ui.NavState.dropped(listOf("CHAT", "SETTINGS", "VOICE"), listOf("CHAT")))
        assertEquals(emptyList<String>(), com.iris.localai.ui.NavState.dropped(listOf("CHAT", "SETTINGS"), listOf("CHAT", "SETTINGS", "VOICE")))
        assertTrue(src("ui/MainActivity.kt").contains("saveable.removeState(it)"))
    }
}
