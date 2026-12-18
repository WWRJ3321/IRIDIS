package com.iris.localai.v37

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.HistoryLag
import com.iris.localai.ui.chat.HomeMotion
import com.iris.localai.ui.splash.IridisBrand
import com.iris.localai.ui.splash.SplashSpec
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
    }

    @Test fun greetingWiredNoLongerEgg() {
        val p = src("ui/chat/ChatScreenParts.kt")
        assertTrue(p.contains("LaunchedEffect(tick) { delay(HomeMotion.ROTATE_MS); tick++ }"))
        assertTrue(p.contains("taps >= HomeMotion.ROTATE_TAPS"))
        assertFalse(p.contains("taps >= 7"))
        assertFalse(p.contains("home-spin"))
        assertFalse(p.contains("murmur ?: greet"))
    }

    // ---------------------------------------------------------------- ③ LOGO 混色淡化
    @Test fun logoGradientSofter() {
        assertEquals(0xFF818EE3L, IridisBrand.GRADIENT_START); assertEquals(0xFF4BA6D0L, IridisBrand.GRADIENT_END)
        assertEquals(IridisBrand.GRADIENT_START, SplashSpec.LM_START); assertEquals(IridisBrand.GRADIENT_END, SplashSpec.LM_END)
        assertEquals(0xFF5B6FF5L, IridisBrand.MARK) // 单色不变
        for (f in listOf("drawable/ic_iris_mark_lm.xml", "drawable/iridis_wordmark_accent.xml")) {
            val x = res(f); assertTrue(f, x.contains("android:startColor=\"#FF818EE3\" android:endColor=\"#FF4BA6D0\"")); assertFalse(f, x.contains("Color=\"#FF1FA8E8\"")) // 注释里可以提旧色
        }
        val fg = res("drawable/ic_launcher_foreground.xml")
        assertTrue(fg.contains("android:startColor=\"#818EE3\" android:endColor=\"#4BA6D0\"")); assertFalse(fg.contains("Color=\"#1FA8E8\""))
        // 确实比原来淡：两端饱和度都变低
        fun sat(c: Long): Float { val r = ((c shr 16) and 0xFF) / 255f; val g = ((c shr 8) and 0xFF) / 255f; val b = (c and 0xFF) / 255f
            val mx = maxOf(r, g, b); val mn = minOf(r, g, b); val l = (mx + mn) / 2; return if (mx == mn) 0f else (mx - mn) / (1 - kotlin.math.abs(2 * l - 1)) }
        assertTrue(sat(0xFF818EE3L) < sat(0xFF5B6FF5L)); assertTrue(sat(0xFF4BA6D0L) < sat(0xFF1FA8E8L))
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
        assertTrue(g.contains("versionCode = 3070201") && g.contains("versionName = \"3.7.2\""))
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.7.2", r.version); assertEquals(4, r.items.size)
        for (it in r.items) for (bad in listOf("homeSolarOn", "HistoryLag", "graphicsLayer", "Kotlin", "versionCode", "未测试")) assertFalse(bad, it.text.contains(bad))
        for (l in LANGS) for (k in listOf("b372_n1", "b372_n2", "b372_n3", "b372_n4")) assertTrue("$l $k", res("$l/strings.xml").contains("name=\"$k\""))
        assertTrue(File("CHANGELOG.md").let { if (it.exists()) it else File("../CHANGELOG.md") }.readText().contains("## 3.7.2"))
    }
}
