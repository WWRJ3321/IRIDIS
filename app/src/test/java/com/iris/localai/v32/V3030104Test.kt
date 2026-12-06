package com.iris.localai.v32

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.1 第 4 包：新编号规则；说明小字后面不能直接贴一张无标题卡片。 */
class V3030104Test {
    private fun root(): File = listOf(File("."), File("..")).first { File(it, "app/build.gradle.kts").exists() }

    @Test fun versionCodeEncodesName() {
        val g = File(root(), "app/build.gradle.kts").readText()
        val vc = Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt()
        val name = Regex("versionName = \"([0-9.]+)").find(g)!!.groupValues[1].split('.').map { it.toInt() }
        assertEquals(name[0] * 1_000_000 + name[1] * 10_000 + name[2] * 100, vc / 100 * 100)
        assertTrue(vc % 100 >= 1)
    }

    @Test fun footnoteNeverTouchesNextCard() {
        val bad = mutableListOf<String>()
        File(root(), "app/src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val lines = f.readLines()
            lines.forEachIndexed { i, l ->
                if ("GroupFootnote(" !in l || "fun GroupFootnote" in l) return@forEachIndexed
                val next = lines.drop(i + 1).map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("//") } ?: return@forEachIndexed
                if (next.startsWith("SettingsGroup") || next.startsWith("IrisCard(")) bad += "${f.name}:${i + 1}"
            }
        }
        assertTrue(bad.toString(), bad.isEmpty())
    }
}
