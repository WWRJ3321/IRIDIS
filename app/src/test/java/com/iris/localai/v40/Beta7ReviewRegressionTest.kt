package com.iris.localai.v40

import com.iris.localai.agent.workspace.*
import com.iris.localai.data.GgufFolder
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.Role
import com.iris.localai.data.MessageVersions
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import com.iris.localai.knowledge.KbChunker
import com.iris.localai.knowledge.KnowledgeBase
import com.iris.localai.service.ImageGenMonitor
import com.iris.localai.util.io.Backup
import com.iris.localai.util.io.RestoreTransaction
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Beta7ReviewRegressionTest {
    @get:Rule val tmp = TemporaryFolder()

    private class ProcessDeath : Error()

    @Test fun restoreSurvivesFailuresAndProcessDeathAtEverySwitch() {
        for (failure in listOf("ready", "saved", "installed", "committed")) {
            for (index in if (failure == "committed") 5..5 else 0..4) {
                for (crash in listOf(false, true)) {
                    if (!crash && failure == "committed") continue
                    val root = tmp.newFolder()
                    val outside = tmp.newFolder()
                    fun file(path: String, data: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(data) }
                    val folder = file("files/conversations/old", "original").parentFile!!
                    val db = file("databases/iris_history.db", "old database")
                    val sidecar = file("databases/iris_history.db-wal", "old log")
                    val prefs = file("shared_prefs/iris_agent.xml", "old preferences")
                    val doc = File(outside, "document")
                    val ops = listOf(
                        RestoreTransaction.Operation(folder, file("new/chat", "replacement").parentFile),
                        RestoreTransaction.Operation(db, file("new-db", "database")),
                        RestoreTransaction.Operation(sidecar, null),
                        RestoreTransaction.Operation(doc, file("new-doc", "document")),
                        RestoreTransaction.Operation(prefs, file("new-prefs", "preferences")),
                    )
                    try {
                        val result = RestoreTransaction(root).apply(ops, 4) { phase, i ->
                            if (phase == failure && i == index) {
                                if (crash) throw ProcessDeath()
                                throw IOException("simulated write failure")
                            }
                        }
                        assertFalse(crash)
                        assertEquals(1, result.failed)
                        assertFalse(result.recoveryRequired)
                    } catch (_: ProcessDeath) { assertTrue(crash) }
                    repeat(2) { assertTrue(Backup.recover(root)) }
                    if (failure == "committed") {
                        assertFalse(File(folder, "old").exists())
                        assertEquals("replacement", File(folder, "chat").readText())
                        assertEquals("database", db.readText())
                        assertFalse(sidecar.exists())
                        assertEquals("preferences", prefs.readText())
                        assertEquals("document", doc.readText())
                    } else {
                        assertEquals("original", File(folder, "old").readText())
                        assertFalse(File(folder, "chat").exists())
                        assertEquals("old database", db.readText())
                        assertEquals("old log", sidecar.readText())
                        assertEquals("old preferences", prefs.readText())
                        assertFalse(doc.exists())
                    }
                    assertFalse((root.walk() + outside.walk()).any { it.name.startsWith(".iridis-") })
                }
            }
        }
    }

    @Test fun unavailableVolumePreservesJournalForRetry() {
        val root = tmp.newFolder()
        val external = tmp.newFolder()
        val original = File(external, "a").apply { writeText("old") }
        val input = tmp.newFile().apply { writeText("new") }
        val detached = File(external.parent, external.name + "-offline")
        val tx = RestoreTransaction(root)
        val result = tx.exclusive {
            tx.apply(listOf(RestoreTransaction.Operation(original, input)), 1) { phase, _ ->
                if (phase == "installed") {
                    check(external.renameTo(detached))
                    throw IOException("offline")
                }
            }
        }
        assertEquals(Backup.After.RECOVERY_REQUIRED, Backup.after(result))
        assertFalse(Backup.recover(root))
        check(detached.renameTo(external))
        assertTrue(Backup.recover(root))
        assertEquals("old", original.readText())
    }

    @Test fun wholeUndoBatchesSurviveReopenAndConflicts() {
        for (size in listOf(0, 19, 20, 21, 500)) {
            val sb = WorkspaceSandbox(tmp.newFolder())
            val dir = tmp.newFolder()
            val undo = UndoStore(dir)
            val folder = sb.resolve("tree")
            File(folder, "empty/sub").mkdirs()
            repeat(size) { File(folder, "$it.txt").writeText("data-$it") }
            val nodes = undo.deletionNodes(sb, folder)
            undo.snapshotBatch(sb, nodes, "delete")
            nodes.asReversed().forEach { check(it.delete()) }
            val later = sb.resolve("later")
            undo.snapshot(sb, later, "write")
            later.writeText("new")
            assertEquals(2, UndoStore(dir).count())
            UndoStore(dir).undoLast(sb)
            assertFalse(later.exists())
            if (size > 0) {
                val conflict = File(folder, "0.txt").apply { parentFile!!.mkdirs(); writeText("keep") }
                UndoStore(dir).undoLast(sb)
                assertEquals("keep", conflict.readText())
                assertEquals(1, UndoStore(dir).count())
                check(conflict.delete())
            }
            UndoStore(dir).undoLast(sb)
            assertEquals(0, UndoStore(dir).count())
            assertTrue(File(folder, "empty/sub").isDirectory)
            repeat(size) { assertEquals("data-$it", File(folder, "$it.txt").readText()) }
        }
    }

    @Test fun importedNamesAndTransientReadsSurviveReopen() {
        val root = tmp.newFile()
        val index = File(tmp.newFolder(), "index.json")
        val docs = mutableMapOf<String, ByteArray>()
        var fail = true
        val provider = object : ExternalFiles {
            override fun list(relDir: String) = docs.map { (name, bytes) ->
                ExternalFiles.Entry(name.substringAfterLast('/'), false, bytes.size.toLong(), documentId = name)
            }
            override fun read(relPath: String, maxBytes: Long) = if (fail) null else docs[relPath]
            override fun write(relPath: String, bytes: ByteArray): Boolean {
                check(relPath !in docs)
                docs[relPath] = bytes
                return true
            }
        }
        fun open() = KnowledgeBase({ root }, index, { provider })
        val kb = open()
        val name = "a".repeat(61) + ".txt"
        assertEquals(name, kb.add(name, "apple".toByteArray()))
        assertEquals(0, kb.refresh().files)
        fail = false
        assertEquals(1, kb.refresh().files)
        val other = requireNotNull(kb.add(name, "grape".toByteArray()))
        assertNotEquals(name, other)
        assertEquals(2, kb.refresh().files)
        assertEquals("apple", open().readText(name))
        assertEquals("grape", open().readText(other))
    }

    @Test fun bothWorkspaceDirectionsSurviveTwoRestores() {
        for (location in listOf(WorkspaceLocation.PRIVATE, WorkspaceLocation.DOWNLOADS)) {
            var archive: ByteArray? = null
            repeat(3) { round ->
                val data = tmp.newFolder()
                val downloads = tmp.newFolder()
                val privateRoot = File(data, "files/workspace")
                val privateMemory = File(data, "files/memory")
                fun choice(loc: WorkspaceLocation) = WorkspaceResolver.resolve(loc, downloads, WorkspaceResolver.MOUNTED, privateRoot)
                val priv = choice(WorkspaceLocation.PRIVATE).appRoot.apply { mkdirs() }
                val shared = choice(WorkspaceLocation.DOWNLOADS).appRoot.apply { mkdirs() }
                for (app in listOf(priv, shared)) check(IridisLayout.writeMarker(app))
                val sharedMemory = IridisLayout.sharedMemoryDir(shared).apply { mkdirs() }
                File(sharedMemory, IridisLayout.SHARED_FLAG).writeText("1")
                val dest = choice(location).appRoot
                val before = if (dest == priv) shared else priv
                val memory = IridisLayout.memoryDir(dest, dest == shared, privateMemory)
                val prefs = File(data, "shared_prefs/iris_agent.xml")
                val config = IridisLayout.configRoot(dest)
                val contents = mapOf(
                    prefs to """<map><string name="agent">{"workspace":"$location"}</string></map>""",
                    File(config, "skills/demo/SKILL.md") to "skill",
                    File(config, "characters/demo.json") to "character",
                    File(config, "knowledge/demo.md") to "document",
                    File(memory, "memory.json") to "memory",
                )
                if (round == 0) {
                    contents.forEach { (file, text) -> file.parentFile!!.mkdirs(); file.writeText(text) }
                } else {
                    val beforeMemory = IridisLayout.memoryDir(before, before == shared, privateMemory)
                    val input = requireNotNull(archive).inputStream()
                    assertEquals(5, Backup.restore(data, input, before, beforeMemory, downloads))
                    for ((file, expected) in contents) assertEquals(file.name, expected, file.readText())
                }
                val out = ByteArrayOutputStream()
                assertEquals(5, Backup.export(data, out, "4.0.0", workspace = dest, memoryDir = memory))
                archive = out.toByteArray()
            }
        }
    }

    @Test fun legacyArchiveWarnsWhenResourcesAreMissing() {
        val skill = Backup.SKILLS_PREFIX + "demo/SKILL.md"
        fun inspect(vararg names: String, count: Int = names.size): Backup.Info {
            val manifest = Backup.Manifest(appVersion = "3.7.4", files = count,
                items = listOf("files/conversations", Backup.SKILLS_PREFIX, "files/memory"))
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(Backup.MANIFEST))
                zip.write(Backup.manifestJson(manifest).toByteArray())
                for (name in names) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write("sample".toByteArray())
                }
            }
            return Backup.inspect(out.toByteArray().inputStream())
        }
        assertTrue(inspect("files/conversations/example.json").warnMissingResources)
        assertTrue(inspect(skill, "files/memory/USER.md").warnMissingResources)
        for (prefix in listOf(Backup.LEGACY_MEMORY_PREFIX, Backup.MEMORY_PREFIX)) {
            val memory = prefix + IridisLayout.MEMORY_FILE
            assertTrue(inspect(memory).warnMissingResources)
            assertFalse(inspect(skill, memory).warnMissingResources)
        }
        assertThrows(IllegalArgumentException::class.java) { inspect(skill, count = 2) }
    }

    @Test fun oldAndUncitedAnswerVersionsNeverBorrowSourcesOnReopen() {
        val a = ChatMessage(id = "m", role = Role.ASSISTANT, content = "A", kbSources = listOf("a.md"), kbRefs = 1, memorySuggestion = "A")
        val b = a.copy(content = "B", kbSources = emptyList(), kbRefs = 0, memorySuggestion = null)
        val c = a.copy(content = "C", kbSources = listOf("c.md"), memorySuggestion = "C")
        val third = MessageVersions.asNewVersionOf(MessageVersions.asNewVersionOf(a, b), c)
        val saved = Json.encodeToString(ChatMessage.serializer(), third)
        val reopened = Json.decodeFromString(ChatMessage.serializer(), saved)
        val blank = MessageVersions.switchTo(listOf(reopened), "m", 1)!!.single()
        assertTrue(blank.kbSources.isEmpty())
        assertNull(blank.memorySuggestion)
        val original = MessageVersions.switchTo(listOf(blank), "m", 0)!!.single()
        assertEquals(a.kbSources, original.kbSources)
        assertEquals("A", original.memorySuggestion)
        assertEquals(c.kbSources, MessageVersions.dropActive(original)!!.kbSources)
    }

    @Test fun unicodeBoundariesAndSplitModelGaps() {
        val text = "字".repeat(63) + "😀" + "é".repeat(64)
        val chunks = KbChunker.chunk(text, 64, 0)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() || it.startsWith("́") })
        val main = "demo-00001-of-00003.gguf"
        val tail = "demo-00003-of-00003.gguf"
        assertFalse(GgufFolder.isCompleteMain(main, listOf(main, tail, tail, "demo-00002-of-00004.gguf")))
        assertTrue(GgufFolder.isCompleteMain(main, listOf(main, "demo-00002-of-00003.gguf", tail)))
    }

    @Test fun homeSuggestionsFollowLanguageAndTime() {
        val quips = com.iris.localai.ui.quips.IdleQuips
        for (lang in listOf("de", "es", "ja")) {
            assertNotEquals(quips.homeIdle("en", 12), quips.homeIdle(lang, 12))
            assertNotEquals(quips.pokes("en"), quips.pokes(lang))
            assertNotEquals(quips.homeIdle(lang, 2), quips.homeIdle(lang, 7))
        }
    }

    @Test fun oldCompletionCannotConsumeNewStopAction() {
        var stopped = false
        val a = ImageGenMonitor.begin("A", 1) {}
        assertTrue(ImageGenMonitor.finish(a, null, null, true))
        val b = ImageGenMonitor.begin("B", 2) { stopped = true }
        try {
            assertFalse(ImageGenMonitor.finish(a, "late", null, false))
            ImageGenMonitor.requestStop(a)
            assertFalse(stopped)
            assertTrue(ImageGenMonitor.running)
            ImageGenMonitor.requestStop(b)
            assertTrue(stopped)
        } finally { ImageGenMonitor.finish(b, null, null, true) }
    }
}
