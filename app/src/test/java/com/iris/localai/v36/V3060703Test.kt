package com.iris.localai.v36

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.components.SolarAnchor
import com.iris.localai.ui.components.SolarSystem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 3.6.7 第 3 包（RJ 12-16 真机反馈）：去掉太阳、行星绕主页 LOGO 转；方块对齐整数 px、更浓不虚；
 * 主页空白处长按 2 秒上下拖动背景中心（LOGO 处阻尼吸附，松手保存，15%–85%）。
 */
class V3060703Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val ms = 1_000_000L

    @Test fun centerFollowsLogo() {
        // 有 LOGO 位置：中心 = LOGO 中心（根坐标换算到画布坐标）
        val t = SolarAnchor.target(SolarAnchor.Spot(540f, 1006f, 85f), 0f, 0f, 1080f, 2340f, 93f)
        assertEquals(540f, t.x, 0f); assertEquals(1006f, t.y, 0f); assertEquals(85f, t.r, 0f)
        val t2 = SolarAnchor.target(SolarAnchor.Spot(540f, 1006f, 85f), 0f, 100f, 1080f, 2340f, 93f)
        assertEquals(906f, t2.y, 0f)
        // 还没有 LOGO：默认横向居中、43% 高度（RJ 截图位置）
        val d = SolarAnchor.target(null, 0f, 0f, 1080f, 2340f, 93f)
        assertEquals(540f, d.x, 0f); assertEquals(2340f * 0.43f, d.y, 1e-3f); assertEquals(93f, d.r, 0f)
        // 平滑跟随：第一次直接到位；之后逐帧逼近、不越过、不跳，约 1 秒内到位
        val f = SolarSystem.Follow()
        f.update(540f, 1006f, 85f, 0L)
        assertEquals(1006f, f.y, 0f)
        var last = f.y; var now = 0L
        repeat(40) {
            now += 33 * ms
            f.update(540f, 1206f, 85f, now)
            assertTrue(f.y >= last && f.y <= 1206f)
            assertTrue("一帧走了 ${f.y - last}", f.y - last < 120f)
            last = f.y
        }
        assertTrue(f.settled(540f, 1206f))
        // 15 fps 也平滑（步长按帧时间算）
        val g = SolarSystem.Follow(); g.update(0f, 0f, 0f, 0L); g.update(0f, 200f, 0f, 66 * ms)
        assertTrue(g.y in 1f..199f)
    }

    @Test fun logoGoneKeepsLastCenter() {
        SolarAnchor.report(500f, 900f, 85f)
        val s = SolarAnchor.spot!!
        // SolarAnchor 只有 report，没有清空：LOGO 离开组合（进入聊天 / 隐藏）时保持最后的位置
        val ui = src("ui/components/HomeSolar.kt")
        assertFalse(ui.contains("spot = null"))
        assertEquals(s, SolarAnchor.spot)
        val f = SolarSystem.Follow()
        f.update(s.x, s.y, s.r, 0L)
        repeat(20) { f.update(s.x, s.y, s.r, (it + 1) * 33 * ms) }
        assertEquals(900f, f.y, 0f); assertEquals(500f, f.x, 0f)
        // LOGO 那边：onGloballyPositioned 报中心；不在 onDispose 里清
        val parts = src("ui/chat/ChatScreenParts.kt")
        assertTrue(parts.contains("reportSolarLogo(it)") && parts.contains("SolarAnchor.report(b.center.x, b.center.y"))
        assertFalse(parts.contains("SolarAnchor.spot = null"))
        // 帧循环里中心走 Follow，横向始终跟 LOGO
        assertTrue(ui.contains("follow.update(tg.x, SolarSystem.centerY(offsetNow, tg.y, cache.h), tg.r, now)"))
    }

    @Test fun innerOrbitClearsLogo() {
        val dpr = 2.75f
        val cell = SolarSystem.cellPx(dpr).toFloat()
        for (logoDp in listOf(31f, 34f, 48f, 70f)) for (wDp in listOf(320f, 392f, 600f)) {
            val logoR = logoDp * dpr; val w = wDp * dpr
            val semis = SolarSystem.semis(w, logoR, cell)
            val p0 = SolarSystem.PLANETS[0]
            // 最内轨道的纵半轴（最近点）减去行星半径，仍在 LOGO 外接圆之外，还留出间距
            assertTrue("$logoDp/$wDp", semis[0] * SolarSystem.TILT - p0.radius * cell > logoR + 0.5f * cell)
            assertTrue(semis[0] > logoR)
            for (i in 1 until semis.size) assertTrue(semis[i] > semis[i - 1])
        }
        // 外扩时间距不变
        val a = SolarSystem.semis(1080f, 300f, 17f)
        val b = SolarSystem.semis(1080f, 10f, 17f)
        assertEquals(a[1] - a[0], b[1] - b[0], 1e-3f)
    }

    @Test fun noSunAndCrisp() {
        val ui = src("ui/components/HomeSolar.kt")
        for (k in listOf("SUN_R", "SUN_A", "sunRadius", "drawSun", "SUN_PULSE")) assertFalse(k, ui.contains(k))
        // 整数 px：格子与方块边长取整，方块用整数坐标
        assertEquals(17, SolarSystem.cellPx(2.75f)); assertEquals(18, SolarSystem.cellPx(3f))
        assertEquals(13, SolarSystem.dotPx(17))
        assertTrue(ui.contains("private fun DrawScope.square(fg: Color, cx: Int, cy: Int, s: Int, alpha: Float)"))
        // 行星整体按 1px 平移，不按格子量化
        assertTrue(ui.contains("val px = (ox + q[0]).roundToInt(); val py = (oy + q[1]).roundToInt()"))
        assertFalse(ui.contains("floor(px / cell)"))
        // 方块之间留缝，不重叠
        assertTrue(SolarSystem.dotPx(17) < 17)
        // 精灵：实心为主，边缘少量过渡格，形状只看整数格偏移
        assertEquals(1f, SolarSystem.sprite(0f, 1.2f), 0f)
        assertEquals(1f, SolarSystem.sprite(1f, 1.2f), 0f)
        assertEquals(SolarSystem.EDGE_A, SolarSystem.sprite(1.414f, 1.2f), 0f)
        assertEquals(0f, SolarSystem.sprite(2f, 1.2f), 0f)
        for (p in SolarSystem.PLANETS) {
            var solid = 0; var edge = 0
            for (y in -4..4) for (x in -4..4) {
                val v = SolarSystem.sprite(Math.hypot(x.toDouble(), y.toDouble()).toFloat(), p.radius)
                if (v == 1f) solid++ else if (v > 0f) edge++
            }
            assertTrue("${p.radius}: $solid/$edge", solid >= edge)
        }
        // 浓度（RJ：行星 0.6–0.7、轨道约 0.2、星约 0.3）；浅色前景 #3A3A3A
        assertTrue(SolarSystem.PLANET_A in 0.6f..0.72f)
        assertEquals(0.2f, SolarSystem.ORBIT_A, 0.03f)
        assertEquals(0.3f, SolarSystem.STAR_A, 0.03f)
        assertTrue(ui.contains("Color(0xFF3A3A3A)"))
        assertTrue(SolarSystem.CHAT_SCALE in 0.35f..0.45f)
        // 星点闪烁幅度小
        for (i in 0 until 20) for (k in 0 until 30) assertTrue(SolarSystem.twinkle(i, k * 250 * ms) in 0.59f..1.001f)
        // 帧率不变
        assertEquals(30f, SolarSystem.fps(false), 0f); assertEquals(20f, SolarSystem.fps(false, true), 0f); assertEquals(15f, SolarSystem.fps(true), 0f)
    }

    @Test fun offsetSavedAndClamped() {
        assertEquals(-1f, AppSettings().solarOffsetY, 0f) // 默认对准 LOGO
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        assertEquals(-1f, json.decodeFromString(AppSettings.serializer(), "{\"homeSolar\":true}").solarOffsetY, 0f)
        val s = AppSettings().copy(solarOffsetY = 0.62f)
        assertEquals(0.62f, json.decodeFromString(AppSettings.serializer(), json.encodeToString(AppSettings.serializer(), s)).solarOffsetY, 0f)
        // 范围 15%–85%；负数 / NaN = 默认
        assertEquals(0.15f, SolarSystem.clampOffset(0.02f), 0f)
        assertEquals(0.85f, SolarSystem.clampOffset(0.99f), 0f)
        assertEquals(0.5f, SolarSystem.clampOffset(0.5f), 0f)
        assertEquals(SolarSystem.OFFSET_DEFAULT, SolarSystem.clampOffset(-1f), 0f)
        assertEquals(SolarSystem.OFFSET_DEFAULT, SolarSystem.clampOffset(Float.NaN), 0f)
        assertEquals(1006f, SolarSystem.centerY(-1f, 1006f, 2340f), 0f)
        assertEquals(0.5f * 2340f, SolarSystem.centerY(0.5f, 1006f, 2340f), 1e-3f)
        assertEquals(0.85f * 2340f, SolarSystem.centerY(3f, 1006f, 2340f), 1e-3f)
        // 拖到很远：存的值也在范围内；实际中心不出 15%–85%
        val h = 2340f; val dens = 2.75f
        val d = SolarSystem.Drag(1006f, 1006f, h, dens)
        repeat(100) { d.move(40f) }
        assertEquals(0.85f * h, d.y, 1e-2f); assertEquals(0.85f, d.result(), 1e-4f)
        // 顶到边后往回拖立刻有反应
        d.move(-30f); assertTrue(d.y < 0.85f * h)
        val up = SolarSystem.Drag(1006f, 1006f, h, dens)
        repeat(100) { up.move(-40f) }
        assertEquals(0.15f, up.result(), 1e-4f)
        // 接线：长按 2 秒、松手保存、设置里恢复默认、六语
        assertEquals(2000L, SolarSystem.LONG_PRESS_MS)
        val ui = src("ui/components/HomeSolar.kt")
        assertTrue(ui.contains("withTimeoutOrNull(SolarSystem.LONG_PRESS_MS)") && ui.contains("requireUnconsumed = true"))
        assertTrue(ui.contains("if (chat) Modifier else Modifier.pointerInput(Unit)")) // 只在主页
        assertTrue(ui.contains("saveOffset(v)") && ui.contains("HapticFeedbackType.LongPress"))
        assertTrue(ui.contains("SolarSystem.ADJUST_GLOW") && SolarSystem.ADJUST_GLOW > 1f)
        val chat = src("ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("offsetY = settings.solarOffsetY") && chat.contains("it.copy(solarOffsetY = v)"))
        val set = src("ui/settings/SettingsScreens.kt")
        assertTrue(set.contains("R.string.b367_solar_reset") && set.contains("it.copy(solarOffsetY = -1f)"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = res("$dir/strings.xml")
            for (k in listOf("b367_solar_reset", "b367_solar_reset_sub", "b367_n4")) assertTrue("$dir $k", x.contains("name=\"$k\""))
        }
    }

    @Test fun snapToLogo() {
        val dens = 2.75f; val h = 2340f; val logo = 1000f
        val zone = SolarSystem.SNAP_ZONE_DP * dens
        val snapIn = SolarSystem.SNAP_IN_DP * dens; val snapOut = SolarSystem.SNAP_OUT_DP * dens
        assertTrue(SolarSystem.SNAP_OUT_DP > SolarSystem.SNAP_IN_DP) // 滞回
        // 从远处往 LOGO 拖：区外 1:1，区内 × 0.35，连续
        val d = SolarSystem.Drag(logo, logo + 300f, h, dens)
        assertFalse(d.snapped)
        assertEquals(logo + 300f, d.y, 1e-2f)
        d.move(-10f); assertEquals(logo + 290f, d.y, 1e-2f)
        // 阻尼映射连续、单调
        var prev = d.map(logo + zone + 5f)
        var r = logo + zone + 5f
        while (r > logo + snapIn) { r -= 0.5f; val v = d.map(r); assertTrue(v <= prev && prev - v < 0.6f); prev = v }
        assertEquals(zone * SolarSystem.SNAP_DAMP, d.map(logo + zone) - logo, 1e-3f)
        assertEquals(logo + 123f, d.unmap(d.map(logo + 123f)), 1e-2f)
        assertEquals(logo + 20f, d.unmap(d.map(logo + 20f)), 1e-2f)
        // 区内手指走 10px，背景只走 3.5px
        val e = SolarSystem.Drag(logo, d.map(logo + zone - 2f), h, dens)
        val y0 = e.y; e.move(-10f)
        assertEquals(10f * SolarSystem.SNAP_DAMP, y0 - e.y, 1e-2f)
        // 一路拖进去：进入 8dp 吸到中心，只震一次
        var snaps = 0
        val g = SolarSystem.Drag(logo, logo + 200f, h, dens)
        repeat(225) { if (g.move(-1f)) snaps++; if (g.snapped) assertEquals(logo, g.y, 0f) }
        assertTrue(g.snapped); assertEquals(1, snaps)
        // 松手在吸附范围内 = 默认（跟随 LOGO，不存固定偏移）
        assertEquals(SolarSystem.OFFSET_DEFAULT, g.result(), 0f)
        // 吸住后小幅来回抖（< 16dp）不脱开、不重复震
        val j = SolarSystem.Drag(logo, logo, h, dens)
        assertTrue(j.snapped)
        var extra = 0
        repeat(50) { if (j.move(if (it % 2 == 0) snapOut * 0.9f else -snapOut * 0.9f)) extra++ }
        assertTrue(j.snapped); assertEquals(0, extra); assertEquals(logo, j.y, 0f)
        // 用力拉出 16dp 才脱开，之后背景从阻尼位置接着走（没有大跳）
        val k = SolarSystem.Drag(logo, logo, h, dens)
        k.move(snapOut - 1f); assertTrue(k.snapped)
        k.move(2f); assertFalse(k.snapped)
        assertTrue(abs(k.y - logo) < zone * SolarSystem.SNAP_DAMP)
        assertTrue(k.result() > 0f) // 脱开后松手存固定位置
        // 刚脱开后回到 9dp（> 8dp）不会立刻又吸上（滞回）
        k.move(-(k.raw - logo) + snapIn + 1f); assertFalse(k.snapped)
        // 接线：吸上时轻震
        assertTrue(src("ui/components/HomeSolar.kt").contains("if (drag.move(moved)) haptic.performHapticFeedback"))
    }

    @Test fun release() {
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3060703) // 3.7.0 起往上走
        assertEquals("3.6.7", UpdateNotes.find("3.6.7")!!.version)
        val n4 = UpdateNotes.find("3.6.7")!!.items.last().text
        assertTrue(n4.startsWith("主页背景换成了绕着 LOGO 慢慢转动的黑白方块行星（替代原来的游鱼），聊天页也有淡淡的一层，默认打开；不想要可以在 设置 › 外观 里关掉。"))
        assertTrue(n4.endsWith("在主页空白处长按两秒可以上下拖动调整位置。"))
        val zh = res("values/strings.xml")
        assertTrue(zh.contains("绕着 LOGO 慢慢转动的黑白方块行星") && zh.contains("长按两秒可以上下拖动调整位置"))
    }
}
