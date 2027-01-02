package com.iris.localai.data

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.mobi.MobiAssets
import com.iris.localai.engine.mobi.MobiSupport
import com.iris.localai.engine.geniex.QairtBundle
import com.iris.localai.knowledge.KbEmbedModels
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.iris.localai.engine.EngineFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/**
 * LLM models (2.1.0): in the public `Download/IRIDIS/models` when 全部文件访问 is granted (survives an
 * uninstall / the applicationId change), else in the app-specific external directory
 * `Android/data/<pkg>/files/models` (no permission needed). Both folders are listed; see [ModelDirs].
 * Users can import through the system picker, download, or push files there with adb / a file manager.
 */
class ModelRepository(private val context: Context) {

    /** The app-specific folder (pre-2.1.0 location, and the fallback). Resolved on first use, not at startup. */
    val privateDir: File by lazy {
        (context.getExternalFilesDir(ModelDirs.SUB) ?: File(context.filesDir, ModelDirs.SUB)).apply { mkdirs() }
    }

    /** Re-evaluated on every call (cheap), so granting 全部文件访问 later switches to the shared folder. */
    // one resolver for downloads and imports (follows the configured storage location, see ModelStorage).
    fun location(): ModelDirs.Location = ModelStorage.location(privateDir)

    /** Where new models are written right now (shared when available). */
    val modelsDir: File get() = location().dir.apply { mkdirs() }

    /** `.part` files of imports in progress; [refresh] must not delete them underneath the copy. */
    private val activeParts: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val _models = MutableStateFlow<List<LocalModel>>(emptyList())
    val models: StateFlow<List<LocalModel>> = _models.asStateFlow()

    /** 4.0.0 Beta8：至少扫描过一次目录（之前列表为空不代表没有模型）。 */
    @Volatile var scanned = false
        private set

    suspend fun refresh(): List<LocalModel> = withContext(Dispatchers.IO) {
        val loc = location()
        loc.dir.mkdirs()
        val mnn = ModelFormat.MNN in EngineFactory.supportedFormats
        val listings = loc.listDirs.map { dir ->
            val files = dir.listFiles().orEmpty()
            // The prefix, segments and MNN directory are the persisted resume state. A list
            // refresh cannot tell a failed transfer from an orphan. Only explicit cleanup may
            // discard these, even when no process-local claim survived a restart.
            // 3.4.1：自己下载 / 改名放进来的 GGUF（没有 .gguf 后缀）按文件头认出来，补上后缀
            val named = files.filterNot { it.name.endsWith(PART_SUFFIX) || SEG_RE.matches(it.name) }
                .map { f -> if (ModelFormat.GGUF in EngineFactory.supportedFormats) GgufSniff.fixName(f) else f }
            named.flatMap { f -> entriesOf(f, mnn) }
                // projector files (mmproj) belong to their parent model; never listed as models
                // anywhere (home menu, 档位与加载, 模型管理, GUI pickers). They stay on disk (and move
                // with the models), they are just not entries.
                .filterNot { isProjectorFile(it.fileName) }
                // split GGUF — only part 1 is a model (llama.cpp opens the rest next to it)
                .filterNot { isSplitTail(it.fileName) }
                .filterNot { KbEmbedModels.isEmbedFile(it.fileName) } // 知识库嵌入模型 are not chat models
        }
        // 3.3.2：直接使用的原文件（文件还在才列出；路径记录保留，SD 卡 / 权限暂时不在时不丢）
        val linkedList = linkedPaths().mapNotNull { p -> File(p).takeIf { it.isFile && it.length() > 0 }?.let { f -> entryOf(f, mnn)?.copy(linked = true) } }
        val list = ModelOrder.apply(ModelDirs.merge(listings + listOf(linkedList)) { it.fileName }.map { it.copy(alias = ModelAliases.of(it.fileName)) }.sortedBy { it.displayName.lowercase() }, savedOrder())
        _models.value = list
        scanned = true
        list
    }

    /** 改显示名（不动文件），立即刷新列表。 */
    fun rename(fileName: String, name: String?) {
        ModelAliases.set(context, fileName, name)
        _models.value = _models.value.map { if (it.fileName == fileName) it.copy(alias = ModelAliases.of(fileName)) else it }
    }

    /** the user's own order (模型管理 › 拖动排序); the home menu lists models in this order. */
    private val orderPrefs by lazy { context.getSharedPreferences("iris_model_order", Context.MODE_PRIVATE) }

    private fun savedOrder(): List<String> = orderPrefs.getString("order", "").orEmpty().split('\n').filter { it.isNotBlank() }

    /** Moves [from] to [to] in the current list and remembers the new order. */
    fun move(from: Int, to: Int) {
        val cur = _models.value.toMutableList()
        if (from !in cur.indices || to !in cur.indices || from == to) return
        cur.add(to, cur.removeAt(from))
        _models.value = cur
        // Keep names of models that are not on disk right now (e.g. a removed SD card) in place.
        val names = cur.map { it.fileName }
        val merged = names + savedOrder().filter { it !in names }
        orderPrefs.edit().putString("order", merged.joinToString("\n")).apply()
    }

    /** a GGUF model folder (main .gguf + optional mmproj*.gguf) lists its main(s); everything else as [entryOf]. */
    private fun entriesOf(f: File, mnn: Boolean): List<LocalModel> {
        // a MobiInfer folder holds .gguf files too — never list them as GGUF models.
        if (f.isDirectory && !f.name.endsWith(PART_SUFFIX) && MobiAssets.isAssetDir(f)) return listOfNotNull(entryOf(f, mnn))
        if (f.isDirectory && !f.name.endsWith(PART_SUFFIX) && !f.name.startsWith(".") && ModelFormat.GGUF in EngineFactory.supportedFormats) {
            val names = f.list().orEmpty().toList()
            if (!(mnn && MnnModels.isModelDir(f))) {
                val mains = GgufFolder.mainsIn(names)
                if (mains.isNotEmpty()) return mains.mapNotNull { n -> entryOf(File(f, n), mnn) }
            }
        }
        return listOfNotNull(entryOf(f, mnn))
    }

    private fun entryOf(f: File, mnn: Boolean = ModelFormat.MNN in EngineFactory.supportedFormats): LocalModel? {
        if (f.name.endsWith(PART_SUFFIX) || f.name.startsWith(".")) return null
        if (f.isDirectory) {
            if (mnn && MnnModels.isModelDir(f)) return LocalModel(f.name, f.absolutePath, MnnModels.folderSize(f), ModelFormat.MNN)
            if (ModelFormat.MOBI in EngineFactory.supportedFormats && MobiAssets.isAssetDir(f))
                return LocalModel(f.name, f.absolutePath, MnnModels.folderSize(f), ModelFormat.MOBI)
            // Qualcomm AI Hub QAIRT bundle folders (GenieX, full flavour).
            if (ModelFormat.QAIRT in EngineFactory.supportedFormats &&
                QairtBundle.isFileSet(f.list().orEmpty().toSet())
            ) return LocalModel(f.name, f.absolutePath, MnnModels.folderSize(f), ModelFormat.QAIRT)
            return null
        }
        val format = ModelFormat.fromFileName(f.name)?.takeIf { it in EngineFactory.supportedFormats } ?: return null
        val size = f.length() // 0 for directories / missing files
        if (size <= 0 || !f.isFile) return null
        // 3.4.5（C-05）：分卷 GGUF 的第一卷（直接使用 / 根层）把同目录其余分卷的大小也算上
        if (format == ModelFormat.GGUF && !f.canRead()) return null
        val parts = if (format == ModelFormat.GGUF && GgufSearch.SPLIT.containsMatchIn(f.name)) {
            val names = f.parentFile?.listFiles().orEmpty()
                .filter { it.isFile && it.canRead() && it.length() > 0L }.map { it.name }
            if (!GgufFolder.isCompleteMain(f.name, names)) return null
            GgufFolder.splitSiblings(f.name, names).sumOf { File(f.parentFile, it).length() }
        } else 0L
        return LocalModel(f.name, f.absolutePath, size + parts, format)
    }

    /** Progress of [moveToShared]; null when idle. */
    data class MoveState(val done: Long, val total: Long, val current: String, val error: String? = null, val active: Boolean = true) {
        val progress: Float get() = if (total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    }
    private val _move = MutableStateFlow<MoveState?>(null)
    val moveState: StateFlow<MoveState?> = _move.asStateFlow()

    /** Private-folder models that a move would take (empty when the shared folder is not available). */
    fun pendingMove(keep: Set<String> = emptySet()): ModelDirs.MovePlan {
        val loc = location()
        if (!loc.shared) return ModelDirs.MovePlan(emptyList(), emptyList())
        return ModelDirs.planMove(loc.privateDir, loc.dir, { entryOf(it) != null }, keep)
    }

    /**
     * One-time move of the private models into `Download/IRIDIS/models` (user-started from 存储空间;
     * never automatic — it can be many GB). [keep] = paths in use (skipped). Returns (moved, skipped).
     */
    suspend fun moveToShared(keep: Set<String> = emptySet()): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val loc = location()
        if (!loc.shared) throw IOException(I18n.s(R.string.data_44db6e))
        val plan = ModelDirs.planMove(loc.privateDir, loc.dir, { entryOf(it) != null }, keep)
        val total = plan.move.sumOf { ModelDirs.totalBytes(it) }
        var base = 0L
        var moved = 0
        val job = coroutineContext
        _move.value = MoveState(0, total, "")
        try {
            for (src in plan.move) {
                val part = src.name + ".move" + PART_SUFFIX
                if (!activeParts.add(part)) continue
                try {
                    val size = ModelDirs.totalBytes(src)
                    _move.value = MoveState(base, total, src.name)
                    ModelDirs.moveEntry(src, loc.dir, checkCancel = { job.ensureActive() }) { got ->
                        _move.value = MoveState(base + got, total, src.name)
                    }
                    base += size
                    moved += 1
                } finally {
                    activeParts.remove(part)
                }
            }
            _move.value = null
        } catch (t: Throwable) {
            _move.value = if (t is kotlinx.coroutines.CancellationException) null
            else MoveState(base, total, "", error = t.message ?: t.javaClass.simpleName, active = false)
            refresh()
            throw t
        }
        refresh()
        moved to plan.skipped.size
    }

    fun clearMoveError() { if (_move.value?.active == false) _move.value = null }

    fun find(fileName: String?): LocalModel? = fileName?.let { n -> _models.value.firstOrNull { it.fileName == n } ?: remoteFind(n) }

    /** 3.3.6：外部模型条目（AppContainer 接到 [com.iris.localai.engine.remote.RemoteProviders]）；不进本地模型列表。 */
    @Volatile var remoteFind: (String) -> LocalModel? = { null }

    suspend fun delete(model: LocalModel) = withContext(Dispatchers.IO) {
        // 3.3.2：直接使用的原文件只从列表移除，绝不删文件
        if (model.linked || model.path in linkedPaths()) { saveLinks(linkedPaths() - model.path); refresh(); return@withContext }
        val f = File(model.path)
        // a GGUF model in its own folder → the whole folder (main + mmproj + shards) goes,
        // unless the folder is a models root or still holds another main model.
        val parent = f.parentFile
        val roots = location().listDirs.map { it.absolutePath }.toSet() + modelsDir.absolutePath
        if (f.isFile && parent != null && parent.absolutePath !in roots && GgufFolder.isGguf(f.name) &&
            parent.list()?.all { it == f.name || companionOf(f.name, it) || isProjectorFile(it) } == true
        ) { parent.deleteRecursively(); refresh(); return@withContext }
        if (f.isDirectory) f.deleteRecursively() else f.delete()
        // the other parts of a split GGUF and the projector downloaded with it go too
        f.parentFile?.listFiles()?.filter { companionOf(f.name, it.name) }?.forEach { it.delete() }
        refresh()
    }

    /**
     * Copies a user-picked document into the models directory, reporting progress in [0,1]. 2.5.2: the
     * directory is [modelsDir] — the same [ModelStorage] resolution as MnnHub downloads, so it follows
     * the storage location (Download/IRIDIS/models) instead of falling back to Android/data.
     */
    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): LocalModel = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0)
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        var fileName = sanitizeFileName(name ?: uri.lastPathSegment ?: "model.gguf")
        var picked = ModelFormat.fromFileName(fileName)?.takeIf { it in EngineFactory.supportedFormats }
        // 3.4.1：后缀不对（改过名 / 魔搭下载的无后缀文件）时看文件头，是 GGUF 就按 GGUF 导入
        if (picked == null && ModelFormat.GGUF in EngineFactory.supportedFormats) {
            val head = ByteArray(4)
            val n = runCatching { resolver.openInputStream(uri)?.use { GgufSniff.readFully(it, head) } ?: 0 }.getOrDefault(0)
            if (GgufSniff.isGguf(head, n)) { fileName = GgufSniff.withExt(fileName); picked = ModelFormat.GGUF }
        }
        val format = picked
            ?: throw IOException("不支持的文件类型：$fileName（支持 ${EngineFactory.supportedFormats.flatMap { it.extensions }.joinToString(" / ") { ".$it" }}）")

        if (format == ModelFormat.GGUF && !GgufFolder.isCompleteMain(fileName, listOf(fileName))) {
            throw IOException(fileName + I18n.s(R.string.models_1366d0))
        }
        val modelsDir = this@ModelRepository.modelsDir
        // a GGUF goes into models/<name>/ (so a projector can sit next to it); other formats stay loose.
        val ggufDir = if (format == ModelFormat.GGUF) File(modelsDir, GgufFolder.folderFor(fileName)) else null
        val target = File(ggufDir ?: modelsDir, fileName)
        if (target.exists() || find(fileName) != null || (ggufDir != null && ggufDir.exists() && GgufFolder.mainsIn(ggufDir.list().orEmpty().toList()).isNotEmpty())) throw IOException(I18n.s(R.string.data_f95dbe, fileName))
        if (size > 0) {
            val free = StatFs(modelsDir.absolutePath).availableBytes
            if (free < size + 256L * 1024 * 1024) {
                throw IOException(I18n.s(R.string.data_9c1de2, Format.bytes(size), Format.bytes(free)))
            }
        }

        val part = File(modelsDir, fileName + ".import" + PART_SUFFIX)
        if (!activeParts.add(part.name)) throw IOException(I18n.s(R.string.data_0ba8e0, fileName))
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException(I18n.s(R.string.data_c15415))
            input.use { ins ->
                part.outputStream().buffered(1 shl 20).use { out ->
                    val buf = ByteArray(1 shl 20)
                    var copied = 0L
                    var lastReport = 0L
                    var first = true
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = ins.read(buf)
                        if (n < 0) { break }
                        if (first && format == ModelFormat.GGUF) {
                            first = false
                            if (n < 4 || buf[0] != 'G'.code.toByte() || buf[1] != 'G'.code.toByte() ||
                                buf[2] != 'U'.code.toByte() || buf[3] != 'F'.code.toByte()
                            ) throw IOException(I18n.s(R.string.data_0f2c7d))
                        }
                        out.write(buf, 0, n)
                        copied += n
                        if (size > 0 && copied - lastReport > 8L * 1024 * 1024) {
                            lastReport = copied
                            onProgress((copied.toDouble() / size).toFloat().coerceIn(0f, 1f))
                        }
                    }
                    // 3.3.4：已知大小时核对复制字节数，不符说明源文件读到一半断了，不改名（catch 里删临时文件）。
                    if (!ModelFiles.copyComplete(copied, size)) throw IOException(I18n.s(R.string.mm245_incomplete, fileName))
                }
            }
            target.parentFile?.mkdirs(); if (!part.renameTo(target)) throw IOException(I18n.s(R.string.data_04dd9d))
            onProgress(1f)
        } catch (t: Throwable) {
            part.delete()
            throw t
        } finally {
            activeParts.remove(part.name)
        }
        refresh()
        LocalModel(target.name, target.absolutePath, target.length(), format)
    }

    private fun sanitizeFileName(name: String): String = ModelFiles.sanitizeFileName(name)

    // ---- 3.3.2 直接使用原文件（[ModelLinks]） ----
    private val linkPrefs by lazy { context.getSharedPreferences("iris_model_links", Context.MODE_PRIVATE) }
    fun linkedPaths(): List<String> {
        val cur = linkPrefs.getString("paths", null)
        if (cur == null) {
            // 3.4.5（I-021）：重装后从 下载/IRIDIS 里的备份找回（需全部文件访问才读得到；读不到下次再试）。
            val restored = ModelLinks.restore(null, runCatching { linkBackupFile()?.takeIf { it.isFile }?.readText() }.getOrNull())
            if (restored != null) { linkPrefs.edit().putString("paths", restored).apply(); return ModelLinks.decode(restored) }
        }
        return ModelLinks.decode(cur)
    }
    private fun linkBackupFile(): File? = runCatching {
        val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS) ?: return null
        File(File(dl, com.iris.localai.agent.workspace.WorkspaceResolver.FOLDER), ModelLinks.BACKUP_NAME)
    }.getOrNull()
    private fun saveLinks(paths: Collection<String>) {
        val v = ModelLinks.encode(paths)
        linkPrefs.edit().putString("paths", v).apply()
        runCatching { linkBackupFile()?.let { it.parentFile?.mkdirs(); it.writeText(v) } }
    }

    /** 选择器选中的文件能直接用就返回它（需全部文件访问、单个 GGUF、不在模型文件夹里），否则 null（照旧复制）。 */
    fun linkCandidate(uri: Uri): File? = runCatching {
        if (ModelFormat.GGUF !in EngineFactory.supportedFormats) return null
        if (!runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)) return null
        if (!android.provider.DocumentsContract.isDocumentUri(context, uri)) return null
        val root = android.os.Environment.getExternalStorageDirectory()?.absolutePath ?: return null
        val path = ModelLinks.pathFromDocId(uri.authority, android.provider.DocumentsContract.getDocumentId(uri), root) ?: return null
        File(path).takeIf { ModelLinks.canLink(it, location().listDirs + modelsDir) }
    }.getOrNull()

    /** 3.4.2：选中的文件夹能直接用（需全部文件访问、在手机存储里）就返回里面的 GGUF，否则 null（照旧复制）。 */
    fun linkFolderCandidates(tree: Uri): List<File>? = runCatching {
        if (ModelFormat.GGUF !in EngineFactory.supportedFormats) return null
        if (!runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)) return null
        val root = android.os.Environment.getExternalStorageDirectory()?.absolutePath ?: return null
        val path = ModelLinks.pathFromDocId(tree.authority, android.provider.DocumentsContract.getTreeDocumentId(tree), root) ?: return null
        ModelLinks.folderGgufs(File(path), location().listDirs + modelsDir).takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** 3.4.2：一次记下多个原文件（重名的跳过），返回新加的个数。 */
    suspend fun linkAll(files: List<File>): Int = withContext(Dispatchers.IO) {
        val have = linkedPaths().toSet()
        val names = _models.value.map { it.fileName }.toMutableSet()
        val add = files.filter { f -> f.absolutePath !in have && names.add(f.name) }.map { it.absolutePath }
        if (add.isNotEmpty()) saveLinks(linkedPaths() + add)
        refresh()
        add.size
    }

    /** 记下 [file] 的路径并列出（不复制）。重名、不是 GGUF 时抛出带说明的 IOException。 */
    suspend fun link(file: File): LocalModel = withContext(Dispatchers.IO) {
        if (find(file.name) != null) throw IOException(I18n.s(R.string.data_f95dbe, file.name))
        if (!GgufFolder.isReadyOnDisk(file)) throw IOException(file.name + I18n.s(R.string.models_1366d0))
        val head = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(-1)
        if (!ModelLinks.isGgufHeader(head, n)) throw IOException(I18n.s(R.string.data_0f2c7d))
        saveLinks(linkedPaths() + file.absolutePath)
        refresh()
        find(file.name) ?: throw IOException(I18n.s(R.string.mm245_incomplete, file.name))
    }

    /**
     * copy a user-picked mmproj GGUF next to [model]; returns its file name (always contains "mmproj").
     * models imported before 2.3.5 sit directly in models/ (no folder of their own). Returning
     * from the file picker resumes 模型与加载, whose [refresh] deleted every unregistered `.part` in that
     * top-level folder — the copy failed half way and the error was swallowed, so picking did nothing.
     * The `.part` is now registered in [activeParts], the name is tied to the model ([mmprojTargetName]),
     * and an existing file of another size is replaced instead of being reused.
     */
    suspend fun importMmproj(model: LocalModel, uri: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var raw: String? = null
        var srcSize = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    raw = c.getString(0)
                    if (!c.isNull(1)) { srcSize = c.getLong(1) }
                }
            }
        }
        val picked = sanitizeFileName(raw ?: uri.lastPathSegment?.substringAfterLast('/') ?: "mmproj.gguf")
        if (!GgufFolder.isGguf(picked)) throw IOException("请选择 .gguf 格式的 mmproj 文件")
        val dir = File(model.path).parentFile ?: modelsDir
        val flat = location().listDirs.any { runCatching { it.canonicalPath == dir.canonicalPath }.getOrDefault(false) }
        val name = mmprojTargetName(File(model.path).name, picked, flat)
        val target = File(dir, name)
        if (target.isFile && (srcSize < 0 || target.length() == srcSize)) return@withContext name
        val part = File(dir, name + ".import" + PART_SUFFIX)
        if (!activeParts.add(part.name)) throw IOException(I18n.s(R.string.data_0ba8e0, name))
        try {
            (resolver.openInputStream(uri) ?: throw IOException(I18n.s(R.string.data_31f711, name))).use { ins ->
                part.outputStream().buffered(1 shl 20).use { os -> ins.copyTo(os, 1 shl 20) }
            }
            if (srcSize > 0 && part.length() != srcSize) throw IOException(I18n.s(R.string.mm245_incomplete, name))
            target.parentFile?.mkdirs()
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw IOException(I18n.s(R.string.data_04dd9d))
        } catch (t: Throwable) { part.delete(); throw t } finally { activeParts.remove(part.name) }
        name
    }

    /**
     * Copies a user-picked folder (system folder picker, ACTION_OPEN_DOCUMENT_TREE) that holds an
     * MNN model — config.json + llm.mnn + weights + tokenizer — into the models directory.
     */
    suspend fun importFolder(tree: Uri, onPair: (modelId: String, mmproj: String) -> Unit = { _, _ -> }, onProgress: (Float) -> Unit): LocalModel = withContext(Dispatchers.IO) {
        val qairt = ModelFormat.QAIRT in EngineFactory.supportedFormats
        val resolver = context.contentResolver
        val rootId = android.provider.DocumentsContract.getTreeDocumentId(tree)
        data class Entry(val rel: String, val docId: String, val size: Long)
        val entries = ArrayList<Entry>()
        fun walk(docId: String, prefix: String, depth: Int) {
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            resolver.query(
                children,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                    android.provider.DocumentsContract.Document.COLUMN_SIZE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = ModelFiles.sanitizeFileName(c.getString(1) ?: continue)
                    val mime = c.getString(2).orEmpty()
                    val size = if (c.isNull(3)) -1L else c.getLong(3)
                    if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < 2) walk(id, "$prefix$name/", depth + 1)
                    } else if (MnnModels.shouldCopy(name)) {
                        entries += Entry(prefix + name, id, size)
                    }
                }
            }
        }
        walk(rootId, "", 0)
        val topNames = entries.filter { '/' !in it.rel }.map { it.rel }.toSet()
        // 导入 MobiInfer 模型文件夹（整个文件夹原样复制）。
        val mobi = MobiAssets.isFileSet(entries.map { it.rel })
        if (mobi && ModelFormat.MOBI !in EngineFactory.supportedFormats) throw IOException(I18n.s(R.string.r403_mobi_full_only))
        if (mobi && !MobiSupport.deviceOk()) throw IOException(I18n.s(R.string.r403_mobi_unsupported))
        // a folder of GGUF files (main + mmproj) → flat GGUF imports, projector linked.
        if (!mobi && !MnnModels.isModelFileSet(topNames) && topNames.any { GgufFolder.isGguf(it) }) {
            val ggufEntries = entries.filter { '/' !in it.rel && GgufFolder.isGguf(it.rel) }
            val sniffed = ggufEntries.filter { !isProjectorFile(it.rel) }.filter { e ->
                runCatching {
                    resolver.openInputStream(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, e.docId))?.use { ins ->
                        val b = ByteArray(256 * 1024); var n = 0
                        while (n < b.size) { val r = ins.read(b, n, b.size - n); if (r < 0) break; n += r }
                        GgufFolder.headerIsProjector(b.copyOf(n))
                    } ?: false
                }.getOrDefault(false)
            }.map { it.rel }.toSet()
            val incomplete = ggufEntries.firstOrNull { e ->
                e.size == 0L || (!GgufFolder.isSplitTail(e.rel) && !GgufFolder.isCompleteMain(e.rel, topNames))
            }
            if (incomplete != null) throw IOException(incomplete.rel + I18n.s(R.string.models_1366d0))
            val plan = GgufFolder.classify(topNames, sniffed) ?: throw IOException("文件夹里只有视觉投影 (mmproj)，没有主模型 GGUF")
            if (ModelFormat.GGUF !in EngineFactory.supportedFormats) throw IOException("不支持 GGUF")
            val root = this@ModelRepository.modelsDir
            // the pair lives in models/<folder name>/
            val dirName = sanitizeFileName(
                resolver.query(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                    arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    ?: GgufFolder.folderFor(plan.mains.first()),
            )
            val modelsDir = File(root, dirName)
            if (modelsDir.exists() || plan.mains.any { find(it) != null }) throw IOException(I18n.s(R.string.data_f95dbe, dirName))
            modelsDir.mkdirs()
            plan.copy.values.firstOrNull { File(modelsDir, it).exists() }?.let { throw IOException(I18n.s(R.string.data_f95dbe, it)) }
            val total = ggufEntries.sumOf { it.size.coerceAtLeast(0) }
            if (total > 0) {
                val free = StatFs(modelsDir.absolutePath).availableBytes
                if (free < total + 256L * 1024 * 1024) throw IOException(I18n.s(R.string.data_9c1de2, Format.bytes(total), Format.bytes(free)))
            }
            var copied = 0L; var lastReport = 0L
            val buf = ByteArray(1 shl 20)
            for (e in ggufEntries) {
                val targetName = plan.copy[e.rel] ?: continue
                val part = File(modelsDir, targetName + PART_SUFFIX)
                if (!activeParts.add(part.name)) throw IOException(I18n.s(R.string.data_8a5901, targetName))
                try {
                    val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
                    (resolver.openInputStream(uri) ?: throw IOException(I18n.s(R.string.data_31f711, e.rel))).use { ins ->
                        part.outputStream().buffered(1 shl 20).use { os ->
                            var got = 0L // 3.3.4：本文件已复制字节数
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = ins.read(buf)
                                if (n < 0) break
                                os.write(buf, 0, n); copied += n; got += n
                                if (total > 0 && copied - lastReport > 8L * 1024 * 1024) {
                                    lastReport = copied
                                    onProgress((copied.toDouble() / total).toFloat().coerceIn(0f, 1f))
                                }
                            }
                            // 3.3.4：已知大小时核对本文件字节数，不符就不改名（catch 里删临时文件）。
                            if (!ModelFiles.copyComplete(got, e.size)) throw IOException(I18n.s(R.string.mm245_incomplete, e.rel))
                        }
                    }
                    if (!part.renameTo(File(modelsDir, targetName))) throw IOException(I18n.s(R.string.data_04dd9d))
                } catch (t: Throwable) {
                    part.delete(); if (modelsDir.list().isNullOrEmpty()) modelsDir.delete(); throw t
                } finally {
                    activeParts.remove(part.name)
                }
            }
            onProgress(1f)
            plan.pairs.forEach { (m, p) -> onPair(m, p) }
            refresh()
            return@withContext find(plan.mains.first()) ?: throw IOException(I18n.s(R.string.mm245_incomplete, plan.mains.first()))
        }
        if (!mobi && ModelFormat.MNN !in EngineFactory.supportedFormats) throw IOException(I18n.s(R.string.data_c1bcc7))
        val folderFormat = when {
            mobi -> ModelFormat.MOBI
            MnnModels.isModelFileSet(topNames) -> ModelFormat.MNN
            qairt && QairtBundle.isFileSet(topNames) -> ModelFormat.QAIRT
            else -> throw IOException(
                I18n.s(R.string.data_ac190c) +
                    if (qairt) I18n.s(R.string.data_840d31) else "",
            )
        }
        // vc339：旧版 AI Hub Genie 包（没有 metadata.json）GenieX 加载不了，导入时就说明原因。
        if (folderFormat == ModelFormat.QAIRT && QairtBundle.isLegacyGenie(topNames)) {
            val yaml = entries.firstOrNull { it.rel == QairtBundle.TOOL_VERSIONS }?.let { e ->
                runCatching {
                    resolver.openInputStream(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, e.docId))
                        ?.use { ins -> String(ins.readBytes().let { b -> if (b.size > 65536) b.copyOf(65536) else b }) }
                }.getOrNull()
            }
            throw IOException(QairtBundle.legacyMessage(QairtBundle.toolVersionsQairt(yaml)))
        }
        val folderName = sanitizeFileName(
            resolver.query(android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?: rootId.substringAfterLast(':').substringAfterLast('/').ifBlank { "mnn-model" },
        )
        val modelsDir = this@ModelRepository.modelsDir
        val target = File(modelsDir, folderName)
        if (target.exists() || find(folderName) != null) throw IOException(I18n.s(R.string.data_f95dbe, folderName))
        val total = entries.sumOf { it.size.coerceAtLeast(0) }
        if (total > 0) {
            val free = StatFs(modelsDir.absolutePath).availableBytes
            if (free < total + 256L * 1024 * 1024) throw IOException(I18n.s(R.string.data_9c1de2, Format.bytes(total), Format.bytes(free)))
        }
        val part = File(modelsDir, folderName + ".import" + PART_SUFFIX)
        if (!activeParts.add(part.name)) throw IOException(I18n.s(R.string.data_8a5901, folderName))
        try {
            part.deleteRecursively()
            part.mkdirs()
            var copied = 0L
            var lastReport = 0L
            val buf = ByteArray(1 shl 20)
            for (e in entries) {
                val out = File(part, e.rel).apply { parentFile?.mkdirs() }
                val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
                (resolver.openInputStream(uri) ?: throw IOException(I18n.s(R.string.data_31f711, e.rel))).use { ins ->
                    out.outputStream().buffered(1 shl 20).use { os ->
                        var got = 0L // 3.3.4：本文件已复制字节数
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = ins.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            copied += n; got += n
                            if (total > 0 && copied - lastReport > 8L * 1024 * 1024) {
                                lastReport = copied
                                onProgress((copied.toDouble() / total).toFloat().coerceIn(0f, 1f))
                            }
                        }
                        // 3.3.4：已知大小时核对本文件字节数，不符就不改名（catch 里删整个临时文件夹）。
                        if (!ModelFiles.copyComplete(got, e.size)) throw IOException(I18n.s(R.string.mm245_incomplete, e.rel))
                    }
                }
            }
            if (!part.renameTo(target)) throw IOException(I18n.s(R.string.data_04dd9d))
            onProgress(1f)
        } catch (t: Throwable) {
            part.deleteRecursively()
            throw t
        } finally {
            activeParts.remove(part.name)
        }
        refresh()
        LocalModel(target.name, target.absolutePath, MnnModels.folderSize(target), folderFormat)
    }

    /** Exclusive writers. A failed multi-file claim must not release another transfer's files. */
    internal fun claimParts(names: Collection<String>): Boolean {
        val acquired = mutableListOf<String>()
        for (name in names) {
            if (!claimPart(name)) {
                acquired.forEach(::releasePart)
                return false
            }
            acquired += name
        }
        return true
    }

    internal fun claimPart(name: String): Boolean = activeParts.add(name)
    internal fun releasePart(name: String) { activeParts.remove(name) }

    /** `.part` names of a paused download (MnnHub 「暂停」): kept by [refresh] until it resumes or is cancelled. */
    private val heldParts: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    internal fun holdParts(names: Collection<String>) { heldParts.clear(); heldParts.addAll(names) }
    internal fun unholdParts() { heldParts.clear() }

    /** `.part` names that must not be deleted now (imports / downloads running, or paused). */
    fun protectedParts(): Set<String> = activeParts.toSet() + heldParts

    internal companion object {
        const val PART_SUFFIX = ".part"
        /** [com.iris.localai.util.io.ParallelDownload] 的块文件。 */
        val SEG_RE = Regex(".+\\.part\\.s\\d+$")
    }
}

/** MNN model folders (taobao-mnn layout). Pure helpers, unit-tested. */
object MnnModels {
    /** A folder is an MNN LLM when it has the runtime config and the graph. */
    fun isModelFileSet(names: Set<String>): Boolean = "config.json" in names && "llm.mnn" in names

    fun isModelDir(dir: File): Boolean = dir.isDirectory && isModelFileSet(dir.list().orEmpty().toSet())

    /** Repository files the runtime never reads. */
    fun shouldCopy(path: String): Boolean {
        val name = path.substringAfterLast('/')
        if (name.startsWith(".")) return false
        val lower = name.lowercase()
        return !(lower == "readme.md" || lower.endsWith(".md") || lower == "license" || lower.endsWith(".png") || lower.endsWith(".jpg"))
    }

    fun folderSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** "taobao-mnn/Qwen3-1.7B-MNN" or a full huggingface.co / hf-mirror URL → "taobao-mnn/Qwen3-1.7B-MNN". */
    fun parseRepoId(input: String): String? {
        var s = input.trim().removeSuffix("/")
        s = s.replace(RX_2, "")
        s = s.substringBefore("/tree/").substringBefore("/blob/").substringBefore("/resolve/")
        val parts = s.split('/').filter { it.isNotBlank() }
        if (parts.size == 1 && RX_3.matches(parts[0])) return "taobao-mnn/${parts[0]}"
        if (parts.size != 2) return null
        if (!parts.all { RX_3.matches(it) }) return null
        return "${parts[0]}/${parts[1]}"
    }
}

/** Pure helpers (unit-tested). */
/** 3.4.1：按文件头（前 4 字节 "GGUF"）认 GGUF，不靠文件名。Pure 部分可单测。 */
object GgufSniff {
    const val MIN_BYTES = 16L * 1024 * 1024

    fun isGguf(b: ByteArray, n: Int): Boolean =
        n >= 4 && b[0] == 'G'.code.toByte() && b[1] == 'G'.code.toByte() && b[2] == 'U'.code.toByte() && b[3] == 'F'.code.toByte()

    /** 加上 .gguf；已有的未知后缀（.bin / .model 等）保留在名字里。 */
    fun withExt(name: String): String = if (name.lowercase().endsWith(".gguf")) name else "$name.gguf"

    /** 名字本身认不出格式、又不是下载中的临时文件，才需要看文件头。 */
    fun needsSniff(name: String, size: Long): Boolean =
        ModelFormat.fromFileName(name) == null && size >= MIN_BYTES && !name.startsWith(".") &&
            !name.endsWith(ModelRepository.PART_SUFFIX) && ".part" !in name

    fun readFully(ins: java.io.InputStream, buf: ByteArray): Int {
        var got = 0
        while (got < buf.size) { val n = ins.read(buf, got, buf.size - got); if (n < 0) break; got += n }
        return got
    }

    fun sniff(f: File): Boolean = runCatching {
        val b = ByteArray(4); f.inputStream().use { isGguf(b, readFully(it, b)) }
    }.getOrDefault(false)

    /** 无后缀的 GGUF 文件改名补上 .gguf（目标已存在则不动）；返回改名后的文件。 */
    fun fixName(f: File): File {
        if (!f.isFile || !needsSniff(f.name, f.length()) || !sniff(f)) return f
        val to = File(f.parentFile, withExt(f.name))
        return if (!to.exists() && f.renameTo(to)) to else f
    }
}

object ModelFiles {
    /** 3.3.4：复制完整性判断：已知大小（>0）时复制字节数必须相等；大小未知（≤0）不核对。 */
    fun copyComplete(copied: Long, known: Long): Boolean = known <= 0 || copied == known

    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")
    private const val MAX_LEN = 180

    /**
     * Makes a picker display name safe as a file name. Long names are shortened in the middle
     * so the extension (which decides the engine) survives; hidden / empty names get a stem.
     */
    fun sanitizeFileName(name: String): String {
        var n = ILLEGAL.replace(name.substringAfterLast('/').trim(), "_").trimStart('.')
        if (n.isEmpty()) n = "model"
        if (n.length > MAX_LEN) {
            val dot = n.lastIndexOf('.')
            val ext = if (dot > 0 && n.length - dot <= 16) n.substring(dot) else ""
            n = n.substring(0, MAX_LEN - ext.length) + ext
        }
        return n
    }
}

/** part 2…N of a split GGUF (`-00002-of-00003.gguf`). */
fun isSplitTail(name: String): Boolean =
    GgufSearch.SPLIT.find(name)?.groupValues?.get(1)?.toIntOrNull()?.let { it > 1 } ?: false

/** Files that belong to model file [model]: its other split parts, and a projector saved as `<model>-mmproj…`. Pure. */
fun companionOf(model: String, other: String): Boolean {
    if (other == model) return false
    val m = GgufSearch.SPLIT.find(model)
    if (m != null) {
        val prefix = model.substring(0, m.range.first)
        if (GgufSearch.SPLIT.find(other)?.let { other.substring(0, it.range.first) == prefix && it.groupValues[2] == m.groupValues[2] } == true) return true
    }
    val stem = model.replace(GgufSearch.SPLIT, ".gguf").removeSuffix(".gguf")
    return other.startsWith("$stem-") && isProjectorFile(other)
}

/**
 * file name for a projector the user picked for [modelFile]. In a shared top-level folder
 * ([flat]: models imported before 2.3.5) it starts with the model's stem, so it pairs automatically
 * ([com.iris.localai.engine.llama.MmprojPairing.pick]), is deleted with the model ([companionOf]) and
 * never collides with another model's generic `mmproj-F16.gguf`. Always contains "mmproj". Pure.
 */
fun mmprojTargetName(modelFile: String, picked: String, flat: Boolean): String {
    val name = if (isProjectorFile(picked)) picked else "mmproj-$picked"
    if (!flat) return name
    val stem = modelFile.replace(GgufSearch.SPLIT, ".gguf").removeSuffix(".gguf").removeSuffix(".GGUF")
    if (name.startsWith("$stem-")) return name
    val joined = "$stem-$name"
    return if (joined.length <= 180) joined else "${stem.take(160)}-mmproj.gguf"
}

/** vision projector files (mmproj etc.) — attached to their parent model, never a model themselves. */
fun isProjectorFile(name: String): Boolean {
    val n = name.lowercase()
    return "mmproj" in n || "projector" in n
}

// 预编译的正则（原先在函数体内每次调用都编译）。
private val RX_2 = Regex("^https?://(www\\.)?(huggingface\\.co|hf-mirror\\.com)/", RegexOption.IGNORE_CASE)
private val RX_3 = Regex("[A-Za-z0-9._-]+")
