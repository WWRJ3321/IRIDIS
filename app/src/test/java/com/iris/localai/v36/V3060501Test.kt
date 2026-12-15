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

    @Test fun wired() {
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("modern: Boolean = false") && c.contains("showEar = !modern") && c.contains("FIELD_MIN_MODERN_DP") && !src("ui/chat/ComposerModern.kt").contains("DotText"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("modern = !settings.classicComposer"))
        assertTrue(src("ui/chat/ComposerAttachTray.kt").contains("if (showEar) Box("))
        assertTrue(src("data/Models.kt").contains("val classicComposer: Boolean = false"))
    }

    /** 3.6.5 第四包：故障输入降频、模糊、粒子聚合。 */
    @Test fun glitchSlowBlurParticles() {
        val G = com.iris.localai.ui.chat.GlitchInput
        assertEquals(0, G.scrambleTick(1000, 1000)); assertEquals(0, G.scrambleTick(1000 + G.SCRAMBLE_MS - 1, 1000))
        assertEquals(1, G.scrambleTick(1000 + G.SCRAMBLE_MS, 1000))
        assertTrue(G.SCRAMBLE_MS >= 100)
        assertEquals(0f, G.blurRadius(1f, 40f), 0f); assertTrue(G.blurRadius(0f, 40f) > 8f)
        assertEquals(1f, G.gather(G.resolveAt(2, 5), 2, 5), 1e-4f)
        assertEquals(0f, G.gather(0f, 4, 5), 0f)
        assertEquals(0f, G.particleAlpha(1f, 1f), 0f); assertEquals(1f, G.particleAlpha(1f, 0f), 0f)
        val a = G.scatter(7, 3, 2); val b = G.scatter(7, 3, 2); assertEquals(a, b)
        val d = kotlin.math.sqrt(a.first * a.first + a.second * a.second); assertTrue(d in 0.59f..1.51f)
        val src = src("ui/chat/ComposerGlitch.kt")
        assertTrue(src.contains("BlurMaskFilter") && src.contains("GlyphDots.of(") && !src.contains("frame / 2"))
    }
}
