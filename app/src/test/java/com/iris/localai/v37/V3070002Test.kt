package com.iris.localai.v37

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.7.0 第二包（3070002）：语义控制板精简（RJ 12-17 真机「太乱、内容过多」）——只留标题 + 扁板 + 圆点；
 * 去参数格子 / 底部说明 / 「拖一下调 N 项」胶囊 / 虚线网格；自定义 = 空心圆点 + 标题右侧小灰字；
 * 设置 › 生成 去掉卡片上方重复的分组标题（滚到浮动顶栏下会露出「…控制板」）。
 */
class V3070002Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val ui get() = src("ui/settings/SemanticPadUi.kt")

    @Test fun padIsFlatNotSquare() {
        val r = com.iris.localai.ui.settings.PAD_HEIGHT_RATIO
        assertTrue(r in 0.6f..0.7f)
        assertTrue(ui.contains("aspectRatio(1f / PAD_HEIGHT_RATIO)"))
        assertFalse(ui.contains("aspectRatio(1f)"))
    }

    @Test fun cardHasOnlyTitleAndPad() {
        val u = ui
        // 参数格子、说明、胶囊都没了
        for (gone in listOf("ValueCell", "b370_pad_values", "b370_pad_hint", "b370_pad_badge", "mask.count", "pillShape", "chunked(")) assertFalse(gone, u.contains(gone))
        // 没有虚线网格、虚线圆点
        assertFalse(u.contains("dashPathEffect"))
        assertFalse(u.contains("0.25f, 0.75f"))
        // 只有一条十字：两条 drawLine
        assertEquals(2, Regex("drawLine\\(").findAll(u).count())
        // 自定义：只在 custom 时出现的小灰字
        assertTrue(u.contains("if (custom) Text(I18n.s(R.string.b370_pad_custom), style = IrisType.caption, color = c.textTertiary)"))
        // 手势不变
        assertTrue(u.contains("onDoubleTap") && u.contains("SemanticPad.CENTER") && u.contains("awaitEachGesture"))
    }

    @Test fun bothPagesUseSharedCard() {
        val gen = src("ui/settings/SettingsScreens.kt")
        assertTrue(gen.contains("SemanticPadCard(com.iris.localai.data.SemanticPad.of(s)"))
        // 不再在卡片上方加同名分组标题（叠在返回键旁的「…控制板」）
        assertFalse(gen.contains("SectionTitle(I18n.s(R.string.b370_pad_title))"))
        val sheet = src("ui/models/ModelConfigSheet.kt")
        assertTrue(sheet.contains("com.iris.localai.ui.settings.SemanticPadCard("))
        assertFalse(sheet.contains("SectionTitle(I18n.s(R.string.b370_pad_title))"))
    }

    @Test fun unusedStringsRemovedSixLanguages() {
        for (d in LANGS) {
            val x = res("$d/strings.xml")
            for (k in listOf("b370_pad_badge", "b370_pad_values", "b370_pad_hint")) assertFalse("$d $k", x.contains("name=\"$k\""))
            for (k in listOf("b370_pad_title", "b370_pad_custom", "b370_pad_strong", "b370_pad_natural", "b370_pad_conservative", "b370_pad_divergent", "b370_n7"))
                assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }

    @Test fun release() {
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070002 && Regex("versionName = \"(3\\.7\\.\\d+|4\\.0\\.\\d+( Beta\\d+)?)\"").containsMatchIn(g))
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.0" } // 3.7.1 起不再是第一条
        assertEquals(7, r.items.size)
        assertTrue(r.items.last().text.startsWith("语义控制板更简洁"))
    }
}
