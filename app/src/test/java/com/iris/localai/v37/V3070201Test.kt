package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.HistoryLag
import com.iris.localai.ui.chat.HomeMotion
import com.iris.localai.ui.splash.IridisBrand
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.TourSteps
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.2（3070201，RJ 12-18 待办 4 条）：太阳系默认关、问候轮换、LOGO 混色淡化、聊天记录滑动弹性延迟。 */
class V3070201Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    // ---------------------------------------------------------------- ① 太阳系默认关
    @Test fun solarOffByDefaultEvenForOldSaves() {
        assertFalse(AppSettings().homeSolarOn)
        // 老存档人人存着 homeSolar = true（encodeDefaults）：换键后读出来是关
        assertFalse(json.decodeFromString(AppSettings.serializer(), "{\"homeSolar\":true}").homeSolarOn)
        assertTrue(json.decodeFromString(AppSettings.serializer(), "{\"homeSolarOn\":true}").homeSolarOn)
        // 存回去带新键
        assertTrue(json.encodeToString(AppSettings.serializer(), AppSettings()).contains("\"homeSolarOn\":false"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("settings.homeSolarOn) com.iris.localai.ui.components.HomeSolar("))
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("copy(homeSolarOn = on)"))
    }

    @Test fun tourSolarTextSaysTurnOn() {
        val step = TourSteps.ALL.first { it.id == TourId.SOLAR }
        assertEquals(com.iris.localai.R.string.tour372_solar_b, step.body)
        for (l in LANGS) assertTrue(l, res("$l/strings.xml").contains("name=\"tour372_solar_b\""))
        assertTrue(res("values/strings.xml").contains("里可以打开会转的方块太阳系背景"))
    }

    // ---------------------------------------------------------------- ② 问候轮换
    @Test fun greetingRotates() {
        assertEquals(10_000L, HomeMotion.ROTATE_MS)
        assertEquals(5, HomeMotion.ROTATE_TAPS)
        val m = listOf("a", "b", "c", "d")
        assertEquals("你好", HomeMotion.line("你好", m, 0, 7))
        assertEquals("你好", HomeMotion.line("你好", emptyList(), 3, 7))
        // 之后都是碎碎念、相邻两句不重复
        var prev = HomeMotion.line("你好", m, 1, 7)
        for (t in 2..20) { val cur = HomeMotion.line("你好", m, t, 7); assertTrue(cur in m); assertNotEquals(prev, cur); prev = cur }
        // 刚连点 5 下：先说戳它的话
        assertEquals("别戳啦", HomeMotion.line("你好", m, 3, 7, poke = "别戳啦"))
    }

    // 3.7.2 第 2 包（RJ 12-18 13:28：没点它却冒出「别戳啦，我在呢」）：轮换的话和戳它的话分开
    @Test fun idleAndPokeSplit() {
        for (lang in listOf("zh-CN", "zh-TW", "en")) for (h in listOf(3, 7, 15)) {
            val idle = com.iris.localai.ui.quips.IdleQuips.homeIdle(lang, h)
            val pokes = com.iris.localai.ui.quips.IdleQuips.pokes(lang)
            assertTrue(idle.size >= 5); assertTrue(pokes.size >= 3)
            assertTrue(idle.none { it in pokes })
            for (bad in listOf("戳", "Poking", "poking", "彩蛋", "彩蛋", "easter egg", "收费", "收費", "costs extra", "晕", "暈", "dizzy")) assertTrue("$lang $bad", idle.none { it.contains(bad) })
        }
        assertTrue(com.iris.localai.ui.quips.IdleQuips.pokes("zh-CN").contains("别戳啦，我在呢"))
        assertTrue(com.iris.localai.ui.quips.IdleQuips.homeIdle("zh-CN", 3).any { it.contains("早点睡") || it.contains("注意休息") || it.contains("调暗") })
    }

    @Test fun greetingWiredNoLongerEgg() {
        val p = src("ui/chat/ChatScreenParts.kt")
        assertTrue(p.contains("LaunchedEffect(tick, pokeN) { delay(HomeMotion.ROTATE_MS); poke = null; tick++ }"))
        assertTrue(p.contains("IdleQuips.homeIdle()") && p.contains("IdleQuips.pokes()"))
        assertFalse(p.contains("IdleQuips.murmurs()"))
        assertTrue(p.contains("taps >= HomeMotion.ROTATE_TAPS"))
        assertFalse(p.contains("taps >= 7"))
        assertFalse(p.contains("home-spin"))
        assertFalse(p.contains("murmur ?: greet"))
    }

    // ---------------------------------------------------------------- ③ 桌面图标背景混色淡化（标志本身不变，RJ 12-18 13:30 更正）
    @Test fun iconBackgroundSofterMarkUnchanged() {
        assertEquals(0xFF5B6FF5L, IridisBrand.GRADIENT_START); assertEquals(0xFF1FA8E8L, IridisBrand.GRADIENT_END)
        assertTrue(res("drawable/ic_iris_mark_lm.xml").contains("android:startColor=\"#FF5B6FF5\" android:endColor=\"#FF1FA8E8\""))
        assertTrue(res("drawable/ic_launcher_foreground.xml").contains("android:startColor=\"#5B6FF5\" android:endColor=\"#1FA8E8\""))
        val bg = res("drawable/ic_launcher_background.xml")
        // 三团混色：最浓处透明度 ×0.75（F2→B6、E6→AC），半径 ×1.2（78/74/70 → 94/89/84）
        for (c in listOf("#B6BDEBF5", "#ACF4CDEF", "#B6D9CEFF")) assertTrue(c, bg.contains("android:color=\"$c\""))
        for (c in listOf("#F2BDEBF5", "#E6F4CDEF", "#F2D9CEFF")) assertFalse(c, bg.contains(c))
        for (r in listOf(94, 89, 84)) assertTrue("$r", bg.contains("android:gradientRadius=\"$r\""))
        assertTrue(bg.contains("#F4F2FF"))
    }

    // ---------------------------------------------------------------- ④ 聊天记录滑动延迟
    @Test fun lagMath() {
        val max = 30f
        // 内容往上滚（负）→ 行落在下方（正），反之亦然
        assertTrue(HistoryLag.add(0f, -20f, max) > 0f)
        assertTrue(HistoryLag.add(0f, 20f, max) < 0f)
        assertEquals(3f, HistoryLag.add(0f, -20f, max), 1e-4f)
        // 有上限（轻微）
        assertEquals(max, HistoryLag.add(0f, -10_000f, max), 0f)
        assertEquals(-max, HistoryLag.add(0f, 10_000f, max), 0f)
        // 指数追上：一个时间常数剩 1/e，越来越小，最后归零
        assertEquals(10f / Math.E.toFloat(), HistoryLag.decay(10f, HistoryLag.TAU_MS), 1e-3f)
        assertEquals(10f, HistoryLag.decay(10f, 0f), 0f)
        var v = 10f; var frames = 0
        while (v != 0f && frames < 1000) { v = HistoryLag.decay(v, 16f); frames++ }
        assertEquals(0f, v, 0f); assertTrue("停得下来", frames < 60)
        // 离手指越远落后越多
        assertEquals(0f, HistoryLag.weight(5, 5), 0f)
        assertTrue(HistoryLag.weight(6, 5) < HistoryLag.weight(8, 5))
        assertEquals(1f, HistoryLag.weight(20, 5), 0f)
        assertEquals(HistoryLag.weight(2, 5), HistoryLag.weight(8, 5), 0f)
    }

    @Test fun lagWired() {
        val d = src("ui/chat/HistoryDrawer.kt")
        assertTrue(d.contains(".nestedScroll(absorbLeftover)\n                .nestedScroll(lagConn)"))
        assertTrue(d.contains("val lagEnabled = !reduce && com.iris.localai.ui.motion.LocalDecorativeMotion.current"))
        assertTrue(d.contains("lagEnabled && !trashMode"))
        assertTrue(d.contains("while (lagState.floatValue != 0f)"))
        assertTrue(d.contains("else -> shift + lagFor(index)"))
        assertTrue(d.contains("translationY = shift + lagFor(index)"))
    }

    // ---------------------------------------------------------------- 版本 / 更新说明
    @Test fun versionAndNotes() {
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070201 && g.contains("versionName = \"3.7.2\""))
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.7.2", r.version); assertEquals(4, r.items.size)
        for (it in r.items) for (bad in listOf("homeSolarOn", "HistoryLag", "graphicsLayer", "Kotlin", "versionCode", "未测试")) assertFalse(bad, it.text.contains(bad))
        for (l in LANGS) for (k in listOf("b372_n1", "b372_n2", "b372_n3", "b372_n4")) assertTrue("$l $k", res("$l/strings.xml").contains("name=\"$k\""))
        assertTrue(File("CHANGELOG.md").let { if (it.exists()) it else File("../CHANGELOG.md") }.readText().contains("## 3.7.2"))
    }
}
