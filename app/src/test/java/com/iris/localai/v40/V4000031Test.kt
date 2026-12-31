package com.iris.localai.v40

import com.iris.localai.agent.workspace.IridisLayout
import com.iris.localai.data.UpdateCheck
import com.iris.localai.memory.MemoryFile
import com.iris.localai.memory.MemoryItem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.0 Beta5 第 6 包（4000031）：发包必修——预发布版本比较、记忆合并迁移、通知 ID、闪退修复。 */
class V4000031Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()

    @Test fun betaGetsStableUpdate() {
        assertTrue(UpdateCheck.isNewer("v4.0.0", "4.0.0 Beta5-full"))
        assertTrue(UpdateCheck.isNewer("v4.0.0", "4.0.0 Beta5"))
        assertFalse(UpdateCheck.isNewer("v4.0.0", "4.0.0-full"))
        assertFalse(UpdateCheck.isNewer("v4.0.0", "4.0.0-compat"))
        assertTrue(UpdateCheck.compare("4.0.0 Beta5", "4.0.0 Beta4") > 0)
        assertTrue(UpdateCheck.compare("4.0.0 rc1", "4.0.0 Beta9") > 0)
        assertTrue(UpdateCheck.isNewer("v4.0.1", "4.0.0"))
        assertFalse(UpdateCheck.isNewer("v3.7.4", "4.0.0 Beta5-full"))
    }

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private fun item(id: String, text: String, t: Long) =
        MemoryItem(id = id, text = text, kind = MemoryItem.Kind.FACT, source = MemoryItem.Source.USER, createdAt = t)

    @Test fun memoryMergesInsteadOfHiding() {
        val root = Files.createTempDirectory("m31").toFile()
        val priv = File(Files.createTempDirectory("p31").toFile(), "memory").apply { mkdirs() }
        File(priv, "memory.json").writeText(json.encodeToString(MemoryFile.serializer(), MemoryFile(items = listOf(item("a", "我喜欢猫", 1), item("b", "我住在香港", 2)))))
        val shared = File(IridisLayout.sharedMemoryDir(root).apply { mkdirs() }, "memory.json")
        shared.writeText(json.encodeToString(MemoryFile.serializer(), MemoryFile(items = listOf(item("c", "我喜欢猫", 5)))))
        assertTrue(IridisLayout.migrateMemory(priv, root))
        val m = json.decodeFromString(MemoryFile.serializer(), shared.readText())
        assertEquals(2, m.items.size)
        assertTrue(m.items.any { it.text == "我住在香港" })
        assertFalse(File(shared.parentFile, "memory（迁移）.json").exists())
        assertTrue(priv.listFiles().isNullOrEmpty())
    }

    @Test fun sourceFixes() {
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000031)
        assertFalse(src("app/src/main/java/com/iris/localai/service/LoadKeepAliveService.kt").contains("ID = 2101"))
        assertTrue(src("app/src/main/java/com/iris/localai/voice/SpeechEngines.kt").contains("else ttsRate"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/ChatFilesSheet.kt").contains("canonicalPath"))
        assertTrue(src("app/src/main/java/com/iris/localai/live/LiveTranslateActivity.kt").contains("running.first"))
        assertTrue(src("app/src/main/java/com/iris/localai/engine/Backend.kt").contains("processName == context.packageName"))
        assertTrue(src("app/src/full/java/com/iris/localai/engine/litert/QualcommNpuRuntime.kt").contains("QNN_AAR_SHA256"))
    }
}
