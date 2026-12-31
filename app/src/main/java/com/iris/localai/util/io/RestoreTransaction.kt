package com.iris.localai.util.io

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One private, durable intent log per restore. Replacement and rollback use sibling
 * renames, including on the downloads volume. Old versions survive until the whole
 * set has been verified. The log is never taken from a backup or the cache.
 */
internal class RestoreTransaction(private val root: File) {
    private val journal = File(root, "files/.restore-journal")
    private val plan = File(journal, "plan")
    private val committed = File(journal, "committed")
    private val lockFile = File(root, "files/.restore.lock")

    @Serializable
    private data class Change(val path: String, val nonce: String, val existed: Boolean) {
        val target get() = File(path)
        val old get() = File(target.parentFile, ".iridis-$nonce.old")
        val incoming get() = File(target.parentFile, ".iridis-$nonce.new")
    }

    fun <T> exclusive(block: () -> T): T {
        lockFile.parentFile!!.mkdirs()
        return RandomAccessFile(lockFile, "rw").use { f -> f.channel.lock().use { block() } }
    }

    private fun remove(file: File) {
        Trees.deleteNoFollow(file.toPath())
        if (Files.exists(file.toPath(), NOFOLLOW_LINKS)) throw IOException("Restore cleanup failed")
    }

    private fun move(from: File, to: File) {
        // Both names are in the same directory. Never replace an unexpected target.
        if (Files.exists(to.toPath(), NOFOLLOW_LINKS) || !from.renameTo(to)) throw IOException("Restore rename failed")
    }

    private fun durable(file: File, bytes: ByteArray = byteArrayOf()) {
        val tmp = File(journal, "writing")
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        move(tmp, file)
    }

    private fun digest(file: File): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buf)
                if (count < 0) break
                md.update(buf, 0, count)
            }
        }
        return md.digest()
    }

    /** Called under the same file lock before opening any repository on startup. */
    fun recover(): Boolean = try {
        if (plan.isFile) {
            val changes = Json.decodeFromString<List<Change>>(plan.readText())
            val keepNew = committed.isFile
            for ((i, c) in changes.withIndex().reversed()) {
                val armed = File(journal, "$i.armed")
                if (armed.exists() && !keepNew) {
                    // On a disconnected volume do not mistake an inaccessible backup
                    // for a completed rollback. Keep the log for a later retry.
                    if (c.target.parentFile?.isDirectory != true) throw IOException("Storage unavailable")
                    if (c.old.exists()) {
                        remove(c.target)
                        move(c.old, c.target)
                    } else if (!c.existed && !c.incoming.exists()) {
                        remove(c.target)
                    } else if (c.existed && !c.target.exists()) throw IOException("Missing original")
                }
                if (keepNew) remove(c.old)
                remove(armed)
                remove(c.incoming)
            }
            remove(plan)
        }
        remove(journal)
        true
    } catch (_: Exception) { false }

    data class Operation(
        val target: File,
        // A directory is replaced as a whole. Null source means discard a stale sidecar.
        val source: File?,
    )

    /** [checkpoint] is used by tests to simulate an abrupt stop between two renames. */
    fun apply(ops: List<Operation>, count: Int, checkpoint: (String, Int) -> Unit = { _, _ -> }): Backup.Restored {
        var touched = false
        try {
            check(journal.mkdir())
            val changes = ops.map { Change(it.target.absolutePath, UUID.randomUUID().toString(), it.target.exists()) }
            durable(plan, Json.encodeToString(changes).toByteArray())
            for ((i, c) in changes.withIndex()) {
                val src = ops[i].source
                val parent = c.target.parentFile!!
                if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create target directory")
                if (c.existed && c.target.isDirectory != (src?.isDirectory == true)) throw IOException("Wrong target type")
                if (Files.isSymbolicLink(c.target.toPath())) throw IOException("Invalid target")
                val verify = mutableListOf<Pair<String, ByteArray>>()
                if (src != null) {
                    val folder = src.isDirectory
                    if (folder) check(c.incoming.mkdir())
                    src.walkTopDown().onFail { _, e -> throw e }.filter { it.isFile }.forEach { f ->
                        val rel = if (folder) f.relativeTo(src).path else ""
                        val to = if (folder) File(c.incoming, rel) else c.incoming
                        to.parentFile!!.mkdirs()
                        check(to.createNewFile())
                        f.inputStream().use { input -> to.outputStream().use { input.copyTo(it); it.fd.sync() } }
                        verify += rel to digest(f)
                    }
                }
                checkpoint("ready", i)
                check(c.target.exists() == c.existed)
                durable(File(journal, "$i.armed"))
                if (c.existed) { move(c.target, c.old); touched = true }
                checkpoint("saved", i)
                if (src != null) { move(c.incoming, c.target); touched = true }
                for ((rel, expected) in verify) {
                    val file = if (rel.isEmpty()) c.target else File(c.target, rel)
                    check(digest(file).contentEquals(expected))
                }
                checkpoint("installed", i)
            }
            durable(committed)
        } catch (_: Exception) {
            val recovered = recover()
            return Backup.Restored(count, 1, touched, recoveryRequired = !recovered)
        }
        checkpoint("committed", ops.size)
        recover() // A failed cleanup is retried at startup, never roll back committed data.
        return Backup.Restored(count, 0, touched)
    }
}
