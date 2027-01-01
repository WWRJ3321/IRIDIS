package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.v4.V4Intro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 正式版（4000054）：版本名去掉 Beta、「此次更新」首条为 4.0.0 汇总、六种语言齐全、CHANGELOG 有 4.0.0。 */
class V4000054Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }

    @Test fun version() {
        val g = File(root, "app/build.gradle.kts").readText()
        assertTrue(Regex("versionName = \"4\\.0\\.\\d+\"").containsMatchIn(g))
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000054)
        assertEquals("", V4Intro.suffix("4.0.0-full"))
        assertEquals("4.0.0", V4Intro.fullNumber("4.0.0-full"))
    }

    @Test fun releaseNotes() {
        val r = UpdateNotes.RELEASES.first { it.version == "4.0.0" }
        assertEquals("4.0.0", r.version)
        assertEquals(9, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        assertEquals("4.0.0", UpdateNotes.find("4.0.0-full")?.version)
        assertTrue(UpdateNotes.shouldShow(true, true, "3.7.4-full", "4.0.0-full"))
        assertTrue(UpdateNotes.shouldShow(true, true, "4.0.0 Beta8-full", "4.0.0-full"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (i in 1..9) assertTrue("$dir r400_n$i", xml.contains("name=\"r400_n$i\">"))
        }
    }

    @Test fun changelog() {
        val cl = File(root, "CHANGELOG.md").readText()
        assertTrue(cl.indexOf("## 4.0.0\n") in 0 until cl.indexOf("## 4.0.0 Beta8"))
    }
}
