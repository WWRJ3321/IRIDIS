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

    private fun lum(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
}
