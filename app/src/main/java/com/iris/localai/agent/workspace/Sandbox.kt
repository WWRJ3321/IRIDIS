package com.iris.localai.agent.workspace

import com.iris.localai.agent.core.*
import com.iris.localai.agent.tools.*
import com.iris.localai.agent.web.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import com.iris.localai.util.io.Trees

class SandboxException(message: String) : Exception(message)

/**
 * every path a tool touches resolves inside the app-private workspace
 * (`filesDir/workspace/`). Rejected: `..` segments, `~`, NUL, absolute paths outside the root and
 * anything whose canonical path (symlinks resolved) leaves the root. Pure JVM, unit-tested.
 */
class WorkspaceSandbox(root: File) {
    val root: File = root.apply { mkdirs() }.canonicalFile

    fun resolve(path: String?): File {
        var p = (path ?: "").trim().trim('"', '\'', '`').replace('\\', '/')
        if ('\u0000' in p) throw SandboxException("路径含非法字符")
        if (p.startsWith("~")) throw SandboxException("不允许访问工作区外的路径：$path")
        if (p.startsWith("/") || File(p).isAbsolute) {
            // An absolute path is only accepted when it already points into the workspace.
            val abs = File(p)
            val canon = runCatching { abs.canonicalFile }.getOrNull() ?: throw SandboxException("无效路径：$path")
            if (!inside(canon)) throw SandboxException("不允许访问工作区外的路径：$path")
            p = canon.relativeTo(root).invariantSeparatorsPath
        }
        val segments = p.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.any { it == ".." }) throw SandboxException("路径不能包含 ..：$path")
        val file = if (segments.isEmpty()) root else File(root, segments.joinToString(File.separator))
        val canon = runCatching { file.canonicalFile }.getOrNull() ?: throw SandboxException("无效路径：$path")
        if (!inside(canon)) throw SandboxException("路径经符号链接指向工作区外：$path")
        return canon
    }

    fun inside(f: File): Boolean = f.path == root.path || f.path.startsWith(root.path + File.separator)

    /** Workspace-relative path with forward slashes ("." for the root). */
    fun relative(f: File): String {
        val c = f.canonicalFile
        if (c.path == root.path) return "."
        return c.path.removePrefix(root.path + File.separator).replace(File.separatorChar, '/')
    }
}

@Serializable
data class UndoMeta(
    val path: String, val existed: Boolean, val action: String, val time: Long,
    /** workspace root the snapshot belongs to ("" = 1.9.0, the private workspace). */
    val root: String = "",
    /** 3.7.1 tidy move: where [path] was moved to ("" = not a move). Undo moves it back. */
    val movedTo: String = "",
    /** 3.7.1 tidy delete of a folder: every file of one call shares a batch id; undo restores them together (0 = single). */
    val batch: Long = 0,
    val nodes: List<UndoNode> = emptyList(),
    val external: Boolean = false,
)

@Serializable
data class UndoNode(val path: String, val directory: Boolean)

/**
 * snapshot of a file taken right before write_file / edit_file / delete_file changes it.
 * 「撤销上次修改」 restores the newest one (repeatable, up to [max] steps back). Stored outside
 * the workspace ([dir] = filesDir/agent-undo) so tools can never see or edit their own undo data.
 */
class UndoStore(private val dir: File, private val max: Int = 20) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    init { dir.mkdirs() }

    private fun entries(): List<Long> = (dir.listFiles() ?: emptyArray())
        .filter { it.name.endsWith(".meta") }
        .mapNotNull { it.name.removeSuffix(".meta").toLongOrNull() }
        .sorted()

    private fun meta(id: Long): UndoMeta? = runCatching {
        json.decodeFromString(UndoMeta.serializer(), File(dir, "$id.meta").readText())
    }.getOrNull()

    /** Keep historical multi-record batches intact, even when recording a single write or move. */
    private fun steps(): List<List<Long>> = entries().groupBy { id ->
        meta(id)?.batch?.takeIf { it > 0 } ?: -id
    }.values.sortedBy { it.last() }

    private fun discard(ids: List<Long>) {
        for (id in ids) {
            File(dir, "$id.meta").delete()
            File(dir, "$id.bin").delete()
            Trees.deleteNoFollow(File(dir, "$id.group").toPath())
        }
    }

    private fun record(value: UndoMeta, save: (Long) -> Unit = {}): Long = synchronized(lock) {
        val id = (entries().lastOrNull() ?: 0L) + 1
        val tmp = File(dir, "$id.tmp")
        try {
            discard(listOf(id)) // remove unpublished leftovers of a failed snapshot
            save(id)
            tmp.outputStream().use {
                it.write(json.encodeToString(UndoMeta.serializer(), value).toByteArray())
                it.fd.sync()
            }
            check(tmp.renameTo(File(dir, "$id.meta")))
        } catch (e: Exception) {
            tmp.delete()
            discard(listOf(id))
            throw e
        }
        steps().dropLast(max).forEach(::discard)
        id
    }

    fun snapshot(sandbox: WorkspaceSandbox, file: File, action: String, now: Long = System.currentTimeMillis()) {
        val existed = file.isFile
        record(UndoMeta(sandbox.relative(file), existed, action, now, sandbox.root.path)) { id ->
            if (existed) file.copyTo(File(dir, "$id.bin"))
        }
    }

    fun snapshotBytes(sandbox: WorkspaceSandbox, file: File, before: ByteArray?, action: String, now: Long = System.currentTimeMillis()) {
        record(UndoMeta(sandbox.relative(file), before != null, action, now, sandbox.root.path, external = true)) { id ->
            if (before != null) File(dir, "$id.bin").writeBytes(before)
        }
    }

    fun peek(): UndoMeta? = synchronized(lock) { entries().lastOrNull()?.let(::meta) }
    fun count(): Int = synchronized(lock) { steps().size }

    fun recordMove(sandbox: WorkspaceSandbox, from: File, to: File, now: Long = System.currentTimeMillis()) {
        record(UndoMeta(sandbox.relative(from), true, "移动", now, sandbox.root.path, movedTo = sandbox.relative(to)))
    }

    /** Only these exact nodes may be deleted, without following directory links. */
    fun deletionNodes(sandbox: WorkspaceSandbox, folder: File, maxFiles: Int = Int.MAX_VALUE): List<File> {
        require(folder != sandbox.root && folder.isDirectory)
        val result = mutableListOf<File>()
        var files = 0
        for (file in folder.walkTopDown().onFail { _, e -> throw e }) {
            require(!Files.isSymbolicLink(file.toPath()) && sandbox.inside(file.canonicalFile))
            require(sandbox.resolve(sandbox.relative(file)) == file.canonicalFile)
            result += file
            if (file.isFile && ++files > maxFiles) break
        }
        return result
    }

    /** One published record per operation, including a deletion containing no files. */
    fun snapshotBatch(sandbox: WorkspaceSandbox, files: List<File>, action: String, now: Long = System.currentTimeMillis()): Long {
        require(files.isNotEmpty())
        val nodes = files.map { f ->
            require(sandbox.inside(f.canonicalFile) && !Files.isSymbolicLink(f.toPath()) && (f.isFile || f.isDirectory))
            UndoNode(sandbox.relative(f), f.isDirectory)
        }
        return record(UndoMeta(nodes.first().path, true, action, now, sandbox.root.path, nodes = nodes)) { id ->
            val group = File(dir, "$id.group")
            check(group.mkdir())
            files.forEachIndexed { i, file ->
                if (!nodes[i].directory) {
                    val copy = file.copyTo(File(group, i.toString()))
                    check(copy.length() == file.length())
                }
            }
        }
    }

    private fun same(a: File, b: File): Boolean {
        if (!a.isFile || !b.isFile || a.length() != b.length()) return false
        return a.inputStream().buffered().use { x -> b.inputStream().buffered().use { y ->
            val buf = ByteArray(8192)
            val other = ByteArray(buf.size)
            var n = x.read(buf)
            while (n != -1) {
                if (y.read(other) != n || !buf.contentEquals(other)) return false
                n = x.read(buf)
            }
            true
        } }
    }

    /** Failed or conflicting restores stay available for retry. Old on-disk batches remain readable. */
    fun undoLast(sandbox: WorkspaceSandbox, external: ExternalFiles? = null): String? = synchronized(lock) {
        val ids = steps().lastOrNull() ?: return null
        val id = ids.last()
        val item = meta(id) ?: return "撤销记录已损坏"
        if (item.root.isNotEmpty() && item.root != sandbox.root.path) return "请切回原工作区后撤销"
        val bin = File(dir, "$id.bin")
        val target = sandbox.resolve(item.path)
        val result = when {
            item.nodes.isNotEmpty() || item.batch > 0 -> {
                val nodes = if (item.nodes.isNotEmpty()) item.nodes.mapIndexed { i, node ->
                    node to File(dir, "$id.group/$i")
                } else ids.map { old ->
                    val entry = requireNotNull(meta(old))
                    UndoNode(entry.path, false) to File(dir, "$old.bin")
                }
                for ((node, backup) in nodes) {
                    val dest = sandbox.resolve(node.path)
                    if (!node.directory && !backup.isFile) return "撤销记录缺少文件"
                    if (dest.exists() && !(if (node.directory) dest.isDirectory else same(dest, backup)))
                        return "${node.path} 已存在，请先移开同名文件再撤销"
                }
                for ((node, backup) in nodes) {
                    val dest = sandbox.resolve(node.path)
                    if (node.directory) check(dest.isDirectory || dest.mkdirs())
                    else if (!dest.exists()) {
                        dest.parentFile?.mkdirs()
                        val tmp = File.createTempFile(".undo-", ".tmp", dest.parentFile)
                        try {
                            backup.copyTo(tmp, overwrite = true)
                            Files.move(tmp.toPath(), dest.toPath())
                        } finally { tmp.delete() }
                    }
                }
                "已恢复 ${nodes.count { !it.first.directory }} 个文件（撤销${item.action} ${item.path}）"
            }
            item.movedTo.isNotEmpty() -> {
                val current = sandbox.resolve(item.movedTo)
                if (!current.exists()) return "${item.movedTo} 已不在，无法移回"
                if (target.exists()) return "${item.path} 已有同名文件，没有移回"
                target.parentFile?.mkdirs()
                if (!current.renameTo(target)) return "移回 ${item.path} 失败"
                "已把 ${item.movedTo} 移回 ${item.path}（撤销移动）"
            }
            item.external -> {
                val grant = external ?: return "请先授权原工作区再撤销"
                val ok = if (item.existed) grant.write(item.path, bin.readBytes()) else grant.delete(item.path)
                if (!ok) return "撤销失败，请检查工作区权限"
                "已撤销${item.action} ${item.path}"
            }
            item.existed -> {
                target.parentFile?.mkdirs()
                if (!com.iris.localai.util.io.Backup.copyOne(bin, target)) return "恢复 ${item.path} 失败"
                "已恢复 ${item.path}（撤销${item.action}）"
            }
            else -> {
                if (target.exists() && (!target.isFile || !target.delete())) return "删除 ${item.path} 失败"
                "已删除新建的 ${item.path}（撤销${item.action}）"
            }
        }
        discard(ids)
        result
    }

    fun clear() = synchronized(lock) { dir.listFiles()?.forEach { Trees.deleteNoFollow(it.toPath()) } }
}
