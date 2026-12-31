package com.iris.localai.v37

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.7.7（3070701，RJ 12-19 18:38）：仓库清理——旧测试、无用文案、README 语言数。 */
class V3070701Test {
    private fun file(rel: String) = listOf(File(rel), File("app/$rel"), File("../$rel")).first { it.exists() }
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun releaseNotes() {
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.7" }
        assertEquals("3.7.7", r.version)
        assertEquals(2, r.items.size)
        LANGS.forEach { l -> val s = file("app/src/main/res/$l/strings.xml").readText(); assertTrue(l, s.contains("name=\"b377_n1\"") && s.contains("name=\"b377_n2\"")) }
    }

    @Test fun readmeSaysSixLanguages() {
        val zh = file("README.md").readText(); val en = file("README.en.md").readText()
        assertTrue(zh.contains("6 种界面语言") && !zh.contains("हिन्दी"))
        assertTrue(en.contains("6 UI languages") && !en.contains("हिन्दी"))
    }

    @Test fun deadStringsGone() {
        LANGS.forEach { l ->
            val s = file("app/src/main/res/$l/strings.xml").readText()
            listOf("settings_3dc3df", "tour253_speed_t", "v250_tool_files").forEach { k -> assertFalse("$l $k", s.contains("name=\"$k\"")) }
        }
    }

    @Test fun localeFilesHaveSameKeys() {
        val re = Regex("<string name=\"([^\"]+)\"")
        val base = re.findAll(file("app/src/main/res/values/strings.xml").readText()).map { it.groupValues[1] }.toSet()
        LANGS.drop(1).forEach { l ->
            val k = re.findAll(file("app/src/main/res/$l/strings.xml").readText()).map { it.groupValues[1] }.toSet()
            assertTrue("$l extra ${(k - base).take(5)}", (k - base).isEmpty())
        }
    }
}
