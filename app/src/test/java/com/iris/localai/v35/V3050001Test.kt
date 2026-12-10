package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.splash.IridisBrand
import com.iris.localai.ui.splash.SplashGate
import com.iris.localai.ui.splash.SplashSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.0（3050001）：品牌——新图标（DM 一张）、开屏 variant10d、App 内新标志。 */
class V3050001Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(g.contains("versionCode = 3050001")); assertTrue(g.contains("versionName = \"3.5.0\""))
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.5.0", r.version)
        assertEquals(4, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("未真机") })
        for (d in langs) {
            val x = res("$d/strings.xml")
            for (k in listOf("b350_n1", "b350_n2", "b350_n3", "b350_n4")) assertTrue("$d $k", x.contains("name=\"$k\""))
            assertFalse("$d v311_icon", x.contains("name=\"v311_icon"))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.0") in 0 until ch.indexOf("## 3.4.6"))
        assertTrue(ch.contains("3050001"))
    }

    @Test fun launcherIconIsDmOnly() {
        val fg = res("drawable/ic_launcher_foreground.xml")
        assertTrue(fg.contains("#6E80FF") && fg.contains("#2DB8F2"))
        assertTrue(res("drawable/ic_launcher_background.xml").contains("#1C1A3A"))
        assertTrue(res("drawable/ic_launcher_monochrome.xml").contains("fillType=\"evenOdd\""))
        for (m in listOf("ic_launcher", "ic_launcher_round")) {
            val x = res("mipmap-anydpi-v26/$m.xml")
            assertTrue(x.contains("@drawable/ic_launcher_foreground") && x.contains("@drawable/ic_launcher_background") && x.contains("@drawable/ic_launcher_monochrome"))
        }
        // 前景、单色、App 内标志都是同一形状（十块）
        val d = Regex("pathData=\"([^\"]+)\"").find(fg)!!.groupValues[1]
        assertEquals(10, d.count { it == 'M' })
        assertTrue(res("drawable/ic_launcher_monochrome.xml").contains(d))
        for (gone in listOf("mipmap-anydpi-v26/ic_launcher_night.xml", "mipmap-anydpi-v26/ic_launcher_aurora.xml",
            "drawable/ic_launcher_background_night.xml", "drawable/ic_launcher_foreground_night.xml", "drawable/ic_launcher_background_aurora.xml")) {
            assertFalse(gone, file("app/src/main/res/$gone").exists())
        }
        assertFalse(file("app/src/main/java/com/iris/localai/ui/settings/AppIcons.kt").exists())
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("AppIconPicker"))
        val manifest = root("app/src/main/AndroidManifest.xml")
        assertEquals(4, Regex("android:icon=\"@mipmap/ic_launcher\"").findAll(manifest).count())
    }

    @Test fun inAppMarksAreNew() {
        val mark = res("drawable/ic_iris_mark.xml")
        assertTrue(mark.contains("#FF5B6FF5"))
        assertEquals(10, Regex("pathData=\"([^\"]+)\"").find(mark)!!.groupValues[1].count { it == 'M' })
        assertTrue(res("drawable/ic_stat_iris.xml").contains("#FFFFFFFF"))
        assertEquals(0xFF5B6FF5L, IridisBrand.MARK)
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("R.drawable.ic_iris_mark"))
        assertTrue(src("ui/welcome/WelcomeScreen.kt").contains("IridisBrand.MARK"))
        assertTrue(src("ui/chat/ChatScreenParts.kt").contains("IridisBrand.MARK"))
        assertFalse(src("floating/FloatingService.kt").contains("0xFF5660F0"))
    }

    @Test fun systemSplashIsWhiteAndOldAvdGone() {
        assertFalse(file("app/src/main/res/drawable/iridis_splash_anim.xml").exists())
        assertFalse(file("app/src/main/res/drawable/iridis_splash_branding.xml").exists())
        assertFalse(file("app/src/main/res/drawable-night/iridis_splash_branding.xml").exists())
        for (d in listOf("values", "values-night")) {
            val t = res("$d/themes.xml")
            assertTrue(t.contains("windowSplashScreenBackground\">@color/splash_background"))
            assertFalse(t.contains("windowSplashScreenAnimationDuration"))
        }
        assertEquals(0xFFFFFFFFL, SplashSpec.BACKGROUND)
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("SplashGate.claim()") && main.contains("IridisSplash"))
    }

    @Test fun splashTimingAndColors() {
        assertEquals(10, SplashSpec.PIECES.size)
        assertEquals(5, SplashSpec.PIECES.count { it.outer })
        assertEquals(1150, SplashSpec.PIECE_MS)
        assertEquals(1400, SplashSpec.TOTAL_MS)
        assertEquals(0xFF5B6FF5L, SplashSpec.BRAND)
        assertEquals(listOf(0xFFA88CFFL, 0xFF6A86FFL, 0xFF3FC2F2L, 0xFF9C8BFFL), SplashSpec.GRADIENT.map { it.second })
        // 外圈先、内圈晚 40 ms；顺时针错开不超过 80 ms
        assertTrue(SplashSpec.PIECES.filter { it.outer }.all { it.delayMs in 0f..80f })
        assertTrue(SplashSpec.PIECES.filter { !it.outer }.all { it.delayMs in 40f..120f })
        assertEquals(0f, SplashSpec.PIECES.filter { it.outer }.minOf { it.delayMs }, 0.01f)
        assertTrue(SplashSpec.lastPieceEndMs <= SplashSpec.TOTAL_MS)
        // 缓动 cubic-bezier(0.3,0,0,1)：两端固定、单调、无回弹
        assertEquals(0f, SplashSpec.ease(0f), 1e-4f); assertEquals(1f, SplashSpec.ease(1f), 1e-4f)
        var prev = 0f
        for (i in 1..100) { val v = SplashSpec.ease(i / 100f); assertTrue(v >= prev - 1e-5f && v <= 1f + 1e-5f); prev = v }
        val o = SplashSpec.PIECES.first { it.outer }; val n = SplashSpec.PIECES.first { !it.outer }
        assertEquals(70f, SplashSpec.rotation(o, 0f), 0.01f)
        assertEquals(-70f, SplashSpec.rotation(n, 0f), 0.01f)
        assertEquals(2.3f, SplashSpec.scale(o, 0f), 0.001f)
        assertEquals(0f, SplashSpec.alpha(o, 0f), 0.001f)
        for (p in SplashSpec.PIECES) {
            val end = SplashSpec.TOTAL_MS.toFloat()
            assertEquals(0f, SplashSpec.rotation(p, end), 0.01f)
            assertEquals(1f, SplashSpec.scale(p, end), 0.001f)
            assertEquals(1f, SplashSpec.alpha(p, end), 0.001f)
            assertEquals(0f, SplashSpec.blurUnits(p, end), 0.001f)
        }
        // 模糊 15→0（480 px 参考 = 72 单位）
        assertEquals(15f * 72f / 480f, SplashSpec.blurUnits(o, 0f), 0.001f)
        // 颜色：0.7 s 前是渐变，1.3 s 起全是品牌色；转角 200°→0
        assertEquals(0f, SplashSpec.brandMix(700f), 1e-4f)
        assertEquals(1f, SplashSpec.brandMix(1300f), 1e-4f)
        assertTrue(SplashSpec.stopsAt(1300f).all { it.second == 0xFF5B6FF5L })
        assertEquals(200f, SplashSpec.gradientRotation(0f), 0.01f)
        assertEquals(0f, SplashSpec.gradientRotation(1300f), 0.01f)
        // 光晕 1.0 s 前保持，之后退掉
        assertEquals(SplashSpec.HALO_ALPHA, SplashSpec.haloAlpha(900f), 1e-4f)
        assertTrue(SplashSpec.haloAlpha(1300f) < SplashSpec.HALO_ALPHA)
        assertEquals(0f, SplashSpec.haloAlpha(1600f), 1e-4f)
        // 1.4 s 后 0.2 s 淡出
        assertEquals(1f, SplashSpec.overlayAlpha(1400f), 1e-4f)
        assertEquals(0f, SplashSpec.overlayAlpha(1600f), 1e-4f)
        assertFalse(SplashSpec.finished(1599f)); assertTrue(SplashSpec.finished(1600f))
    }

    @Test fun splashPlaysOncePerProcess() {
        // 同一进程只有第一次为 true（其他测试不会调用 claim）
        val first = SplashGate.claim()
        assertFalse(SplashGate.claim())
        assertTrue(first)
    }
}
