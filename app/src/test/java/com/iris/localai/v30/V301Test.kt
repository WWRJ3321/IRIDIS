package com.iris.localai.v30

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0.1：视觉层次优化（源码级检查，测试 classpath 无 Compose）。 */
class V301Test {
    private fun src(p: String) = File("src/main/java/com/iris/localai/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun notesFirst() {
        assertEquals("3.0.1", UpdateNotes.RELEASES.first().version)
        assertEquals("3.0.1", UpdateNotes.find("3.0.1-full")?.version)
    }

    @Test fun typeScale() {
        val t = src("ui/theme/Tokens.kt")
        assertTrue(t.contains("val rowStrong = TextStyle(fontSize = IrisFontSize.M, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)"))
        assertTrue(t.contains("val sectionHeader = TextStyle(fontSize = IrisFontSize.S, lineHeight = 18.sp, fontWeight = FontWeight.Medium)"))
        assertTrue(t.contains("val mdH1 = TextStyle(fontSize = IrisFontSize.L, lineHeight = 29.sp, fontWeight = FontWeight.Bold"))
    }

    @Test fun tertiaryLegible() {
        val t = src("ui/theme/Theme.kt")
        assertTrue(t.contains(".let { Legibility.apply(it) }"))
        // light 默认：0x8C 往 0x5E 拉一半 → 0x75，对白底约 4.6:1
        val light = 0x8C + ((0x5E - 0x8C) * 0.5f)
        assertTrue(contrast(light.toInt(), 0xFF) >= 4.5)
    }

    @Test fun breadcrumbsKeepSize() {
        assertTrue(src("ui/files/FilesScreen.kt").contains("IrisType.crumbStrong else IrisType.secondary"))
        assertTrue(src("ui/agent/FilesPage.kt").contains("IrisType.crumbStrong else IrisType.secondary"))
    }

    @Test fun glyphsStayQuiet() {
        val t = src("ui/theme/Theme.kt")
        assertTrue(t.contains("quietGlyph = if (c.quietGlyph != Color.Unspecified) c.quietGlyph else c.textTertiary"))
        // 图标用原三级灰：浅色 0x8C 对白底 ≥ 3:1（非文字图形），且比加深后的小字浅
        assertTrue(contrast(0x8C, 0xFF) >= 3.0)
        assertTrue(0x8C > 0x75)
        assertTrue(src("ui/components/Lists.kt").contains("tint = Iris.colors.glyph, modifier = Modifier.size(IrisDimens.iconMedium)"))
        val m = src("ui/chat/MessageItem.kt")
        assertTrue(m.contains("tint = if (speaking) c.text else c.glyph"))
        assertTrue(!m.contains("iconSize = iconSize, tint = c.textTertiary"))
    }

    @Test fun headingAir() {
        assertTrue(src("ui/markdown/MarkdownView.kt").contains("if (block.level <= 2) IrisDimens.space12 else IrisDimens.space4"))
    }

    @Test fun softBarNoBand() {
        // r3 简约: only the status bar is covered, no band under the pills
        val k = src("ui/components/Kit.kt")
        assertTrue(k.contains("if (softStyle()) androidx.compose.foundation.layout.Column(Modifier.matchParentSize())"))
        assertTrue(k.contains("windowInsetsTopHeight(androidx.compose.foundation.layout.WindowInsets.statusBars)"))
        assertTrue(!k.contains("LocalSolidBackground.current || softStyle()"))
    }

    @Test fun appearanceTidy() {
        val s = src("ui/settings/SettingsScreens.kt")
        assertTrue(!s.contains("I18n.s(R.string.v250_style) + \" · \""))
        assertTrue(s.contains("SectionTitle(I18n.s(R.string.v250_style))"))
        assertTrue(s.contains("I18n.s(R.string.b301_mode), icon = IrisIcons.Contrast"))
        assertTrue(s.contains("icon = IrisIcons.Island"))
        assertTrue(src("ui/settings/AppearanceTheme.kt").contains("icon = IrisIcons.Palette"))
    }

    @Test fun kbMarksTidy() {
        val k = com.iris.localai.knowledge.KbPrompt
        assertEquals("故事。主角是兔子。¹", k.tidyMarks("故事。主角是兔子。[1]", 1))
        assertEquals("故事。主角是兔子¹。", k.tidyMarks("故事 [1]。主角是兔子 [1]。", 1))
        assertEquals("见¹˒²", k.tidyMarks("见 [1][2]", 2))
        assertEquals("数组 a[3]", k.tidyMarks("数组 a[3]", 2))
        assertEquals("```\nx [1]\n```", k.tidyMarks("```\nx [1]\n```", 1))
        val src = listOf("疯狂动物城.md · 第 1 段", "疯狂动物城.md · 第 2 段")
        assertEquals(listOf(src[0]), k.cited("《疯狂动物城》讲述了故事 [1]。", src))
        assertEquals(src, k.cited("《疯狂动物城》讲述了故事。", src))
    }

    @Test fun morphNoCooldown() {
        val t = src("ui/chat/ChatTopBar.kt")
        assertTrue(t.contains("if (expanded) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier"))
        assertTrue(t.contains("onClickLabel = closeLabel, enabled = expanded"))
    }

    @Test fun pasteBarFollows() {
        assertTrue(src("ui/chat/Composer.kt").contains("LocalTextToolbar provides fieldToolbar"))
        assertTrue(src("ui/chat/SelectionMenu.kt").contains("internal class FieldToolbar"))
    }

    private fun lum(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
}
