package com.iris.localai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.4：审计清单的纯逻辑回归（下载同目标串行、复制完整性、对话回收站不丢数据、索引重建）。 */
class V334FixTest {
    private val src = SourceUrl(DownloadSource.HF_MIRROR, "https://hf-mirror.com/x")

    @Test fun fetchAnySkipsWhenTargetAlreadyComplete() = runBlocking<Unit> {
        val dir = kotlin.io.path.createTempDirectory("v334a").toFile(); val target = File(dir, "m.bin")
        target.writeBytes(ByteArray(8))
        var calls = 0; var reported = -1L
        DownloadSources.fetchAny(listOf(src), target, 8, { reported = it }, fetch = { _, _, _, _ -> calls++ }, retryDelayMs = 0)
        assertEquals(0, calls); assertEquals(8L, reported)
        dir.deleteRecursively()
    }

    @Test fun fetchAnySameTargetIsSerialized() = runBlocking<Unit> {
        val dir = kotlin.io.path.createTempDirectory("v334b").toFile(); val target = File(dir, "m.bin")
        var calls = 0
        val fetch: suspend (String, File, Long, (Long) -> Unit) -> Unit = { _, t, _, _ -> calls++; delay(50); t.writeBytes(ByteArray(8)) }
        val a = launch { DownloadSources.fetchAny(listOf(src), target, 8, {}, fetch = fetch, retryDelayMs = 0) }
        val b = launch { DownloadSources.fetchAny(listOf(src), File(dir, "m.bin"), 8, {}, fetch = fetch, retryDelayMs = 0) }
        a.join(); b.join()
        assertEquals(1, calls); assertEquals(8L, target.length())
        dir.deleteRecursively()
    }

    @Test fun copyCompleteChecksOnlyKnownSizes() {
        assertTrue(ModelFiles.copyComplete(10, 10))
        assertFalse(ModelFiles.copyComplete(9, 10))
        assertTrue(ModelFiles.copyComplete(9, 0))
        assertTrue(ModelFiles.copyComplete(9, -1))
    }

    @Test fun corruptChatGoesToTrashInsteadOfBeingDeleted() = runBlocking<Unit> {
        val root = kotlin.io.path.createTempDirectory("v334c").toFile(); val dir = File(root, "chats")
        val repo = ConversationRepository(dir, Dispatchers.Unconfined)
        repo.init()
        repo.save(Conversation(id = "good", title = "好"))
        File(dir, "bad.json").writeText("{broken")
        repo.delete("bad")
        assertFalse(File(dir, "bad.json").exists())
        assertEquals("{broken", File(root, "chats-trash/bad.json").readText())
        assertTrue(repo.trash.value.any { it.id == "bad" })
        // 恢复失败的条目留在回收站，文件不删
        repo.restore("bad")
        assertTrue(File(root, "chats-trash/bad.json").exists())
        root.deleteRecursively()
    }

    @Test fun deleteAllNonPermanentMovesEverythingToTrash() = runBlocking<Unit> {
        val root = kotlin.io.path.createTempDirectory("v334d").toFile(); val dir = File(root, "chats")
        val repo = ConversationRepository(dir, Dispatchers.Unconfined)
        repo.init()
        repo.save(Conversation(id = "a", title = "A"))
        // 不在索引里的对话文件（索引丢失 / 外部写入）
        File(dir, "orphan.json").writeText(kotlinx.serialization.json.Json.encodeToString(Conversation.serializer(), Conversation(id = "orphan", title = "O")))
        repo.deleteAll()
        assertTrue(repo.summaries.value.isEmpty())
        assertEquals(setOf("a", "orphan"), repo.trash.value.map { it.id }.toSet())
        assertTrue(File(root, "chats-trash/orphan.json").exists())
        assertTrue(dir.listFiles().orEmpty().none { it.name == "a.json" || it.name == "orphan.json" })
        root.deleteRecursively()
    }

    @Test fun initRebuildsIndexWhenFilesAndIndexDisagree() = runBlocking<Unit> {
        val root = kotlin.io.path.createTempDirectory("v334e").toFile(); val dir = File(root, "chats")
        ConversationRepository(dir, Dispatchers.Unconfined).apply { init(); save(Conversation(id = "a", title = "A")) }
        File(dir, "b.json").writeText(kotlinx.serialization.json.Json.encodeToString(Conversation.serializer(), Conversation(id = "b", title = "B")))
        val repo = ConversationRepository(dir, Dispatchers.Unconfined)
        repo.init()
        assertEquals(setOf("a", "b"), repo.summaries.value.map { it.id }.toSet())
        root.deleteRecursively()
    }
}
