package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.0 vc342：3.2.5 开发期间（vc332–vc341）的改动合并为 3.3.0 一条更新说明，版本名改为 3.3.0。 */
class V342Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertEquals(342, Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt())
        assertTrue(g.contains("versionName = \"3.3.0\""))
    }

    @Test fun notes() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.3.0", r.version)
        assertEquals("3.3.0", UpdateNotes.find("3.3.0-full")?.version)
        assertTrue(UpdateNotes.RELEASES.none { it.version == "3.2.5" })
        assertEquals("3.2.4", UpdateNotes.RELEASES[1].version)
        val want = listOf(R.string.b330_n1, R.string.b330_n2, R.string.b330_n3, R.string.b330_n4, R.string.b330_n5, R.string.b330_n6, R.string.b330_n7)
        assertEquals(want, r.items.map { it.res })
        val all = r.items.joinToString("\n") { it.text }
        for (w in listOf("未测试", "未真机", "tok/s", "提速", "更快", "vc3", "GGUF", "llama", "mmap", "WILLNEED", "patch", "KV"))
            assertFalse(w, all.contains(w))
        val cl = root("CHANGELOG.md")
        val top = cl.substringAfter("## 3.3.0").substringBefore("### 3.3.0 开发记录")
        assertTrue(r.items.all { top.contains(it.text) })
        assertTrue(cl.indexOf("## 3.3.0") < cl.indexOf("## 3.2.4"))
        assertFalse(cl.contains("## 3.2.5"))
        for (t in listOf(cl.substringBefore("## 3.2.4"), all))
            for (w in listOf("未测试", "未真机")) assertFalse(w, t.contains(w))
    }

    @Test fun strings() {
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (i in 1..7) assertTrue("$d b330_n$i", x.contains("name=\"b330_n$i\""))
        }
    }
}
