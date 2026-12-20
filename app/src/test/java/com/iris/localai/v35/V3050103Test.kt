package com.iris.localai.v35

import com.iris.localai.I18nPure
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.1 第 3 包（3050103）：去掉印地语（I-037，7 → 6 种界面语言，德语保留），选过印地语的平稳回落。 */
class V3050103Test {
    private fun root(p: String) = listOf(File(p), File("../$p")).first { it.exists() }.readText()
    private val resDir = listOf(File("app/src/main/res"), File("src/main/res")).first { it.isDirectory }
    private val six = listOf("zh-CN", "zh-TW", "en", "ja", "de", "es")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050103); assertTrue(Regex("versionName = \"(3\\.[567]\\.[0-9]|4\\.0\\.[0-9])").containsMatchIn(g)) // 3.5.2 起版本往上走
        // 3.5.2 拆分：「6 种语言」这条挪到 3.5.2
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.2" }
        assertTrue(r.items.size in 1..5)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.any { it.text.contains("印地语") && it.text.contains("6 种语言") })
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("未真机") })
        for (d in langs) assertTrue(d, root("app/src/main/res/$d/strings.xml").contains("name=\"b351_n6\""))
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("3.5.1 第 3 包（3050103）"))
        assertTrue(ch.indexOf("3.5.1 第 3 包（3050103）") < ch.indexOf("3.5.1 第 2 包（3050102）"))
    }

    @Test fun pickerHasSixWithoutHindi() {
        assertEquals(six, I18nPure.LANGS.map { it.first })
        assertFalse(I18nPure.LANGS.any { it.first == "hi" || it.second == "हिन्दी" })
        assertTrue(I18nPure.LANGS.any { it.first == "de" && it.second == "Deutsch" }) // 德语保留
        assertTrue("hi" in I18nPure.REMOVED)
        assertNull(I18nPure.replyLine("hi"))
        assertTrue(I18nPure.replyLine("de")!!.contains("German"))
    }

    @Test fun noHindiResourcesOrLocaleConfig() {
        val dirs = resDir.listFiles()!!.map { it.name }
        assertTrue(dirs.none { it == "values-hi" || it.startsWith("values-hi-") || it.startsWith("values-b+hi") })
        val cfg = File(resDir, "xml/locales_config.xml").readText()
        assertFalse(cfg.contains("android:name=\"hi"))
        // locales_config 与选择列表一致（zh-HK / zh-MO 走繁中）
        val tags = Regex("android:name=\"([^\"]+)\"").findAll(cfg).map { it.groupValues[1] }.toList()
        assertEquals(six.toSet(), tags.map(I18nPure::normalize).toSet())
        // 有字符串的语言目录正好 6 个（含默认简中）
        val withStrings = dirs.filter { it == "values" || Regex("values-[a-z]{2}(-r[A-Z]{2})?").matches(it) }
            .filter { File(resDir, "$it/strings.xml").isFile }
        assertEquals(langs.toSet(), withStrings.toSet())
        val g = root("app/build.gradle.kts")
        assertFalse(Regex("resConfigs?\\([^)]*\"hi\"|localeFilters[^\\n]*\"hi\"|resourceConfigurations[^\\n]*\"hi\"").containsMatchIn(g))
        val i18n = root("app/src/main/java/com/iris/localai/I18n.kt")
        assertFalse(i18n.contains("हिन्दी")); assertFalse(i18n.contains("\"Hindi\""))
    }

    @Test fun chosenHindiFallsBack() {
        // 选过印地语：系统首选还支持 → 跟随系统
        assertEquals("", I18nPure.fallbackFor("hi", listOf("en-US")))
        assertEquals("", I18nPure.fallbackFor("hi-IN", listOf("zh-Hans-CN", "hi-IN")))
        assertEquals("", I18nPure.fallbackFor("hi", listOf("de-DE")))
        // 系统首选是印地语、后面有支持的 → 那一项（跟随系统会掉回默认简中）
        assertEquals("en", I18nPure.fallbackFor("hi", listOf("hi-IN", "en-IN")))
        assertEquals("zh-TW", I18nPure.fallbackFor("hi", listOf("hi-IN", "zh-Hant-HK")))
        // 一个都不支持 / 读不到 → 英语
        assertEquals("en", I18nPure.fallbackFor("hi", listOf("hi-IN")))
        assertEquals("en", I18nPure.fallbackFor("hi", listOf("fr-FR")))
        assertEquals("en", I18nPure.fallbackFor("hi", emptyList()))
    }

    @Test fun followSystemOnHindiPhone() {
        assertEquals("en", I18nPure.fallbackFor("", listOf("hi-IN")))
        assertEquals("en", I18nPure.fallbackFor("", listOf("hi-IN", "en-GB")))
        assertEquals("ja", I18nPure.fallbackFor("", listOf("hi-IN", "ja-JP")))
    }

    @Test fun othersUntouched() {
        for (t in six) assertNull(t, I18nPure.fallbackFor(t, listOf("hi-IN")))
        assertNull(I18nPure.fallbackFor("", listOf("en-US")))
        assertNull(I18nPure.fallbackFor("", listOf("fr-FR"))) // 别的不支持的系统语言保持原样
        assertNull(I18nPure.fallbackFor("", emptyList()))
        assertNull(I18nPure.fallbackFor("zh-Hant-TW", listOf("hi-IN")))
    }

    @Test fun appliedAtStartup() {
        val i18n = root("app/src/main/java/com/iris/localai/I18n.kt")
        val init = i18n.substringAfter("fun init(context: Context) {").substringBefore("}")
        assertTrue(init.contains("dropRemoved(app)"))
        assertTrue(init.indexOf("dropRemoved(app)") < init.indexOf("override ="))
        val body = i18n.substringAfter("private fun dropRemoved").substringBefore("/** For Activity.attachBaseContext")
        assertTrue(body.contains("runCatching") && body.contains("I18nPure.fallbackFor") && body.contains("LocaleManager") && body.contains("putString(KEY"))
        assertTrue(root("app/src/main/java/com/iris/localai/IrisApp.kt").contains("I18n.init(this)"))
    }
}
