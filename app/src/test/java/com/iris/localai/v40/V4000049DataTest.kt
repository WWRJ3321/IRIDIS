package com.iris.localai.v40

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.workspace.IridisLayout
import com.iris.localai.knowledge.KbFileInfo
import com.iris.localai.ui.agent.KnowledgeText
import com.iris.localai.util.io.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 4.0.0 Beta7 第10包（4000049）：数据区修复（备份恢复容错、旧备份记忆、知识库满提示、语音记忆快照）。 */
class V4000049DataTest {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    /** 手工做一个备份 zip（带 marker）。 */
    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bos ->
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry(Backup.MARKER)); z.write("IRIDIS backup\n".toByteArray()); z.closeEntry()
            entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
        }
    }.toByteArray()

    private fun v3App(): File = Files.createTempDirectory("a49").toFile().apply { File(this, IridisLayout.MARKER).writeText("") }

    // ---- P0-1 每个文件单独兜异常、计数失败、记录是否动过 ----

    @Test fun restoreCountsFailuresAndTouched() {
        val data = Files.createTempDirectory("d49").toFile()
        File(data, "files/conversations").mkdirs(); File(data, "files/conversations/old.json").writeText("old")
        val app = v3App()
        // 目标位置被一个非空文件夹占着 → 写不进去（模拟重装后旧文件不归新安装所有）
        val blocked = File(IridisLayout.configRoot(app), "knowledge/a.md").apply { mkdirs() }
        File(blocked, "x").writeText("x")
        val r = Backup.restoreChecked(data, zip(
            "files/conversations/new.json" to "new",
            "config/knowledge/a.md" to "租金",
            "config/knowledge/b.md" to "押金",
        ).inputStream(), workspace = app)
        assertEquals(3, r.files)
        assertEquals(1, r.failed)
        assertTrue(r.touched)
        assertEquals(Backup.After.WARN_THEN_RESTART, Backup.after(r))
        // 其余文件照常写进去，对话文件夹整个换掉
        assertEquals("new", File(data, "files/conversations/new.json").readText())
        assertFalse(File(data, "files/conversations/old.json").exists())
        assertEquals("押金", File(IridisLayout.configRoot(app), "knowledge/b.md").readText())
        assertTrue(blocked.isDirectory)
        // 旧接口仍返回文件数、不抛
        assertEquals(1, Backup.restore(Files.createTempDirectory("d49r").toFile(), zip("files/conversations/a.json" to "{}").inputStream()))
    }

    @Test fun restoreNothingTouchedWhenOnlyFailures() {
        val data = Files.createTempDirectory("d49b").toFile()
        File(data, "files/conversations").mkdirs(); File(data, "files/conversations/keep.json").writeText("keep")
        val app = v3App()
        File(IridisLayout.configRoot(app), "characters/c.json").apply { mkdirs(); File(this, "x").writeText("x") }
        val r = Backup.restoreChecked(data, zip("config/characters/c.json" to "{}").inputStream(), workspace = app)
        assertEquals(1, r.failed)
        assertFalse(r.touched)
        assertEquals(Backup.After.FAILED, Backup.after(r))
        assertEquals("keep", File(data, "files/conversations/keep.json").readText())
        // 全部成功 → 照常重启
        assertEquals(Backup.After.RESTART, Backup.after(Backup.Restored(3, 0, true)))
        assertEquals(Backup.After.RESTART, Backup.after(Backup.Restored(0, 0, false)))
    }

    @Test fun copyOneReportsFailure() {
        val d = Files.createTempDirectory("c49").toFile()
        val tmp = File(d, "t").apply { writeText("abc") }
        assertTrue(Backup.copyOne(tmp, File(d, "sub/out.txt")))
        assertEquals("abc", File(d, "sub/out.txt").readText())
        val dirDest = File(d, "dir").apply { mkdirs(); File(this, "x").writeText("x") }
        assertFalse(Backup.copyOne(tmp, dirDest))
        assertTrue(File(dirDest, "x").exists())
    }

    // ---- P1-1 旧备份 files/memory/… 写到当前（共享）记忆目录 ----

    @Test fun legacyMemoryGoesToSharedDir() {
        val data = Files.createTempDirectory("d49c").toFile()
        val app = v3App()
        val mem = IridisLayout.sharedMemoryDir(app).apply { mkdirs() }
        assertTrue(Backup.sharedMemory(data, mem))
        val r = Backup.restoreChecked(data, zip("files/memory/memory.json" to "{\"items\":[1]}").inputStream(), workspace = app, memoryDir = mem)
        assertEquals(1, r.files); assertEquals(0, r.failed)
        assertEquals("{\"items\":[1]}", File(mem, "memory.json").readText())
        assertFalse(File(data, "files/memory/memory.json").exists())
        // 记忆在私有目录时照旧写回 files/memory
        val data2 = Files.createTempDirectory("d49d").toFile()
        val priv = File(data2, "files/memory")
        Backup.restoreChecked(data2, zip("files/memory/memory.json" to "p").inputStream(), workspace = app, memoryDir = priv)
        assertEquals("p", File(priv, "memory.json").readText())
    }

    @Test fun bothCopiesPreferConfigMemory() {
        for (order in listOf(true, false)) {
            val data = Files.createTempDirectory("d49e").toFile()
            val app = v3App()
            val mem = IridisLayout.sharedMemoryDir(app).apply { mkdirs() }
            val legacy = "files/memory/memory.json" to "old"
            val cfg = "config/memory/memory.json" to "new"
            val bytes = if (order) zip(legacy, cfg, "files/memory/only-old.json" to "o") else zip(cfg, legacy, "files/memory/only-old.json" to "o")
            val r = Backup.restoreChecked(data, bytes.inputStream(), workspace = app, memoryDir = mem)
            assertEquals("order=$order", "new", File(mem, "memory.json").readText())
            assertEquals("o", File(mem, "only-old.json").readText())
            assertEquals(2, r.files) // 被 config/memory 盖掉的那份不算
            assertEquals(0, r.failed)
        }
    }

    @Test fun legacyMemoryBlocksTraversal() {
        val mem = Files.createTempDirectory("m49").toFile()
        assertNull(Backup.legacyMemoryDest(mem, "files/memory/../evil.txt"))
        assertNull(Backup.legacyMemoryDest(mem, "files/memory/a/../../evil.txt"))
        assertNull(Backup.legacyMemoryDest(mem, "files/memory/"))
        assertNull(Backup.legacyMemoryDest(mem, "files/conversations/a.json"))
        assertEquals(File(mem, "sub/a.json").canonicalPath, Backup.legacyMemoryDest(mem, "files/memory/sub/a.json")?.canonicalPath)
        // 整个恢复里 .. 条目被挡，记忆目录外什么也没写
        val data = Files.createTempDirectory("d49f").toFile()
        val app = v3App()
        val shared = IridisLayout.sharedMemoryDir(app).apply { mkdirs() }
        val r = Backup.restoreChecked(data, zip("files/memory/../../evil.txt" to "x", "files/memory/ok.json" to "ok").inputStream(), workspace = app, memoryDir = shared)
        assertEquals(1, r.files)
        assertEquals("ok", File(shared, "ok.json").readText())
        assertFalse(File(shared.parentFile, "evil.txt").exists())
        assertFalse(File(shared.parentFile.parentFile, "evil.txt").exists())
        assertFalse(File(data, "evil.txt").exists())
    }

    @Test fun restoreDialogWiring() {
        val ui = src("ui/agent/AgentExtras.kt")
        assertTrue(ui.contains("Backup.restoreChecked(Backup.dataDir(context)"))
        assertTrue(ui.contains("Backup.After.WARN_THEN_RESTART -> { restartAfter = true; message = I18n.s(R.string.b710_restore_partial, res.failed) }"))
        assertTrue(ui.contains("Backup.After.FAILED -> message = I18n.s(R.string.b710_restore_none, res.failed)"))
        assertTrue(ui.contains("if (restartAfter) Backup.restart(context)"))
        assertFalse(ui.contains("r.onSuccess { Backup.restart(context) }"))
    }

    // ---- P1-2 知识库满了：0 段 + 截断显示「只收录了前一部分」 ----

    @Test fun knowledgeFullShowsPartialNotUnreadable() {
        val full = KbFileInfo("a.txt", 10, chunks = 0, indexed = true, cites = 0, truncated = true)
        assertEquals(I18n.s(R.string.b709_kb_partial, 0), KnowledgeText.fileLine(full))
        assertEquals(I18n.s(R.string.agent_d554e5), KnowledgeText.fileLine(full.copy(truncated = false)))
        assertEquals(I18n.s(R.string.b709_kb_partial, 5), KnowledgeText.fileLine(full.copy(chunks = 5)))
        val s = src("ui/agent/KnowledgePage.kt")
        val body = s.substring(s.indexOf("fun fileLine("), s.indexOf("fun tooLarge("))
        assertTrue(body.indexOf("f.truncated") in 0 until body.indexOf("f.chunks == 0"))
    }

    // ---- P1-3 语音也拍记忆快照（ContextAssembly 语音路径读的就是快照） ----

    @Test fun voiceFreezesMemory() {
        val s = src("ui/chat/ChatViewModelReply.kt")
        val i = s.indexOf("freezeMemory(agentMode = false, ready = ready)")
        assertTrue(i > 0)
        val guard = s.lastIndexOf("if (requester", i)
        assertTrue(s.substring(guard, i).startsWith("if (requester != Requester.API)"))
        // 压缩仍只在打字对话；重新规划时语音按语音规划
        assertTrue(s.contains("val n = if (requester == Requester.CHAT) compactIfNeeded(agentMode = false"))
        assertTrue(s.contains("planFor(conversation.value, ready, voice = requester == Requester.VOICE, thinkingBudget = budget) }\n            }"))
        // 语音的 planFor 读 conv.memorySnapshot（epoch 对得上才注入）
        assertTrue(src("context/ContextAssembly.kt").contains("if (!inject || conv.memoryEpoch != epoch) \"\" else MemoryPrompt.frozen(conv.memorySnapshot.orEmpty()"))
        assertTrue(s.contains("val memory = ContextAssembly.memoryBlock(conv, memoryInjectFor(agent && !voice)"))
        assertNotNull(Regex("""freezeMemory\(agentMode: Boolean""").find(src("ui/chat/ChatViewModelMemory.kt")))
    }
}
