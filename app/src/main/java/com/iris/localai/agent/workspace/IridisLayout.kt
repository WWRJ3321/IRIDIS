package com.iris.localai.agent.workspace

import com.iris.localai.memory.MemoryFile
import com.iris.localai.memory.MemoryMerge
import com.iris.localai.memory.MemoryStore
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 3.7.1 下载/IRIDIS 的第三版布局（RJ 12-17 定）：
 *
 * ```
 * 下载/IRIDIS/
 *   config/     characters/ memory/(USER.md MEMORY.md + memory.json) knowledge/ skills/
 *   models/     模型（本包未动：text/ voice/ embed/ 分层留到下一包）
 *   workspace/  智能体工作区
 *   backup/     原 config/ 里的备份和日志
 * ```
 *
 * 设置、iris_history.db、聊天记录（本包仍在私有目录）、引擎缓存留私有。
 * 迁移一次：旧根下的 skills/ knowledge/ characters/ 移进 config/，旧 config/ 里的备份 / 日志移进 backup/；
 * 目标里已有同名的加「（迁移）」后缀，从不覆盖。全部成功（且看得到全部文件：全部文件访问，或私有目录模式）才写
 * [MARKER]；没写之前一切照旧按老路径读（[configRoot] / [backupDir] 看标记），下次启动再试。不建索引、不常驻。
 * 纯 java.io（V3070101Test）。
 */
object IridisLayout {
    const val MARKER = ".iridis-layout-v3"
    const val CONFIG = "config"
    const val BACKUP = "backup"
    const val CHATS = "chats"
    const val MEMORY = "memory"
    /** 迁进 config/ 的旧根文件夹（KnowledgeBase / SkillCatalog / CharacterStore 都是 File(根, 名字)）。 */
    val INTO_CONFIG = listOf(StorageLayout.SKILLS, StorageLayout.KNOWLEDGE, StorageLayout.CHARACTERS)
    /** 新 config/ 下的子文件夹名：旧 config/ 里叫这些名字的不当备份移走。 */
    val CONFIG_SUBS = listOf(StorageLayout.CHARACTERS, MEMORY, StorageLayout.KNOWLEDGE, StorageLayout.SKILLS)

    fun isV3(root: File?): Boolean = root != null && File(root, MARKER).exists()

    /** skills/ knowledge/ characters/ 的父目录：v3 = root/config，之前 = root。 */
    fun configRoot(root: File): File = if (isV3(root)) File(root, CONFIG) else root

    /** 备份与日志默认存放处：v3 = root/backup，之前 = root/config。 */
    fun backupDir(root: File): File = File(root, if (isV3(root)) BACKUP else CONFIG)

    /** 共享记忆的位置（只在 v3 且记忆已迁过去时用）。 */
    fun sharedMemoryDir(root: File): File = File(File(root, CONFIG), MEMORY)

    /** 用哪个记忆目录：v3、允许共享、且 config/memory 里已有 memory.json → 共享；否则私有。 */
    fun memoryDir(root: File?, shared: Boolean, privateDir: File): File {
        if (root == null || !shared || !isV3(root)) return privateDir
        val d = sharedMemoryDir(root)
        val json = File(d, MEMORY_FILE)
        if (json.isFile) return if (json.canRead()) d else privateDir
        return if (File(d, SHARED_FLAG).isFile) d else privateDir
    }

    const val MEMORY_FILE = "memory.json"
    /** 记忆已搬到 config/memory 的标记（新用户还没有 memory.json 时靠它）。 */
    const val SHARED_FLAG = ".iridis-memory"

    data class Step(val from: String, val to: String)

    /**
     * 要做的移动（根相对路径）。[rootNames] = 根下的名字，[configNames] = 旧 config/ 下的名字。
     * 先把旧 config/ 里的东西（新子文件夹名除外）挪到 backup/，再把 skills/ knowledge/ characters/ 挪进 config/。
     */
    fun plan(rootNames: Collection<String>, configNames: Collection<String>): List<Step> {
        val out = ArrayList<Step>()
        for (n in configNames.sorted()) {
            if (StorageLayout.isInternal(n) || CONFIG_SUBS.any { it.equals(n, ignoreCase = true) }) continue
            out += Step("$CONFIG/$n", "$BACKUP/$n")
        }
        for (d in INTO_CONFIG) {
            val real = rootNames.firstOrNull { it.equals(d, ignoreCase = true) } ?: continue
            out += Step(real, "$CONFIG/$d")
        }
        return out
    }

    /**
     * 执行 [plan]：目标不存在 → 整个移过去；目标已是文件夹 → 逐项合并，重名加「（迁移）」。
     * [move] = 单项移动（默认改名，失败则校验过的复制 + 删除）。
     */
    fun migrate(root: File, move: (File, File) -> Boolean = StorageLayout::moveTree): StorageLayout.Result {
        if (!root.isDirectory) return StorageLayout.Result.NONE
        val config = File(root, CONFIG)
        if (config.exists() && !config.isDirectory) return StorageLayout.Result(0, 0, listOf(CONFIG))
        val steps = plan(root.list()?.toList().orEmpty(), config.list()?.toList().orEmpty())
        var moved = 0; var renamed = 0
        val failed = ArrayList<String>()
        for (s in steps) {
            val src = File(root, s.from)
            if (!src.exists()) continue
            val r = mergeInto(src, File(root, s.to), move)
            moved += r.moved; renamed += r.renamed; failed += r.failed.map { "${s.from}/$it".removeSuffix("/") }
        }
        return StorageLayout.Result(moved, renamed, failed)
    }

    /** [src] 移到 [dst]；[dst] 已存在：是文件夹且 [src] 也是 → 逐项合并，否则换个名字。空掉的 [src] 删掉。 */
    fun mergeInto(src: File, dst: File, move: (File, File) -> Boolean = StorageLayout::moveTree): StorageLayout.Result {
        dst.parentFile?.mkdirs()
        if (!dst.exists()) return if (runCatching { move(src, dst) }.getOrDefault(false)) StorageLayout.Result(1, 0, emptyList()) else StorageLayout.Result(0, 0, listOf(""))
        if (!(dst.isDirectory && src.isDirectory)) {
            val alt = File(dst.parentFile, StorageLayout.alternative(dst.name, dst.parentFile?.list()?.map { it.lowercase() }?.toSet().orEmpty()))
            return if (runCatching { move(src, alt) }.getOrDefault(false)) StorageLayout.Result(1, 1, emptyList()) else StorageLayout.Result(0, 0, listOf(""))
        }
        var moved = 0; var renamed = 0
        val failed = ArrayList<String>()
        for (child in src.listFiles().orEmpty().sortedBy { it.name }) {
            val taken = dst.list()?.map { it.lowercase() }?.toSet().orEmpty()
            val name = if (child.name.lowercase() in taken) StorageLayout.alternative(child.name, taken) else child.name
            if (runCatching { move(child, File(dst, name)) }.getOrDefault(false)) { moved++; if (name != child.name) renamed++ } else failed += child.name
        }
        if (failed.isEmpty()) src.delete()
        return StorageLayout.Result(moved, renamed, failed)
    }

    /**
     * 私有记忆目录（filesDir/memory）里的文件搬到 root/config/memory：逐个复制、比大小，全部成功才删私有的；
     * 共享目录里已有同名的加「（迁移）」，不覆盖。返回是否全部搬完（私有目录没东西也算）。
     */
    fun migrateMemory(privateDir: File, root: File): Boolean {
        val files = privateDir.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return true
        val dst = sharedMemoryDir(root).apply { mkdirs() }
        if (!dst.isDirectory) return false
        val done = ArrayList<File>()
        for (f in files) {
            // 4.0.0 Beta5：共享目录已有 memory.json（重装 / 上次没搬完）——按条目合并进去，不再改名成「（迁移）」让记忆读不到。
            // 任一份读不了才退回老办法（改名保留，不覆盖）。
            if (f.name == MemoryStore.FILE && File(dst, f.name).isFile && mergeMemoryJson(f, File(dst, f.name))) {
                done += f; continue
            }
            val taken = dst.list()?.map { it.lowercase() }?.toSet().orEmpty()
            val name = if (f.name.lowercase() in taken) StorageLayout.alternative(f.name, taken) else f.name
            val out = File(dst, name)
            val ok = runCatching { f.copyTo(out, overwrite = false); out.length() == f.length() }.getOrDefault(false)
            if (!ok) { out.takeIf { it.exists() }?.delete(); return false }
            done += f
        }
        done.forEach { it.delete() }
        return true
    }

    private val memJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    /**
     * 把 [src] 的记忆条目合并进 [dst]（同一件事去重；同一类槽位留更新的那条；「等你确认」按文字去重并集），
     * 原子写回并重新读一遍确认能解析。任一份读不了 = false（两边都不动）。
     */
    fun mergeMemoryJson(src: File, dst: File): Boolean = runCatching {
        val a = memJson.decodeFromString(MemoryFile.serializer(), src.readText(Charsets.UTF_8))
        val b = memJson.decodeFromString(MemoryFile.serializer(), dst.readText(Charsets.UTF_8))
        var items = b.items
        for (it in a.items) {
            val r = MemoryMerge.merge(items, it, it.updatedAt)
            if (r is MemoryMerge.Replaced && r.old.updatedAt > it.updatedAt) continue
            items = r.items
        }
        val pending = (b.pending + a.pending).distinctBy { MemoryMerge.key(it.text) }
            .filterNot { p -> items.any { MemoryMerge.sameFact(it.text, p.text) } }
        val text = memJson.encodeToString(MemoryFile.serializer(), b.copy(items = items, pending = pending))
        val tmp = File(dst.parentFile, dst.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(dst)) { dst.writeText(text, Charsets.UTF_8); tmp.delete() }
        memJson.decodeFromString(MemoryFile.serializer(), dst.readText(Charsets.UTF_8)).items.size == items.size
    }.getOrDefault(false)

    fun writeMarker(root: File): Boolean = runCatching { File(root, MARKER).apply { if (!exists()) writeText("3\n") }.exists() }.getOrDefault(false)

    /** 一行提示；没移动东西 = null。 */
    fun notice(r: StorageLayout.Result): String? = when {
        r.moved == 0 && r.ok -> null
        r.ok -> "已整理 ${StorageLayout.ROOT_LABEL} 文件夹"
        else -> "整理未完成：${r.failed.size} 项没移动"
    }
}
