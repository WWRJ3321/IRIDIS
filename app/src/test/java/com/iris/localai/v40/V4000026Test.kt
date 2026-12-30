package com.iris.localai.v40

import com.iris.localai.components.Components
import com.iris.localai.data.AppSettings
import com.iris.localai.data.ThermalSlider
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4.0.0 Beta5 第 1 包（4000026，RJ 12-23，GitHub #41 #42）：
 * 老芯片兼容引擎改组件；组件先走 Release 附件、可本地导入；温度默认 44 / 48、45°C 起提醒、拉到无限制要确认；删设置右上角小地球。
 */
class V4000026Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun ui(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta5" }) // Beta6 起不再是首位
        assertEquals("4.0.0 Beta4", UpdateNotes.RELEASES[UpdateNotes.RELEASES.indexOfFirst { it.version == "4.0.0 Beta5" } + 1].version)
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000026)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[5-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        val keys = listOf("b501_cmp_compat", "b501_cmp_compat_sub", "b501_cmp_import", "b501_cmp_page", "b501_cmp_import_note", "b501_cmp_imported",
            "b501_cmp_unknown", "b501_hot_warn", "b501_unl_title", "b501_unl_limit_msg", "b501_unl_cutoff_msg", "b501_unl_ok",
            "b501_n1", "b501_n2", "b501_n3", "b501_n4", "b501_n5")
        for (k in keys) LANGS.forEach { l -> assertFalse("$l $k", value(l, k).isNullOrBlank()) }
        for (k in listOf("b501_cmp_imported", "b501_cmp_unknown")) LANGS.forEach { l -> assertTrue("$l $k", value(l, k)!!.contains("%1\$s")) }
        assertFalse(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta5" }.items.any { it.text.contains("未测试") })
    }

    // ---- #41 老芯片兼容引擎组件
    @Test fun compatComponent() {
        val s = Components.COMPAT
        assertEquals(Components.Id.COMPAT, s.id)
        assertEquals("llama-compat", s.id.dir)
        assertEquals(listOf("libiris_llama_compat.so"), s.files.map { it.name })
        assertEquals(38146809L, s.installedBytes)
        assertEquals(Components.COMPAT, Components.spec(Components.Id.COMPAT))
        // 兼容库只在 Release 里，不退回分支
        val urls = s.urls(s.files[0])
        assertEquals("https://github.com/WWRJ3321/IRIDIS/releases/download/components-r1/libiris_llama_compat.so.gz", urls.first())
        assertFalse(urls.any { it.contains("raw.githubusercontent.com") })
        val native = ui("engine/llama/LlamaNative.kt")
        assertTrue(native.contains("Components.loadCompat(appContext)"))
        assertFalse("不再叫人去找 legacy 安装包", native.contains("v250_compat_needed"))
        assertTrue(ui("IrisApp.kt").contains("LlamaNative.appContext = this"))
        assertTrue(ui("engine/llama/LlamaEngine.kt").contains("Components.askMissing(com.iris.localai.components.Components.Id.COMPAT)"))
        assertTrue(ui("ui/settings/ComponentsPage.kt").contains("Components.Id.COMPAT -> I18n.s(R.string.b501_cmp_compat)"))
    }

    // ---- #42 组件：Release 优先、镜像、再退回分支
    @Test fun releaseFirst() {
        val s = Components.LITERT
        val f = s.files[0]
        val urls = s.urls(f)
        assertEquals("https://github.com/WWRJ3321/IRIDIS/releases/download/components-r1/libLiteRt.so.gz", urls[0])
        assertTrue(urls[1].endsWith(urls[0]) && urls[1] != urls[0]) // 镜像
        assertTrue(urls.contains(s.url(f)))                           // 最后退回分支
        assertTrue(urls.indexOf(s.url(f)) > urls.indexOf(urls[0]))
        assertTrue(ui("components/Components.kt").contains("for (u in s.urls(f))"))
        assertEquals(urls.size, urls.toSet().size)
    }

    // ---- #42 本地导入：按 SHA-256 + 大小认 .gz 或 .so
    @Test fun importMatch() {
        val list = listOf(Components.COMPAT, Components.LITERT, Components.VOICE).flatMap { s -> s.files.map { s to it } }
        val v = Components.VOICE_FILE
        val gz = Components.match(v.gzSha.uppercase(), v.gzSize, list)!!
        assertEquals(Components.Id.VOICE, gz.first.id); assertTrue(gz.third)
        val so = Components.match(v.sha, v.size, list)!!
        assertEquals(v, so.second); assertFalse(so.third)
        assertNull("大小不对不认", Components.match(v.sha, v.size - 1, list))
        assertNull(Components.match("00", 1, list))
        val page = ui("ui/settings/ComponentsPage.kt")
        assertTrue(page.contains("OpenMultipleDocuments()") && page.contains("Components.importFile(app, tmp)") && page.contains("Components.RELEASE_PAGE"))
    }

    // ---- #42 温度
    @Test fun thermalDefaultsAndWarn() {
        assertEquals(44, AppSettings().thermalLimitC)
        assertEquals(48, AppSettings().thermalCutoffC)
        assertFalse(ThermalSlider.warn(44)); assertTrue(ThermalSlider.warn(45)); assertTrue(ThermalSlider.warn(50)); assertFalse(ThermalSlider.warn(0))
        assertFalse("终止默认 48 不报警", ThermalSlider.warn(48, ThermalSlider.CUTOFF_WARN_C)); assertTrue(ThermalSlider.warn(50, ThermalSlider.CUTOFF_WARN_C))
        assertTrue(ThermalSlider.needsConfirm(44, 0)); assertFalse(ThermalSlider.needsConfirm(0, 0)); assertFalse(ThermalSlider.needsConfirm(44, 45))
        // 老用户存过的「无限制」（0）照旧
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val old = json.decodeFromString(AppSettings.serializer(), "{\"thermalLimitC\":0,\"thermalCutoffC\":0}")
        assertEquals(0, old.thermalLimitC); assertEquals(0, old.thermalCutoffC)
        val s = ui("ui/settings/SettingsScreens.kt")
        assertTrue(s.contains("warn = TS.warn(s.thermalLimitC)") && s.contains("warn = TS.warn(s.thermalCutoffC, TS.CUTOFF_WARN_C)"))
        assertTrue(s.contains("TS.needsConfirm(s.thermalLimitC, nv)") && s.contains("TS.needsConfirm(s.thermalCutoffC, nv)"))
        assertTrue(s.contains("R.string.b501_unl_title"))
    }

    // ---- #42 删右上角小地球
    @Test fun noGlobe() {
        val s = ui("ui/settings/SettingsScreens.kt")
        assertFalse(s.contains("showGlobe"))
        assertFalse(s.contains("R.string.b374_lang_btn"))
        assertTrue(s.contains("onOpen(SettingsPage.LANGUAGE)")) // 「界面 › 语言」入口还在
    }

    // ---- 图标再审（RJ 12-23「拼图很丑，再审一遍所有图标」）
    @Test fun icons() {
        val icons = ui("ui/icons/IrisIcons.kt")
        assertTrue(icons.contains("val Gear: ImageVector") && icons.contains("val Game: ImageVector"))
        assertEquals(118, Regex("by lazy \\{ icon\\(").findAll(icons).count())
        assertTrue(icons.contains("M7 7.5h2.9a2.6 2.6 0 1 1 4.2 0H17")) // 新拼图：上凸头 + 左凹口
        assertTrue(ui("ui/chat/HistoryDrawer.kt").contains("SETTINGS -> IrisIcons.Gear"))
        assertTrue(ui("ui/chat/MenuCapsule.kt").contains("SETTINGS -> com.iris.localai.ui.icons.IrisIcons.Gear"))
        assertTrue(ui("ui/v4/Workshop.kt").contains("icon = IrisIcons.Game"))
        assertFalse(ui("ui/v4/V4Intro.kt").contains("IrisIcons.Bolt to R.string.v4i_h7"))
        assertTrue(ui("ui/imagegen/ImageGenScreen.kt").contains("icon = IrisIcons.Sparkles)"))
        assertTrue(ui("ui/agent/KnowledgePage.kt").contains("IrisMenuItem(I18n.s(R.string.kb232_rename), IrisIcons.Rename)"))
        assertFalse(ui("ui/agent/KnowledgePage.kt").contains("else IrisIcons.Copy,"))
        assertTrue(ui("ui/toolbox/ToolboxPage.kt").contains("Tool(\"stt\", IrisIcons.Mic,"))
    }
}
