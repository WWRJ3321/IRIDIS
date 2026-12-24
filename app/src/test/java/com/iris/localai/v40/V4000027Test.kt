package com.iris.localai.v40

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.data.migrated
import com.iris.localai.data.thermalDefaults5Migrated
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta5 第 2 包（4000027）：老用户两根温度都是「无限制」的，升级时一次性改成 44 / 48。 */
class V4000027Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    @Test fun version() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta5" }) // Beta6 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000027)
        assertTrue(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta5" }.items.any { it.text.contains("升级后也改成这样") })
    }

    @Test fun bothOffBecomeDefaults() {
        val old = json.decodeFromString(AppSettings.serializer(), "{\"thermalLimitC\":0,\"thermalCutoffC\":0}").migrated()
        assertEquals(44, old.thermalLimitC); assertEquals(48, old.thermalCutoffC); assertTrue(old.thermalDefaults5)
    }

    @Test fun userChoiceKept() {
        val one = json.decodeFromString(AppSettings.serializer(), "{\"thermalLimitC\":42,\"thermalCutoffC\":0}").migrated()
        assertEquals(42, one.thermalLimitC); assertEquals(0, one.thermalCutoffC)
        val other = json.decodeFromString(AppSettings.serializer(), "{\"thermalLimitC\":0,\"thermalCutoffC\":55}").migrated()
        assertEquals(0, other.thermalLimitC); assertEquals(55, other.thermalCutoffC)
        // 迁移过以后再拉回无限制，不会被改回
        val after = AppSettings(thermalLimitC = 0, thermalCutoffC = 0, thermalDefaults5 = true).migrated()
        assertEquals(0, after.thermalLimitC); assertEquals(0, after.thermalCutoffC)
        // 新装
        val fresh = AppSettings().thermalDefaults5Migrated()
        assertEquals(44, fresh.thermalLimitC); assertEquals(48, fresh.thermalCutoffC); assertTrue(fresh.thermalDefaults5)
    }

    @Test fun compatAlwaysListed() {
        val l = com.iris.localai.components.Components.listed().map { it.id }
        assertEquals(com.iris.localai.components.Components.Id.COMPAT, l.first())
        val page = src("app/src/main/java/com/iris/localai/ui/settings/ComponentsPage.kt")
        assertTrue(page.contains("remember { Components.listed() }") && page.contains("R.string.b502_cmp_not_needed") && page.contains("if (!notNeeded || ok) Row("))
    }
}
