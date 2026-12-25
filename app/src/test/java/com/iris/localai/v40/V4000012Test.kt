package com.iris.localai.v40

import com.iris.localai.data.DeviceRecommend
import com.iris.localai.data.FormatPairs
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.ui.chat.DrawerStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta2 第 4 包（4000012，RJ 12-21）：堆叠卡动画照小米重做、输入框展开加快、Gemma 默认 LiteRT、默认推荐 Spark 1.7B + Gemma 4 E2B。 */
class V4000012Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/" + p).readText()

    @Test fun stackIsNotCrossFade() {
        val h = 200f
        // 拖动中：进来那张从对侧探出（往下拖 → 在上面），倾斜、不透明
        val inDrag = DrawerStack.incoming(0.3f, 1f, 0f, h)
        assertTrue(inDrag.dy < 0f && inDrag.tiltX > 0f && inDrag.alpha == 1f)
        assertTrue(DrawerStack.incoming(0.3f, -1f, 0f, h).dy > 0f)
        // 前面那张带阻尼跟手，拖动时不变淡
        val outDrag = DrawerStack.outgoing(60f, 1f, 0f, h)
        assertEquals(60f * DrawerStack.FOLLOW, outDrag.dy, 0.01f); assertEquals(1f, outDrag.alpha, 0f)
        // 换卡到位：进来那张归位、立直、原大；被盖住那张已隐去
        val inEnd = DrawerStack.incoming(0.3f, 1f, 1f, h)
        assertEquals(0f, inEnd.dy, 0.01f); assertEquals(0f, inEnd.tiltX, 0.01f); assertEquals(1f, inEnd.scale, 0.001f)
        assertEquals(0f, DrawerStack.outgoing(60f, 1f, 1f, h).alpha, 0.001f)
        // Beta3 第5包：一换卡被盖住那张很快淡掉（不从进来那张四周露边）
        assertEquals(0f, DrawerStack.outgoing(60f, 1f, 0.5f, h).alpha, 0f)
        assertTrue(DrawerStack.outgoing(60f, 1f, 0.05f, h).alpha > 0.5f)
        // Beta3：换卡时被盖住那张不从下面露边（往外偏移不超过缩小留出的空隙），过半开始淡出
        for (c in listOf(0.5f, 0.8f, 1f)) { val o = DrawerStack.outgoing(60f, 1f, c, h); assertTrue("c=$c", o.dy <= h * (1f - o.scale) / 2f + 0.01f) }
        val v = src("ui/chat/DrawerStack.kt")
        assertTrue(v.contains("rotationX = p.tiltX") && v.contains("dampingRatio = 0.72f") && !v.contains("alpha = 0.35f + 0.65f * t"))
    }

    @Test fun composerUnfoldsFaster() {
        val m = src("ui/motion/Motion.kt")
        assertTrue(m.contains("val Unfold = SpringToken(response = 0.27f, damping = 1.0f)"))
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("expandVertically(IrisMotion.Unfold.size(), expandFrom = Alignment.Top)"))
        assertTrue(c.contains("if (toolsShown) IrisMotion.Unfold.spec("))
    }

    @Test fun gemmaDefaultsToLiteRt() {
        val g = RecommendedCatalog.section(RecommendedCatalog.Section.CHAT).filter { it.name == "Gemma 4 E2B" }.sortedBy(RecommendedCatalog::variantRank)
        assertEquals("LiteRT", g.first().variant)
        assertEquals("LiteRT", FormatPairs.pick(g, null) { false }.variant)
        // 用户点过 Q4_0 仍尊重
        assertEquals("Q4_0", FormatPairs.pick(g, g.first { it.variant == "Q4_0" }.id) { false }.variant)
        // 非 Gemma 不变：Qwen3.5 仍默认 Q4_0
        val q = RecommendedCatalog.section(RecommendedCatalog.Section.CHAT).filter { it.name == "Qwen3.5 2B" }.sortedBy(RecommendedCatalog::variantRank)
        assertEquals("Q4_0", FormatPairs.pick(q, null) { false }.variant)
    }

    @Test fun defaultPicksSparkAndGemma() {
        val gib = 1024L * 1024 * 1024
        assertEquals(DeviceRecommend.SPARK_ID, DeviceRecommend.pickId(8 * gib, DeviceRecommend.Chip.MID))
        assertEquals(listOf(DeviceRecommend.GEMMA_ID), DeviceRecommend.extraIds(8 * gib, DeviceRecommend.Chip.ENTRY))
        assertTrue(DeviceRecommend.extraIds(4 * gib, DeviceRecommend.Chip.MID).isEmpty())
        assertEquals("Spark X2.6 1.7B", DeviceRecommend.pick(8 * gib, DeviceRecommend.Chip.MID)?.name)
        assertEquals("Gemma 4 E2B", DeviceRecommend.extras(8 * gib, DeviceRecommend.Chip.MID).single().name)
        assertFalse(DeviceRecommend.pickId(0, DeviceRecommend.Chip.MID) != null)
    }

    /** 第 5 包（4000013，RJ 12-21 13:19）：开屏卡片要点改成列表、加 Beta2 新内容；引擎不只说 MNN。 */
    @Test fun introHighlights() {
        // 测试类路径没有 Compose，按源码查：HIGHLIGHTS 五行，含工坊、长任务、引擎
        val src = File(root, "app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt").readText()
        val block = src.substringAfter("val HIGHLIGHTS").substringBefore("\n    )")
        assertEquals(6, Regex("R\\.string\\.v4i_h\\d").findAll(block).count())
        assertTrue(block.contains("R.string.v4i_h4") && block.contains("R.string.v4i_h5") && block.contains("R.string.v4i_h2"))
        val zh = File(root, "app/src/main/res/values/strings.xml").readText()
        assertTrue(zh.contains("<string name=\"v4i_h2\">引擎升级 MNN 与 LiteRT-LM</string>"))
        for (l in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            assertTrue(l, File(root, "app/src/main/res/$l/strings.xml").readText().let { it.contains("name=\"v4i_h4\"") && it.contains("name=\"v4i_h5\"") })
        val v = File(root, "app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt").readText()
        assertTrue(v.contains("0.6f / (items.size - 1)") && v.contains("stage(items.size - 1)"))
    }
}
