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
        // 4.0.0 Beta6（U8）：经典输入框死分支删掉，不再有 modern 参数；新输入框不露耳朵
        assertTrue(!c.contains("modern: Boolean = false") && c.contains("showEar = false") && c.contains("FIELD_MIN_MODERN_DP") && !src("ui/chat/ComposerModern.kt").contains("DotText"))
        assertFalse(src("ui/chat/ChatScreen.kt").contains("modern = true")) // 3.7.5 经典输入框已砍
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

    /** 3.6.5 第五包：思考条「关」、灯泡光芒按档位、布局页工具换序。 */
    @Test fun thinkOffAndLayoutReorder() {
        val T = com.iris.localai.ui.chat.ThinkLevelBar
        assertEquals(1, T.barCurrent(false, 3)); assertEquals(4, T.barCurrent(true, 3)); assertEquals(3, T.barCurrent(true, 0))
        assertEquals(0, T.barPick(1)); assertEquals(3, T.barPick(4))
        assertEquals(4, T.indexAt(999f, 100f, 4)); assertEquals(3, T.indexAt(999f, 100f))
        val l = HomeLayout.DEFAULT
        val before = ComposerModernStyle.tools(l)
        val moved = ComposerModernStyle.reorder(l, before.last(), 0)
        val after = ComposerModernStyle.tools(moved)
        assertEquals(before.last(), after.first()); assertEquals(before.toSet(), after.toSet())
        for (r in HomeLayout.Row.entries) assertEquals(l.count(r), moved.count(r))
        assertEquals(l, ComposerModernStyle.reorder(l, before.first(), 0))
        assertEquals(l, ComposerModernStyle.reorder(l, HomeItem.VOICE, 0))
        val icons = src("ui/icons/IrisIcons.kt"); assertTrue(icons.contains("ThinkHigh") && icons.contains("fun think("))
        assertTrue(src("ui/settings/LayoutPage.kt").contains("ModernComposerPreview("))
    }
}
