package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 正式版第2包（4000055，RJ 12-31）：更新历史并成一条 4.0.0、去掉「预览圣诞雪」、开屏卡片六行换内容。 */
class V4000055Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun historyMerged() {
        assertFalse(UpdateNotes.RELEASES.any { it.version.startsWith("4.0.0 ") })
        assertEquals("4.0.0", UpdateNotes.RELEASES[0].version)
        assertEquals("3.7.8", UpdateNotes.RELEASES[1].version)
        val r = UpdateNotes.RELEASES[0]
        assertEquals(8, r.of(UpdateNotes.Tag.FEATURE).size)
        assertEquals(1, r.of(UpdateNotes.Tag.FIX).size)
        // 测试版用户升级到正式版照样看到 4.0.0
        assertEquals("4.0.0", UpdateNotes.find("4.0.0-full")?.version)
        assertTrue(UpdateNotes.shouldShow(true, true, "4.0.0 Beta8-full", "4.0.0-full"))
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            assertFalse(l, Regex("name=\"(b40\\d_n\\d+|b50\\d_n\\d+|b601_n\\d+|b7\\d\\d_n\\d+|b801_n\\d+|r400_n1[0-2])\"").containsMatchIn(s))
            for (i in 1..9) assertTrue("$l r400_n$i", Regex("name=\"r400_n$i\">[^<]+<").containsMatchIn(s))
        }
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000055)
    }

    @Test fun snowPreviewGone() {
        assertFalse(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("snow_preview"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/v4/Workshop.kt").contains("startPreview"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/v4/ChristmasSnow.kt").contains("SnowPreview"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("SnowPreview"))
        LANGS.forEach { l -> assertFalse(l, src("app/src/main/res/$l/strings.xml").contains("name=\"snow_preview\"")) }
        // 「重看 V4 开屏」发布前才关，这一包还在
        assertTrue(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("R.string.v4i_replay"))
    }

    @Test fun introCard() {
        val block = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt").substringAfter("val HIGHLIGHTS").substringBefore("\n    )")
        val keys = Regex("R\\.string\\.(v4i_h\\d)").findAll(block).map { it.groupValues[1] }.toList()
        assertEquals(listOf("v4i_h1", "v4i_h8", "v4i_h6", "v4i_h5", "v4i_h9", "v4i_h4"), keys)
        val zh = src("app/src/main/res/values/strings.xml")
        for (k in keys) {
            val v = Regex("<string name=\"$k\">(.*?)</string>").find(zh)!!.groupValues[1]
            assertTrue(k, v.length <= 18 && v.none { it in "：，、。；" })
            assertFalse(k, v.contains("小游戏") || v.contains("开屏"))
        }
    }
}
