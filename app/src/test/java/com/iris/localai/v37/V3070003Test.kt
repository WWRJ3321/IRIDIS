package com.iris.localai.v37

import com.iris.localai.data.SemanticPad
import com.iris.localai.data.SemanticPad.Key
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.7.0 第三包（3070003）：语义控制板下面两行紧凑读数（RJ 12-17「看不到参数」；第一包 7 个大格子嫌乱，取中间）。
 */
class V3070003Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val ui get() = src("ui/settings/SemanticPadUi.kt")

    @Test fun defaultReadoutTwoRowsAllPlain() {
        val rows = SemanticPad.readout(SemanticPad.CENTER)
        assertEquals(2, rows.size)
        assertEquals(listOf(Key.TEMP, Key.TOP_P, Key.TOP_K, Key.MIN_P), rows[0].map { it.key })
        assertEquals(listOf(Key.REPEAT, Key.LAST_N, Key.PRESENCE), rows[1].map { it.key })
        assertEquals(listOf("0.70", "0.95", "40", "0.05"), rows[0].map { it.value })
        assertEquals(listOf("1.10", "64", "0.00"), rows[1].map { it.value })
        assertTrue(rows.flatten().none { it.changed })
    }

    @Test fun topRightChangesAllButPresenceAtEdgesHighlighted() {
        val (_, p) = SemanticPad.map(1f, 1f)
        val rows = SemanticPad.readout(p)
        assertEquals(listOf("1.30", "1.00", "100", "0.01"), rows[0].map { it.value })
        assertEquals(listOf("1.30", "256", "0.60"), rows[1].map { it.value })
        assertTrue(rows.flatten().all { it.changed })
        // 只往右拖：只有第一行变色
        val (_, px) = SemanticPad.map(0.5f, 0f)
        val r2 = SemanticPad.readout(px)
        assertTrue(r2[0].first().changed)
        assertTrue(r2[1].none { it.changed })
    }

    @Test fun customShowsActualValuesAndTopKZero() {
        val p = SemanticPad.CENTER.copy(temperature = 0.73f, topK = 0)
        assertEquals(null, SemanticPad.invert(p))
        val rows = SemanticPad.readout(p)
        assertEquals("0.73", rows[0][0].value); assertTrue(rows[0][0].changed)
        assertEquals("—", rows[0][2].value)
    }

    @Test fun maskHidesUnsupported() {
        val m = SemanticPad.Mask(minP = false, repeatPenalty = false, repeatLastN = false, presence = false)
        val rows = SemanticPad.readout(SemanticPad.CENTER, m)
        assertEquals(3, rows[0].size)
        assertTrue(rows[1].isEmpty())
        val m2 = SemanticPad.Mask(repeatLastN = false)
        assertEquals(listOf(Key.REPEAT, Key.PRESENCE), SemanticPad.readout(SemanticPad.CENTER, m2)[1].map { it.key })
    }

    @Test fun movedRows() {
        val c = SemanticPad.CENTER
        assertEquals(listOf(true, false), SemanticPad.movedRows(c, SemanticPad.map(0.6f, 0f).second))
        assertEquals(listOf(false, true), SemanticPad.movedRows(c, SemanticPad.map(0f, 0.6f).second))
        assertEquals(listOf(false, false), SemanticPad.movedRows(c, c))
    }

    @Test fun uiCompactNoCellsNoPills() {
        val u = ui
        assertTrue(u.contains("internal val PAD_READOUT_SP = 13.sp"))
        assertTrue(u.contains("PadReadout(SemanticPad.readout(paramsNow, mask)"))
        assertTrue(u.contains("if (r.changed) c.accent"))
        assertTrue(u.contains("c.textSecondary"))
        assertTrue(u.contains("FlowRow"))
        // 不截断、不加格子 / 胶囊底
        for (bad in listOf("TextOverflow.Ellipsis", "ValueCell", "pillShape", "smallShape")) assertFalse(bad, u.contains(bad))
        // 拖动中读数跟手
        assertTrue(u.contains("dragParams = p"))
        assertTrue(u.contains("val paramsNow = dragParams ?: params"))
    }

    @Test fun stringsSixLanguages() {
        for (d in LANGS) {
            val x = res("$d/strings.xml")
            for (k in listOf("b370_pad_k_temp", "b370_pad_k_repeat", "b370_pad_k_window", "b370_pad_row_x", "b370_pad_row_y", "b370_n7"))
                assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        assertTrue(res("values/strings.xml").contains("<string name=\"b370_n7\">语义控制板更简洁，下面直接显示当前数值。</string>"))
    }

    @Test fun release() {
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070003 && Regex("versionName = \"(3\\.7\\.\\d+|4\\.0\\.\\d+( Beta\\d+)?)\"").containsMatchIn(g))
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.0" } // 3.7.1 起不再是第一条
        assertEquals(7, r.items.size)
        assertEquals("语义控制板更简洁，下面直接显示当前数值。", r.items.last().text)
    }
}
