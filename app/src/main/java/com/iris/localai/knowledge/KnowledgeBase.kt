package com.iris.localai.knowledge

import com.iris.localai.agent.workspace.ExternalFiles
import kotlinx.serialization.json.Json
import java.io.File
import kotlinx.serialization.Serializable

/** a file of the 知识库 page. [indexed] = the index holds its current version. */
data class KbFileInfo(val path: String, val size: Long, val chunks: Int, val indexed: Boolean, val cites: Int, val truncated: Boolean = false)

@Serializable
data class KbStat(
    val count: Int = 0,
    val lastAt: Long = 0,
    /** F: citations in the week starting at [weekStart] (「本周引用 M 次」). */
    val weekStart: Long = 0,
    val week: Int = 0,
)

/** F: calendar weeks (Monday 00:00, device zone) for 「本周引用 M 次」. */
object KbWeek {
    fun start(now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        java.util.Calendar.getInstance(zone).apply {
            timeInMillis = now
            firstDayOfWeek = java.util.Calendar.MONDAY
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            val back = (get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.MONDAY + 7) % 7
            add(java.util.Calendar.DAY_OF_MONTH, -back)
        }.timeInMillis

    /** One more citation of a file at [now]. */
    fun bump(s: KbStat?, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): KbStat {
        val ws = start(now, zone)
        val prev = s ?: KbStat()
        return KbStat(prev.count + 1, now, ws, if (prev.weekStart == ws) prev.week + 1 else 1)
    }

    fun thisWeek(stats: Collection<KbStat>, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Int {
        val ws = start(now, zone)
        return stats.filter { it.weekStart == ws }.sumOf { it.week }
    }
}

@Serializable
data class KbStats(val files: Map<String, KbStat> = emptyMap())

/**
 * 知识库: `knowledge/` in the app's resource root (2.1.1: Download/IRIDIS/knowledge, beside — not inside —
 * the agent workspace, so only kb_search reads it; filesDir/iridis/knowledge in 应用私有目录 mode). The index is a
 * JSON file in app storage ([indexFile]); it is brought up to date on demand (before a search, or
 * from 重建索引) by comparing each file's size and mtime. Files only visible through the SAF grant
 * ([external]) are read that way (no mtime: changes are noticed by size, or by 重建索引).
 */
class KnowledgeBase(
    private val root: () -> File,
    private val indexFile: File,
    private val external: () -> ExternalFiles? = { null },
) {
    /** 2.7.2：[tooLarge] = 超过上限没收录的文件（不再静默跳过），[truncated] = 只收录了前一部分的文件数。 */
    data class Status(val files: Int, val chunks: Int, val unsupported: Int, val tooLarge: List<String> = emptyList(), val truncated: Int = 0)

    /** 最近一次扫描时超过大小上限的文件（相对路径）。 */
    @Volatile var tooLarge: List<String> = emptyList()
        private set

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Any()
    private var data: KbIndexData? = null
    private var ranker: KbRanker? = null
    private var lastScan = 0L

    fun dir(): File = File(root(), FOLDER)

    /** 向量检索 (wired at app start; null = BM25 only, e.g. in unit tests). */
    @Volatile var semantic: KbSemantic? = null

    /** 知识库回收站 (knowledge/.trash), purged after 30 days. */
    val trash = KbTrash { dir() }
    private var lastPurge = 0L

    /** reference-only removals (SAF / content:// files are never deleted, only hidden). */
    val refs = KbRefs(File(indexFile.parentFile ?: File("."), "kb-hidden-refs.txt"))

    fun trashItems(): List<KbTrash.Item> = synchronized(lock) { purgeTrash(); (trash.list() + refs.items()).sortedByDescending { it.deletedAt } }
    fun restore(id: String): String? = synchronized(lock) {
        (if (id.startsWith(KbRefs.PREFIX)) refs.restore(id) else trash.restore(id)).also { lastScan = 0 }
    }?.also { refresh() }
    fun removeFromTrash(id: String): Boolean = synchronized(lock) { if (id.startsWith(KbRefs.PREFIX)) refs.remove(id) else trash.remove(id) }
    fun emptyTrash(): Int = synchronized(lock) { trash.empty() + refs.empty() }

    private fun purgeTrash(now: Long = System.currentTimeMillis()) {
        if (now - lastPurge < 3_600_000L) return
        lastPurge = now
        runCatching { trash.purge(now) }
        runCatching { refs.purge(now) }
    }

    private fun load(): KbIndexData = data ?: runCatching {
        json.decodeFromString(KbIndexData.serializer(), indexFile.readText())
    }.getOrNull().let { it ?: KbIndexData() }.also { data = it }

    /** Files in the folder (direct File access, plus the SAF view for files File cannot see). */
    fun scan(): Pair<List<KbSourceFile>, Int> {
        val out = LinkedHashMap<String, KbSourceFile>()
        var unsupported = 0
        val big = ArrayList<String>()
        val d = dir()
        // hidden folders (the .trash recycle bin) are never indexed.
        d.walkTopDown().maxDepth(4).onEnter { it == d || !it.name.startsWith(".") }.filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(d).path.replace(File.separatorChar, '/')
            if (KbFormats.supported(f.name) && f.length() <= KbFormats.maxBytes(f.name, MAX_BYTES)) out[rel] = KbSourceFile(rel, f.length(), f.lastModified())
            else if (KbFormats.supported(f.name)) big += rel
            else if (!f.name.startsWith(".")) unsupported++
        }
        external()?.let { ext ->
            fun walk(rel: String, depth: Int) {
                val entries = ext.list(if (rel.isEmpty()) FOLDER else "$FOLDER/$rel") ?: return
                for (e in entries) {
                    val p = if (rel.isEmpty()) e.name else "$rel/${e.name}"
                    if (e.isDir) { if (depth < 4 && !e.name.startsWith(".")) walk(p, depth + 1) }
                    else if (p !in out) {
                        if (KbFormats.supported(e.name) && e.size <= KbFormats.maxBytes(e.name, MAX_BYTES)) out[p] = KbSourceFile(p, e.size, 0L)
                        else if (KbFormats.supported(e.name)) big += p
                        else if (!e.name.startsWith(".")) unsupported++
                    }
                }
            }
            walk("", 0)
        }
        // references the user removed (file left untouched) stay out of the index.
        val hidden = refs.hidden()
        tooLarge = big.filter { it !in hidden }.sortedBy { it.lowercase() }
        return out.values.filter { it.path !in hidden }.sortedBy { it.path.lowercase() } to unsupported
    }

    private fun read(rel: String): ByteArray? {
        val f = File(dir(), rel)
        if (f.isFile && f.canRead()) return runCatching { f.readBytes() }.getOrNull()
        return external()?.read("$FOLDER/$rel", KbFormats.maxBytes(rel, MAX_BYTES))
    }

    /** Brings the index up to date. [force] = 重建索引 (reads every file again). Returns the status. */
    fun refresh(force: Boolean = false): Status = synchronized(lock) {
        purgeTrash()
        val (files, unsupported) = scan()
        val old = load()
        val plan = KbChanges.plan(old.files, files, force)
        if (plan.changed || force) {
            // 4.0.0 Beta7 第9包（A7）：整个知识库最多 [KbCap.MAX_CHUNKS] 段，超出的新文件只收录前一部分（标「只收录了前一部分」）。
            val fresh = KbCap.fit(plan.keep, plan.reindex.map { f -> index(f) })
            val next = KbIndexData(files = (plan.keep + fresh).sortedBy { it.path.lowercase() })
            data = next
            ranker = null
            runCatching {
                indexFile.parentFile?.mkdirs()
                val tmp = File(indexFile.path + ".tmp")
                tmp.writeText(json.encodeToString(KbIndexData.serializer(), next))
                if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) }
            }
        }
        lastScan = System.currentTimeMillis()
        if (plan.changed || force) semantic?.indexChanged() // fill the new chunks' vectors in the background
        val d = load()
        nonEmpty = d.files.any { it.chunks.isNotEmpty() }
        Status(d.files.size, d.files.sumOf { it.chunks.size }, unsupported, tooLarge, d.files.count { it.truncated })
    }

    /**
     * 2.7.2：读一个文件并切片。本地的纯文本走流式（编码识别 + 按段切片，不整本读进一个字符串）；
     * 其它（网页 / EPUB / 只能经 SAF 读的）整块读。
     */
    private fun index(f: KbSourceFile): KbFileEntry {
        val local = File(dir(), f.path)
        if (KbFormats.streamable(f.path) && local.isFile && local.canRead()) {
            val c = runCatching { KbText.chunkFile(local) }.getOrNull()
            return KbFileEntry(f.path, f.size, f.mtime, c?.chunks.orEmpty(), truncated = c?.truncated == true)
        }
        if (KbFormats.streamable(f.path)) {
            val c = runCatching { external()?.read("$FOLDER/${f.path}", KbFormats.maxBytes(f.path, MAX_BYTES))?.let { KbText.chunkStream(it.inputStream()) } }.getOrNull()
            return KbFileEntry(f.path, f.size, f.mtime, c?.chunks.orEmpty(), truncated = c?.truncated == true)
        }
        // 4.0.0 Beta7 第9包（A12）：PDF / EPUB / Office 超页数 / 字数时也记下「只收录了前一部分」。
        val x = read(f.path)?.let { KbFormats.extract(f.path, it) }
        return KbFileEntry(f.path, f.size, f.mtime, KbChunker.chunk(x?.text.orEmpty()), truncated = x?.truncated == true)
    }

    /** Whether the folder holds at least one indexable file (lists the folder; no reading). */
    fun hasFiles(): Boolean = runCatching { scan().first.isNotEmpty() }.getOrDefault(false).also { nonEmpty = it }

    @Volatile private var nonEmpty: Boolean? = null

    /**
     * Last known 「has files」 (an empty folder is listed again at most once a minute): decides whether
     * kb_search is listed and 引用知识库 runs, so the prompt does not flip on every turn.
     */
    fun nonEmptyCached(): Boolean {
        val known = nonEmpty
        if (known == true) return true
        // An empty folder is looked at again now and then (files dropped in from outside the app).
        if (known == false && System.currentTimeMillis() - lastEmptyCheck < 60_000L) return false
        lastEmptyCheck = System.currentTimeMillis()
        return hasFiles()
    }
    @Volatile private var lastEmptyCheck = 0L

    /** Top [limit] chunks for [query]; refreshes the index first (at most every few seconds). */
    fun search(query: String, limit: Int, boostFiles: Collection<String> = emptyList()): List<KbHit> = ranker().search(query, limit, boostFiles)

    /**
     * 4.0.0 Beta6（M4-a）：混合检索（BM25 + 向量，RRF），与对话模式「引用知识库」同一管线；
     * 没有嵌入模型 / 向量没建好时返回 null（调用方退回 [search]）。智能体的 search_knowledge 用它。
     */
    fun searchHybrid(query: String, limit: Int): List<KbHit>? =
        semantic?.let { s -> runCatching { s.hits(query, emptyList(), emptySet(), limit) }.getOrNull() }?.takeIf { it.isNotEmpty() }

    /** every indexed chunk (refreshed like [search]); the same list until the index changes. */
    fun allChunks(): List<KbChunk> = ranker().chunks

    /** idf of a token over the current index (for KbQuery.build). */
    fun idf(token: String): Double = ranker().idf(token)

    /** a file's chunks as indexed (empty when unknown). */
    fun chunksOf(path: String): List<String> = synchronized(lock) { load().files.firstOrNull { it.path == path }?.chunks.orEmpty() }

    private fun ranker(): KbRanker {
        return synchronized(lock) {
            if (System.currentTimeMillis() - lastScan > RESCAN_MS) refresh()
            ranker ?: KbRanker(load().files.flatMap { f -> f.chunks.mapIndexed { i, t -> KbChunk(f.path, t, i) } }).also { ranker = it }
        }
    }

    // ---- 2.2.9 D1: file list, delete, cite counts (kb_stats.json beside the index) ----

    private val statsFile: File get() = File(indexFile.parentFile ?: File("."), STATS)
    private var stats: MutableMap<String, KbStat>? = null

    private fun loadStats(): MutableMap<String, KbStat> = stats ?: runCatching {
        json.decodeFromString(KbStats.serializer(), statsFile.readText()).files.toMutableMap()
    }.getOrElse { HashMap() }.also { stats = it }

    private fun saveStats(m: Map<String, KbStat>) = runCatching {
        statsFile.parentFile?.mkdirs()
        val tmp = File(statsFile.path + ".tmp")
        tmp.writeText(json.encodeToString(KbStats.serializer(), KbStats(m.toMap())))
        if (!tmp.renameTo(statsFile)) { statsFile.delete(); tmp.renameTo(statsFile) }
    }

    /** Counts one citation for each distinct file of [files] (a reply was given its snippets). */
    fun cite(files: Collection<String>, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        if (files.isEmpty()) return@synchronized
        val m = loadStats()
        files.distinct().forEach { f -> m[f] = KbWeek.bump(m[f], now) }
        saveStats(m)
    }

    /** F: citations this week, files still in the folder only. */
    fun citesThisWeek(now: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val present = scan().first.map { it.path }.toSet()
        KbWeek.thisWeek(loadStats().filterKeys { it in present }.values, now)
    }

    /** The files in the folder with their index state and cite counts (no reading; the index is not refreshed). */
    fun files(): List<KbFileInfo> = synchronized(lock) {
        val idx = load().files.associateBy { it.path }
        val st = loadStats()
        scan().first.map { f ->
            val e = idx[f.path]
            KbFileInfo(f.path, f.size, e?.chunks?.size ?: 0, e != null && e.size == f.size && (f.mtime == 0L || e.mtime == f.mtime), st[f.path]?.count ?: 0, e?.truncated == true)
        }
    }

    /** Deletes [path] from knowledge/, drops it from the index and the stats. */
    fun delete(path: String): Boolean = synchronized(lock) {
        if (KbPaths.file(path) == null) return@synchronized false
        val f = File(dir(), path)
        // into the 回收站 when File access can move IRIDIS's copy. 2.3.4: anything else (SAF / content://,
        // possibly the user's own file) is never deleted — only its reference/index entry goes (restorable).
        val gone = (f.isFile && trash.put(path)) || refs.hide(path)
        if (!gone) return@synchronized false
        val d = load()
        if (d.files.any { it.path == path }) {
            val next = d.copy(files = d.files.filterNot { it.path == path })
            data = next
            runCatching {
                val tmp = File(indexFile.path + ".tmp")
                tmp.writeText(json.encodeToString(KbIndexData.serializer(), next))
                if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) }
            }
            nonEmpty = next.files.any { it.chunks.isNotEmpty() }
        }
        ranker = null
        loadStats().let { m -> if (m.remove(path) != null) saveStats(m) }
        semantic?.prune() // 4.0.0 Beta7 第9包（A8）：向量也马上清
        true
    }

    /** Copies a picked file into knowledge/ (a free name when it exists). Returns its relative path. */
    fun add(name: String, bytes: ByteArray, folder: String = ""): String? = synchronized(lock) {
        val clean = name.replace(Regex("[/\\\\:*?\"<>|\\u0000]"), "_").trim().ifEmpty { "file.txt" }
        val sub = KbPaths.folder(folder) ?: return@synchronized null
        val d = (if (sub.isEmpty()) dir() else File(dir(), sub)).apply { mkdirs() }
        var target = File(d, clean)
        var i = 2
        while (target.exists()) {
            val base = clean.substringBeforeLast('.', clean); val ext = clean.substringAfterLast('.', "")
            target = File(d, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"); i++
        }
        val ok = runCatching { target.writeBytes(bytes); true }.getOrDefault(false)
        val relName = KbPaths.join(sub, target.name)
        val rel = if (ok) relName else if (external()?.write("$FOLDER/$relName", bytes) == true) relName else null
        rel?.let { refs.unhide(it) }
        lastScan = 0
        rel
    }

    /** 2.7.2：导入结果。[path] = 存进来的相对路径；失败时 [tooLarge] 或读写出错。 */
    data class AddResult(val path: String?, val tooLarge: Boolean = false, val limit: Long = 0)

    /**
     * 2.7.2：边读边写（大文件不整个读进内存），超过该类文件上限 [KbFormats.maxBytes] 就停下、删掉半截并报告。
     * File 写不了（只有 SAF 授权）时退回 [add]（整块，上限内）。
     */
    fun addStream(name: String, input: java.io.InputStream, folder: String = ""): AddResult {
        val limit = KbFormats.maxBytes(name, MAX_BYTES)
        val clean = name.replace(Regex("[/\\\\:*?\"<>|\\u0000]"), "_").trim().ifEmpty { "file.txt" }
        val tmp = File(indexFile.parentFile ?: File("."), "kb-import.tmp")
        try {
            tmp.parentFile?.mkdirs()
            var total = 0L
            tmp.outputStream().buffered(1 shl 16).use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val k = input.read(buf); if (k < 0) break
                    total += k
                    if (total > limit) return AddResult(null, tooLarge = true, limit = limit)
                    out.write(buf, 0, k)
                }
            }
            val moved = synchronized(lock) {
                val sub = KbPaths.folder(folder) ?: return AddResult(null)
                val d = (if (sub.isEmpty()) dir() else File(dir(), sub)).apply { mkdirs() }
                var target = File(d, clean); var i = 2
                while (target.exists()) {
                    val base = clean.substringBeforeLast('.', clean); val ext = clean.substringAfterLast('.', "")
                    target = File(d, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"); i++
                }
                val ok = runCatching { tmp.renameTo(target) || (tmp.copyTo(target, overwrite = false).exists().also { tmp.delete() }) }.getOrDefault(false)
                if (ok) KbPaths.join(sub, target.name).also { refs.unhide(it); lastScan = 0 } else null
            }
            if (moved != null) return AddResult(moved)
            // only the SAF grant can write there: whole bytes (within the cap)
            return AddResult(add(name, tmp.readBytes(), folder))
        } finally {
            tmp.delete()
        }
    }

    // ---- 2.3.2: edit text files, folders ----

    /** Text of [path] for the editor; null when it is not an editable text file or cannot be read. */
    fun readText(path: String): String? = synchronized(lock) {
        val p = KbPaths.file(path) ?: return@synchronized null
        if (!KbPaths.editable(p)) return@synchronized null
        // 2.7.2：大文件（> 4 MB）不进编辑器（整本读进输入框会卡死）
        if (File(dir(), p).length() > MAX_BYTES) return@synchronized null
        read(p)?.let { KbFormats.text(p, it) }
    }

    /** Overwrites [path] in place with [text] and re-indexes it. */
    fun writeText(path: String, text: String): Boolean = synchronized(lock) {
        val p = KbPaths.file(path) ?: return@synchronized false
        if (!KbPaths.editable(p)) return@synchronized false
        val bytes = text.toByteArray(Charsets.UTF_8)
        val f = File(dir(), p)
        val ok = runCatching {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp~")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } else true
        }.getOrDefault(false) || external()?.write("$FOLDER/$p", bytes) == true
        if (!ok) return@synchronized false
        dropIndex { it == p }
        refresh()
        true
    }

    /** Sub-folders of knowledge/ (relative, '/'-separated), at most [KbPaths.MAX_FOLDER_DEPTH] deep. */
    fun folders(): List<String> = synchronized(lock) {
        val d = dir()
        if (!d.isDirectory) return@synchronized emptyList()
        d.walkTopDown().maxDepth(KbPaths.MAX_FOLDER_DEPTH).onEnter { it == d || !it.name.startsWith(".") }.filter { it.isDirectory && it != d && !it.name.startsWith(".") }
            .map { it.relativeTo(d).path.replace(File.separatorChar, '/') }.sortedBy { it.lowercase() }.toList()
    }

    /** Creates folder [name] in [parent]; returns its path, or null (bad name, too deep, exists). */
    fun mkdir(parent: String, name: String): String? = synchronized(lock) {
        val pp = KbPaths.folder(parent) ?: return@synchronized null
        val n = KbPaths.name(name) ?: return@synchronized null
        val rel = KbPaths.join(pp, n)
        if (KbPaths.depth(rel) > KbPaths.MAX_FOLDER_DEPTH) return@synchronized null
        val f = File(dir(), rel)
        if (f.exists()) return@synchronized null
        if (f.mkdirs()) rel else null
    }

    /** Renames folder [path] (same parent); index entries and cite counts follow. */
    fun renameFolder(path: String, newName: String): String? = synchronized(lock) {
        val p = KbPaths.folder(path)?.takeIf { it.isNotEmpty() } ?: return@synchronized null
        val n = KbPaths.name(newName) ?: return@synchronized null
        val target = KbPaths.join(p.substringBeforeLast('/', ""), n)
        val src = File(dir(), p); val dst = File(dir(), target)
        if (!src.isDirectory || dst.exists() || !src.renameTo(dst)) return@synchronized null
        moved(p, target, folder = true)
        target
    }

    /** Deletes folder [path] and everything in it. */
    fun deleteFolder(path: String): Boolean = synchronized(lock) {
        val p = KbPaths.folder(path)?.takeIf { it.isNotEmpty() } ?: return@synchronized false
        val f = File(dir(), p)
        if (!f.isDirectory) return@synchronized false
        // never delete when the folder cannot go to the 回收站: hide its files' references instead.
        if (!trash.put(p)) {
            val under = scan().first.map { it.path }.filter { KbPaths.under(it, p) }
            if (under.isEmpty() || !under.all { refs.hide(it) }) return@synchronized false
        }
        dropIndex { KbPaths.under(it, p) }
        loadStats().let { m -> if (m.keys.removeAll { KbPaths.under(it, p) }) saveStats(m) }
        lastScan = 0
        semantic?.prune() // A8
        true
    }

    /** Whether folder [path] holds anything. */
    fun folderEmpty(path: String): Boolean = KbPaths.folder(path)?.let { File(dir(), it).list()?.isEmpty() } ?: true

    /** Moves file [path] into [folder] (a free name when taken). Returns the new path. */
    fun move(path: String, folder: String): String? = synchronized(lock) {
        val p = KbPaths.file(path) ?: return@synchronized null
        val to = KbPaths.folder(folder) ?: return@synchronized null
        if (p.substringBeforeLast('/', "") == to) return@synchronized p
        val src = File(dir(), p)
        if (!src.isFile) return@synchronized null
        val d = (if (to.isEmpty()) dir() else File(dir(), to)).apply { mkdirs() }
        val name = src.name
        var target = File(d, name); var i = 2
        while (target.exists()) {
            val base = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "")
            target = File(d, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"); i++
        }
        if (!src.renameTo(target)) return@synchronized null
        val rel = KbPaths.join(to, target.name)
        moved(p, rel, folder = false)
        rel
    }

    private fun moved(from: String, to: String, folder: Boolean) {
        fun map(x: String): String? = if (x == from) to else if (folder && KbPaths.under(x, from)) to + x.substring(from.length) else null
        val d = load()
        val next = d.copy(files = d.files.map { e -> map(e.path)?.let { e.copy(path = it) } ?: e }.sortedBy { it.path.lowercase() })
        saveIndex(next)
        val m = loadStats()
        val moves = m.keys.mapNotNull { k -> map(k)?.let { k to it } }
        if (moves.isNotEmpty()) { moves.forEach { (a, b) -> m.remove(a)?.let { m[b] = it } }; saveStats(m) }
        lastScan = 0
    }

    private fun dropIndex(match: (String) -> Boolean) {
        val d = load()
        if (d.files.none { match(it.path) }) return
        saveIndex(d.copy(files = d.files.filterNot { match(it.path) }))
    }

    private fun saveIndex(next: KbIndexData) {
        data = next
        ranker = null
        nonEmpty = next.files.any { it.chunks.isNotEmpty() }
        runCatching {
            indexFile.parentFile?.mkdirs()
            val tmp = File(indexFile.path + ".tmp")
            tmp.writeText(json.encodeToString(KbIndexData.serializer(), next))
            if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) }
        }
    }

    companion object {
        const val FOLDER = "knowledge"
        const val MAX_BYTES = 4_000_000L
        const val STATS = "kb_stats.json"
        private const val RESCAN_MS = 5_000L
    }
}
