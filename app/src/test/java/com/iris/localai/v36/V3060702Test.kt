package com.iris.localai.v36

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.components.SolarSystem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs

/** 3.6.7 第 2 包（RJ 12-16）：游鱼换成黑白方块太阳系背景，默认开，一直在转。 */
class V3060702Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val sec = 1_000_000_000L

    @Test fun angleMonotonicWithinPeriod() {
        for (p in SolarSystem.PLANETS) {
            val period = (p.periodSec * 1e9).toLong()
            var last = -1.0
            var t = 0L
            while (t < period) {
                val x = SolarSystem.turn(t, p.periodSec)
                assertTrue("${p.periodSec}s @ $t", x > last && x >= 0.0 && x < 1.0)
                last = x
                t += period / 97
            }
        }
    }

    @Test fun periodIsExact() {
        for (p in SolarSystem.PLANETS) {
            val period = (p.periodSec * 1e9).toLong()
            for (t in listOf(0L, 1_234_567_890L, 7 * sec)) {
                assertEquals(SolarSystem.angle(t, p.periodSec, p.phase), SolarSystem.angle(t + period, p.periodSec, p.phase), 1e-4f)
                // 跑了很久（30 天）也不丢精度：按整数纳秒取模，不逐帧累加
                assertEquals(SolarSystem.angle(t, p.periodSec, p.phase), SolarSystem.angle(t + 30L * 86400L * sec / period * period, p.periodSec, p.phase), 1e-4f)
            }
            // 半圈 = π
            val half = SolarSystem.angle(period / 2, p.periodSec, 0f)
            assertEquals(PI.toFloat(), half, 1e-3f)
            for (t in listOf(0L, period / 3, period - 1)) {
                val a = SolarSystem.angle(t, p.periodSec, p.phase)
                assertTrue(a >= 0f && a < (2 * PI).toFloat())
            }
        }
        // 外圈转得慢（开普勒式：周期随轨道变大而变长）
        val ps = SolarSystem.PLANETS
        for (i in 1 until ps.size) assertTrue(ps[i].orbit > ps[i - 1].orbit && ps[i].periodSec > ps[i - 1].periodSec)
        assertTrue(ps.any { it.ring } && ps.any { it.moon })
    }

    @Test fun geometry() {
        // 斜看的椭圆：角 0 在右、π/2 在下（前半圈）
        val r = SolarSystem.pos(0f, 100f)
        assertEquals(100f, r[0], 1e-3f); assertEquals(0f, r[1], 1e-3f)
        val d = SolarSystem.pos((PI / 2).toFloat(), 100f)
        assertEquals(100f * SolarSystem.TILT, d[1], 1e-3f)
        assertTrue(SolarSystem.inFront((PI / 2).toFloat()) && !SolarSystem.inFront((3 * PI / 2).toFloat()))
        // 覆盖度：圆心 1、远处 0、边缘过渡
        assertEquals(1f, SolarSystem.cover(0f, 1.5f), 0f)
        assertEquals(0f, SolarSystem.cover(3f, 1.5f), 0f)
        assertEquals(0.5f, SolarSystem.cover(1.5f, 1.5f), 1e-4f)
        // 太阳脉动在范围内
        for (i in 0..50) {
            val sr = SolarSystem.sunRadius(i * 100_000_000L)
            assertTrue(sr >= SolarSystem.SUN_R - SolarSystem.SUN_PULSE - 1e-4f && sr <= SolarSystem.SUN_R + SolarSystem.SUN_PULSE + 1e-4f)
        }
        // 轨道虚点：贴格子中心、不重复、都在椭圆附近
        val cell = 18f; val semi = 300f
        val dots = SolarSystem.orbitDots(semi, cell)
        assertTrue(dots.size / 2 > 20)
        val keys = HashSet<Pair<Float, Float>>()
        for (i in 0 until dots.size / 2) {
            val x = dots[i * 2]; val y = dots[i * 2 + 1]
            assertEquals(0.5f, abs((x / cell) % 1f), 1e-3f)
            assertTrue(keys.add(x to y))
            val e = Math.sqrt(((x / semi) * (x / semi) + (y / (semi * SolarSystem.TILT)) * (y / (semi * SolarSystem.TILT))).toDouble())
            assertTrue("$x,$y e=$e", abs(e - 1) < 0.15)
        }
        // 星点闪烁在 0.25..1
        for (i in 0 until 10) for (k in 0 until 20) {
            val v = SolarSystem.twinkle(i, k * 333_000_000L)
            assertTrue(v in 0.24f..1.001f)
        }
    }

    @Test fun lowKeyGrayscale() {
        // 整体低调：所有透明度 ≤ 0.4
        for (a in listOf(SolarSystem.ORBIT_A, SolarSystem.STAR_A, SolarSystem.SUN_A, SolarSystem.PLANET_A)) assertTrue(a in 0.05f..0.4f)
        // 聊天页更淡：主页的 40% 左右
        assertTrue(SolarSystem.CHAT_SCALE in 0.3f..0.5f)
        val ui = src("ui/components/HomeSolar.kt")
        assertTrue(ui.contains("val k = theme * level.floatValue") && ui.contains(".graphicsLayer()"))
        // 只用灰阶：前景两种颜色 R=G=B
        val colors = Regex("Color\\(0x([0-9A-Fa-f]{8})\\)").findAll(ui).map { it.groupValues[1] }.toList()
        assertTrue(colors.isNotEmpty())
        for (h in colors) assertTrue(h, h.substring(2, 4) == h.substring(4, 6) && h.substring(4, 6) == h.substring(6, 8))
        assertFalse(ui.contains("accent"))
    }

    @Test fun clockPausesAndResumes() {
        val c = SolarSystem.Clock()
        val fps = SolarSystem.FPS
        val vsync = 16_666_667L
        var now = 5_000 * sec // 任意起点
        var draws = 0
        repeat(60) { if (c.frame(now, fps)) draws++; now += vsync } // 1 秒 60 帧
        assertTrue("30 fps 左右：$draws", draws in 28..31)
        val before = c.elapsed
        assertTrue(before in 900_000_000L..1_000_000_000L)
        // 退后台 10 分钟：暂停期间不走
        c.pause(); assertFalse(c.running)
        now += 600 * sec
        assertTrue(c.frame(now, fps)) // 回来第一帧立刻画
        assertEquals(before, c.elapsed)
        repeat(30) { c.frame(now, fps); now += vsync }
        assertTrue(c.elapsed > before)
        // 时间单调不倒退
        var last = c.elapsed
        repeat(200) { c.frame(now, fps); assertTrue(c.elapsed >= last); last = c.elapsed; now += vsync }
        // 聊天页 20 fps；省电 + 聊天取低的 15
        assertEquals(SolarSystem.CHAT_FPS, SolarSystem.fps(false, chat = true), 0f)
        assertEquals(20f, SolarSystem.CHAT_FPS, 0f)
        assertEquals(SolarSystem.LOW_FPS, SolarSystem.fps(true, chat = true), 0f)
        val chatC = SolarSystem.Clock(); var chatDraws = 0; var n3 = 0L
        repeat(60) { if (chatC.frame(n3, SolarSystem.fps(false, true))) chatDraws++; n3 += vsync }
        assertTrue("聊天页 1 秒画 $chatDraws 次", chatDraws in 18..21)
        // 降帧但不停
        assertEquals(SolarSystem.LOW_FPS, SolarSystem.fps(true), 0f)
        assertEquals(15f, SolarSystem.LOW_FPS, 0f) // RJ 12-16：省电模式约 15 fps，不静止
        val lowC = SolarSystem.Clock(); var lowDraws = 0; var n2 = 0L
        repeat(120) { if (lowC.frame(n2, SolarSystem.fps(true))) lowDraws++; n2 += vsync }
        assertTrue("低帧率 2 秒画 $lowDraws 次", lowDraws in 27..31)
    }

    @Test fun fadeHomeToChat() {
        val ms = 1_000_000L
        assertTrue(SolarSystem.FADE_MS in 600L..800L)
        assertEquals(0f, SolarSystem.ease(0f), 0f); assertEquals(1f, SolarSystem.ease(1f), 1e-6f)
        assertEquals(0.5f, SolarSystem.ease(0.5f), 1e-6f)
        assertTrue(SolarSystem.ease(0.1f) < 0.1f && SolarSystem.ease(0.9f) > 0.9f) // 两端慢
        val f = SolarSystem.Fade(1f)
        val t0 = 1_000L * ms
        assertEquals(1f, f.value(t0), 0f); assertFalse(f.active(t0))
        f.target(SolarSystem.CHAT_SCALE, t0)
        assertTrue(f.active(t0 + 100 * ms))
        // 单调变淡、每 1/15 秒（省电帧率）一步都不跳太大
        var last = f.value(t0); var maxStep = 0f
        var t = t0
        while (t <= t0 + SolarSystem.FADE_MS * ms + 100 * ms) {
            val v = f.value(t); assertTrue(v <= last + 1e-6f); maxStep = maxOf(maxStep, last - v); last = v
            t += 66 * ms
        }
        assertEquals(SolarSystem.CHAT_SCALE, last, 1e-6f)
        assertTrue("最大一步 $maxStep", maxStep < 0.2f)
        assertFalse(f.active(t0 + SolarSystem.FADE_MS * ms))
        // 中途反向（回主页 / 新建对话）：从当前值接着走，不跳
        val g = SolarSystem.Fade(1f)
        g.target(SolarSystem.CHAT_SCALE, 0L)
        val mid = g.value(300 * ms)
        g.target(1f, 300 * ms)
        assertEquals(mid, g.value(300 * ms), 1e-6f)
        assertTrue(g.value(500 * ms) > mid)
        assertEquals(1f, g.value(300 * ms + SolarSystem.FADE_MS * ms), 1e-6f)
        // 同一目标重复设不重启
        g.target(1f, 5_000 * ms); assertFalse(g.active(5_000 * ms))
        // 接线：帧循环不因 chat 重启（行星连续），过渡中按主页帧率
        val ui = src("ui/components/HomeSolar.kt")
        assertTrue(ui.contains("LaunchedEffect(visible, low) {"))
        assertTrue(ui.contains("chat = chatNow && !fade.active(now)"))
    }

    @Test fun wiringAndDefault() {
        // 默认开；老存档（有旧 homeFish、没有 homeSolar）读出来也是开
        assertTrue(AppSettings().homeSolar)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        assertTrue(json.decodeFromString(AppSettings.serializer(), "{\"homeFish\":false}").homeSolar)
        assertFalse(json.decodeFromString(AppSettings.serializer(), "{\"homeSolar\":false}").homeSolar)
        val ui = src("ui/components/HomeSolar.kt")
        // 不再挂在 LocalDecorativeMotion 上停住：只用它决定降帧；看不见（< STARTED）才暂停
        assertTrue(ui.contains("val low = !LocalDecorativeMotion.current"))
        assertTrue(ui.contains("Lifecycle.State.STARTED"))
        assertFalse(ui.contains("LaunchedEffect(animate)"))
        // 不用会被动画缩放 0 冻住的 Compose 动画 API，帧时间自己算
        assertFalse(ui.contains("rememberInfiniteTransition") || ui.contains("animateFloat") || ui.contains("Animatable("))
        assertTrue(ui.contains("withFrameNanos"))
        // MainActivity 的 LocalDecorativeMotion 含省电模式与动画缩放判断（太阳系据此降帧）
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("!powerSave") && main.contains("reduceMotion = rememberReduceMotion()"))
        assertTrue(src("ui/theme/Tokens.kt").contains("!ValueAnimator.areAnimatorsEnabled()"))
        // 时间只在绘制阶段读
        assertTrue(ui.contains("val t = elapsed.longValue // 只在绘制阶段读"))
        val chatUi = src("ui/chat/ChatScreen.kt")
        assertTrue(chatUi.contains("if (!solidBg && settings.homeSolar) com.iris.localai.ui.components.HomeSolar(chat = messages.isNotEmpty())"))
        // 在消息列表下面（先画背景，再画列表）
        assertTrue(chatUi.indexOf("HomeSolar(chat =") < chatUi.indexOf("LazyColumn(\n                        state = listState"))
        val set = src("ui/settings/SettingsScreens.kt")
        assertTrue(set.contains("R.string.b367_solar") && set.contains("copy(homeSolar = on)"))
        assertFalse(file("src/main/java/com/iris/localai/ui/components/HomeFish.kt").exists())
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val s = res("$d/strings.xml")
            for (k in listOf("b367_solar", "b367_solar_sub", "b367_n4")) assertTrue("$d $k", s.contains("name=\"$k\""))
            assertFalse("$d b363_fish", s.contains("name=\"b363_fish"))
        }
    }

    @Test fun release() {
        assertEquals("3.6.7", UpdateNotes.RELEASES.first().version)
        val items = UpdateNotes.RELEASES.first().items
        assertTrue(items.last().text.contains("太阳系") && items.last().text.contains("聊天页也有淡淡的一层"))
        assertFalse(items.any { it.text.contains("游鱼背景、") })
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(g.contains("versionCode = 3060702") && g.contains("versionName = \"3.6.7\""))
    }
}
