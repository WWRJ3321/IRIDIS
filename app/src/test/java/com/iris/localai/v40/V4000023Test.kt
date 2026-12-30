package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.components.TouchTargetMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta4 第 5 包（4000023）：上下文分隔线文字的纵向热区收紧到可见高度 ×1.25（RJ 选 B）。 */
class V4000023Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)
    private val eps = 1e-4f

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000023)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        LANGS.forEach { l -> assertFalse(l, value(l, "b407_n1").isNullOrBlank()) }
        assertTrue(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.any { it.text == value("values", "b407_n1") })
    }

    @Test fun factorIsOneConstantWithinBounds() {
        assertEquals(1.25f, TouchTargetMath.FACTOR, eps)
        assertEquals(1.15f, TouchTargetMath.MIN_FACTOR, eps)
        assertEquals(1.30f, TouchTargetMath.MAX_FACTOR, eps)
        assertTrue(TouchTargetMath.FACTOR in TouchTargetMath.MIN_FACTOR..TouchTargetMath.MAX_FACTOR)
        assertEquals(1.15f, TouchTargetMath.factor(1.0f), eps)
        assertEquals(1.15f, TouchTargetMath.factor(0f), eps)
        assertEquals(1.30f, TouchTargetMath.factor(2.0f), eps)
        assertEquals(1.30f, TouchTargetMath.factor(Float.POSITIVE_INFINITY), eps)
        assertEquals(1.25f, TouchTargetMath.factor(Float.NaN), eps)
        assertEquals(1.2f, TouchTargetMath.factor(1.2f), eps)
    }

    @Test fun targetIsOneQuarterBigger() {
        assertEquals(31.25f, TouchTargetMath.target(25f), eps) // caption 17sp 行高 + 上下 4dp
        assertEquals(30f, TouchTargetMath.target(24f), eps)
        // 倍数越界时被钳住
        assertEquals(24f * 1.30f, TouchTargetMath.target(24f, f = 3f), eps)
        assertEquals(24f * 1.15f, TouchTargetMath.target(24f, f = 1f), eps)
        // 不超上限时，结果始终落在 1.15–1.30 倍
        var v = 4f
        while (v <= 80f) {
            for (f in listOf(0.5f, 1.15f, 1.2f, 1.25f, 1.3f, 9f)) {
                val r = TouchTargetMath.target(v, f = f) / v
                assertTrue("$v $f $r", r >= 1.15f - eps && r <= 1.30f + eps)
            }
            v += 0.5f
        }
    }

    @Test fun capsAndClamps() {
        // 每边最多 10
        assertEquals(120f, TouchTargetMath.target(100f), eps)
        assertEquals(30f, TouchTargetMath.target(24f, maxSide = 10f), eps)
        assertEquals(26f, TouchTargetMath.target(24f, maxSide = 1f), eps)
        // 相邻可点元素：每边不超过间距的一半（取较小的一边，两边对称）
        assertEquals(28f, TouchTargetMath.target(24f, gapBefore = 4f), eps)
        assertEquals(26f, TouchTargetMath.target(24f, gapBefore = 8f, gapAfter = 2f), eps)
        assertEquals(24f, TouchTargetMath.target(24f, gapAfter = 0f), eps)
        assertEquals(24f, TouchTargetMath.target(24f, gapAfter = -5f), eps) // 贴着/重叠：不扩
        // 还没量出来：不扩展
        assertEquals(0f, TouchTargetMath.target(0f), eps)
        assertEquals(0f, TouchTargetMath.target(-3f), eps)
        assertEquals(0f, TouchTargetMath.target(Float.NaN), eps)
    }

    @Test fun onlyDividerTextsUseIt() {
        val cc = src("app/src/main/java/com/iris/localai/ui/chat/ContextControls.kt")
        assertEquals(2, Regex("CappedTouchTarget \\{ m ->").findAll(cc).count())
        assertEquals(2, Regex("modifier = m\\.clip\\(IrisRadius\\.pillShape\\)\\.clickable\\(onClick = onClear\\)\\.padding\\(horizontal = IrisDimens\\.space8, vertical = IrisDimens\\.space4\\)").findAll(cc).count())
        val comp = src("app/src/main/java/com/iris/localai/ui/components/CappedTouchTarget.kt")
        assertTrue(comp.contains("LocalViewConfiguration provides"))
        assertTrue(comp.contains("DpSize(base.minimumTouchTargetSize.width, minH)")) // 横向不变
        assertFalse(comp.contains("minimumInteractiveComponentSize"))
        // 其余 6 处按 RJ 的选择保持原样
        val others = listOf("ui/chat/ComposerVoiceSkills.kt", "ui/chat/ChatBanners.kt", "ui/character/CharactersPage.kt",
            "ui/chat/MessageItem.kt", "ui/markdown/RichViews.kt", "ui/components/Buttons.kt")
        others.forEach { assertFalse(it, src("app/src/main/java/com/iris/localai/$it").contains("CappedTouchTarget")) }
    }
}
