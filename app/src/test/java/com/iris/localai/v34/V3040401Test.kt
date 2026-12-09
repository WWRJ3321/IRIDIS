package com.iris.localai.v34

import com.iris.localai.ui.components.EdgeFade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.4（3040401）：聊天上下边缘的模糊由硬切改为从 0 渐变。 */
class V3040401Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    // ---- 1 边缘模糊渐变，无分界线

    @Test fun edgeBlurRampsWithoutSeam() {
        val s = EdgeFade.stops(1000f, 100f, 200f)
        // 内容区不糊，屏幕边缘最糊
        assertEquals(0f, EdgeFade.blurWeightAt(0.5f, s), 0f)
        assertEquals(1f, EdgeFade.blurWeightAt(0f, s), 1e-5f)
        assertEquals(1f, EdgeFade.blurWeightAt(1f, s), 1e-5f)
        // 每一小步的变化都很小 = 没有硬切的跳变
        var prev = EdgeFade.blurWeightAt(0f, s)
        for (i in 1..1000) {
            val w = EdgeFade.blurWeightAt(i / 1000f, s)
            assertTrue("jump at $i", kotlin.math.abs(w - prev) < 0.03f)
            assertTrue(w in 0f..1f)
            prev = w
        }
        // 顶部单调：越靠边越糊
        for (i in 1..100) assertTrue(EdgeFade.blurWeightAt((i - 1) / 1000f, s) >= EdgeFade.blurWeightAt(i / 1000f, s))
        // 遮罩色标递增、首尾覆盖
        val bs = EdgeFade.blurStops(s)
        for (i in 1 until bs.size) assertTrue(bs[i].first > bs[i - 1].first)
        assertEquals(0f, bs.first().first, 0f); assertEquals(1f, bs.last().first, 1e-6f)
        // 只有顶部、没有底部渐隐区时也不出错
        val t = EdgeFade.stops(1000f, 100f, 0f)
        assertEquals(0f, EdgeFade.blurWeightAt(0.99f, t), 0f)
        assertTrue(EdgeFade.blurStops(t).isNotEmpty())
        // 代码：不再用 clipRect 硬切，改为两层交叉淡化
        val code = src("ui/components/EdgeFade.kt")
        assertFalse(code.contains("clipRect("))
        assertTrue(code.contains("sharpMask") && code.contains("blurMask"))
    }
}
