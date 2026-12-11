package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.splash.SplashSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.0 第 2 包（3050002）：桌面图标 LM、开屏提速 ×0.8、开屏→主页共享元素式交接、主页标志 ×1.4、关于页去掉标志。 */
class V3050002Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050002)
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.0" }
        assertEquals("3.5.0", r.version)
        assertEquals(5, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.none { it.text.contains("深色混色") || it.text.contains("1.4 秒") || it.text.contains("关于页") })
        for (d in langs) {
            val x = res("$d/strings.xml")
            assertTrue(d, x.contains("name=\"b350_n5\""))
            assertFalse(d, Regex("name=\"b350_n2\">[^<]*1[.,]4").containsMatchIn(x))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("3.5.0 第 2 包（3050002）"))
        assertTrue(ch.indexOf("3050002") < ch.indexOf("3050001"))
    }

    @Test fun launcherIconIsLightMix() {
        val fg = res("drawable/ic_launcher_foreground.xml")
        assertTrue(fg.contains("#5B6FF5") && fg.contains("#1FA8E8"))
        assertFalse(fg.contains("#6E80FF"))
        val bg = res("drawable/ic_launcher_background.xml")
        assertTrue(bg.contains("#F4F2FF")); assertFalse(bg.contains("#1C1A3A"))
        // 图形没变：前景与单色同一形状
        val d = Regex("pathData=\"([^\"]+)\"").find(fg)!!.groupValues[1]
        assertTrue(res("drawable/ic_launcher_monochrome.xml").contains(d))
        // 三个启动别名 + 主 activity 都指向同一张
        assertEquals(4, Regex("android:icon=\"@mipmap/ic_launcher\"").findAll(root("app/src/main/AndroidManifest.xml")).count())
    }

    @Test fun splashIsFasterByPoint8() {
        assertEquals(0.8f, SplashSpec.TIME_SCALE, 1e-6f)
        assertEquals(1150 * 0.8f, SplashSpec.PIECE_MS.toFloat(), 0.5f)
        assertEquals(1400 * 0.8f, SplashSpec.TOTAL_MS.toFloat(), 0.5f)
        assertEquals(64f, SplashSpec.SWEEP_MS, 1e-4f); assertEquals(32f, SplashSpec.INNER_DELAY_MS, 1e-4f)
        assertEquals(1040f, SplashSpec.GRADIENT_ROT_MS, 1e-4f)
        assertEquals(560f, SplashSpec.COLOR_SETTLE_START_MS, 1e-4f); assertEquals(480f, SplashSpec.COLOR_SETTLE_MS, 1e-4f)
        assertTrue(SplashSpec.TOTAL_MS in 1100..1200)
        assertTrue(SplashSpec.lastPieceEndMs <= SplashSpec.TOTAL_MS)
        // 收好时已完全换成 LM 渐变（3.5.1）、无模糊、无旋转
        val end = SplashSpec.TOTAL_MS.toFloat()
        assertEquals(1f, SplashSpec.lmMix(end), 1e-4f)
        for (p in SplashSpec.PIECES) { assertEquals(1f, SplashSpec.scale(p, end), 1e-3f); assertEquals(0f, SplashSpec.blurUnits(p, end), 1e-3f) }
    }

    @Test fun flyHandoff() {
        assertEquals(350, SplashSpec.FLY_MS)
        val t0 = SplashSpec.TOTAL_MS.toFloat(); val t1 = t0 + SplashSpec.FLY_MS
        assertEquals(0f, SplashSpec.fly(t0), 1e-4f); assertEquals(1f, SplashSpec.fly(t1), 1e-4f)
        assertEquals(1f, SplashSpec.backdropAlpha(t0), 1e-4f); assertEquals(0f, SplashSpec.backdropAlpha(t1), 1e-4f)
        assertEquals(0f, SplashSpec.homeEnter(t0), 1e-4f); assertEquals(1f, SplashSpec.homeEnter(t1), 1e-4f)
        // 总时长不比第 1 包（1400 + 200）长
        assertTrue(t1 <= 1600f)
        assertFalse(SplashSpec.finished(t1 - 1)); assertTrue(SplashSpec.finished(t1))
        // 单调
        var prev = -1f
        for (i in 0..35) { val v = SplashSpec.fly(t0 + i * 10f); assertTrue(v >= prev - 1e-5f); prev = v }
        // 108 视口 ↔ ic_iris_mark 视口换算：用两份 pathData 逐点核对
        val n = Regex("-?\\d+\\.?\\d*")
        fun pts(x: String) = n.findAll(Regex("pathData=\"([^\"]+)\"").find(x)!!.groupValues[1]).map { it.value.toFloat() }.toList()
        val big = pts(res("drawable/ic_launcher_foreground.xml")); val mark = pts(res("drawable/ic_iris_mark.xml"))
        assertEquals(big.size, mark.size)
        val ty = 1.56f
        for (i in big.indices step 2) {
            assertEquals(mark[i], SplashSpec.MARK_KX * big[i] + SplashSpec.MARK_TX, 0.01f)
            assertEquals(mark[i + 1] + ty, SplashSpec.MARK_KY * big[i + 1] + SplashSpec.MARK_TY, 0.01f)
        }
        assertTrue(res("drawable/ic_iris_mark.xml").contains("viewportWidth=\"65.73\"") && res("drawable/ic_iris_mark.xml").contains("translateY=\"1.560\""))
        // 落点：主页标志 62 dp、画布 330 dp 时，开屏标志缩到约 0.63（约 95 dp → 60 dp 宽），中心约在标志框正中
        val dp = 3f
        val s = SplashSpec.handoffScale(62 * dp, SplashSpec.BOX_UNITS * SplashSpec.UNIT_DP * dp)
        assertEquals((1.4776f / 65.73f * 62f) / SplashSpec.UNIT_DP, s, 1e-3f)
        assertTrue(s in 0.55f..0.7f)
        assertEquals(0.5f, SplashSpec.handoffCenterX, 0.01f); assertEquals(0.5f, SplashSpec.handoffCenterY, 0.01f)
        assertTrue(SplashSpec.FALLBACK_SCALE in 0.4f..0.9f)
    }

    @Test fun homeMarkAndWiring() {
        assertEquals(44f * 1.4f, SplashSpec.HOME_MARK_DP, 0.5f)
        assertTrue(SplashSpec.HOME_MARK_GAP_DP in 24f..32f)
        val parts = src("ui/chat/ChatScreenParts.kt")
        assertTrue(parts.contains("SplashSpec.HOME_MARK_DP.dp") && parts.contains("SplashSpec.HOME_MARK_GAP_DP.dp"))
        assertTrue(parts.contains("SplashHandoff.target = androidx.compose.ui.geometry.Rect(it.positionInRoot()") && parts.contains("SplashHandoff.target = null"))
        assertTrue(parts.contains("SplashHandoff.targetCoords = it"))
        assertTrue(parts.contains("SplashHandoff.active) 0f else 1f"))
        val splash = src("ui/splash/IridisSplash.kt")
        assertTrue(splash.contains("object SplashHandoff"))
        assertTrue(splash.contains("SplashSpec.handoffScaleX") && splash.contains("SplashSpec.FALLBACK_SCALE") && splash.contains("SplashSpec.backdropAlpha"))
        assertFalse(splash.contains("overlayAlpha"))
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("SplashHandoff.homeEnter") && main.contains("SplashHandoff.blocked"))
    }

    @Test fun aboutPageWordmarkOnly() {
        val about = src("ui/settings/SettingsScreens.kt").substringAfter("private fun AboutHeroCard()").substringBefore("\n@Composable")
        assertFalse(about.contains("ic_iris_mark"))
        assertTrue(about.contains("R.drawable.iridis_wordmark_ink") && about.contains("rotationY = spin.value"))
        assertEquals(1, Regex("rotationY = spin.value").findAll(about).count())
    }
}
