package com.iris.localai.util.io

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.util.*
import com.iris.localai.util.diagnostics.*
import com.iris.localai.util.streaming.*
import com.iris.localai.util.thinking.*
import android.content.Context
import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.workspace.IridisLayout
import com.iris.localai.agent.workspace.WorkspaceLocation
import com.iris.localai.agent.workspace.WorkspaceResolver
import java.io.IOException
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * backup: conversations, memory, history index, per-model configs and settings in one zip
 * (no models, voice packs, or attachments — those are large and re-downloadable).
 * Restore writes the same paths back; the app then restarts so every repository re-reads them.
 *
 * (IRIDIS, applicationId com.iridis): the new package cannot read the old one's private data,
 * so this zip is the way across. It now carries a [MANIFEST] (format + version, checked on import),
 * the workspace skills (`workspace/skills/…`) and, unless asked for, no API key. The old
 * [MARKER] is still written, and zips from 1.12.0 – 2.0.0 (marker only) still import.
 */
object Backup {
    const val MARKER = "iris-backup.txt"
    const val MANIFEST = "manifest.json"
    const val FORMAT = "iridis-backup"
    /** 1 = 1.12.0 – 2.0.0 (marker only); 2 = 2.1.0 (manifest, skills, API key optional). */
    const val FORMAT_VERSION = 2
    /**
     * Zip prefix of the user skills (restored into the current skills folder). The name is kept for
     * compatibility with 2.1.0 zips; since 2.1.1 the skills live in Download/IRIDIS/skills, not the workspace.
     */
    const val SKILLS_PREFIX = "workspace/skills/"
    /** Paths relative to the app's data dir (filesDir's parent). */
    val ITEMS = listOf(
        "files/conversations", "files/memory", "files/model_configs.json",
        "shared_prefs/iris_settings_v2.xml", "shared_prefs/iris_agent.xml",
        "shared_prefs/iris_plans.xml",
        "databases/iris_history.db",
    )
    const val SETTINGS_PREFS = "shared_prefs/iris_settings_v2.xml"
    /**
     * 4.0.0 Beta6（M8-a）：以前整包备份漏了 config/ 里的用户数据——知识库文件、角色卡、
     * 第三版布局下搬到 下载/IRIDIS/config/memory 的记忆，且 v3 下技能在 config/skills（以前按旧路径找不到）。
     * zip 里放在 config/<名字>/…；隐藏项（如知识库回收站 .trash）不带。旧版 App 读这种 zip 时会忽略这些条目。
     */
    const val CONFIG_PREFIX = "config/"
    val CONFIG_ITEMS = listOf(com.iris.localai.agent.workspace.StorageLayout.KNOWLEDGE, com.iris.localai.agent.workspace.StorageLayout.CHARACTERS)
    const val MEMORY_PREFIX = "config/memory/"

    /** 一个文件夹里要备份的文件（跳过符号链接与以 . 开头的隐藏项）。Pure java.io. */
    fun userFiles(dir: File): List<File> {
        if (!dir.isDirectory) return emptyList()
        val base = dir.canonicalFile
        return dir.walkTopDown().onFail { _, error -> throw error }
            .onEnter { d -> (d == dir || !d.name.startsWith(".")) && !Files.isSymbolicLink(d.toPath()) }
            .filter { it.isFile && !it.name.startsWith(".") && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .filter { it.canonicalPath.startsWith(base.path + File.separator) }
            .toList()
    }

    @kotlinx.serialization.Serializable
    data class Manifest(
        val format: String = FORMAT,
        val formatVersion: Int = FORMAT_VERSION,
        val app: String = "IRIDIS",
        val appVersion: String = "",
        val createdAt: Long = 0,
        val includesApiKey: Boolean = false,
        val files: Int = 0,
        val items: List<String> = emptyList(),
    )

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun manifestJson(m: Manifest): String = json.encodeToString(Manifest.serializer(), m)

    /** Parses and validates a manifest; throws [IllegalArgumentException] with a Chinese message. */
    fun parseManifest(text: String): Manifest {
        val m = runCatching { json.decodeFromString(Manifest.serializer(), text) }
            .getOrElse { throw IllegalArgumentException(I18n.s(R.string.util_10f88b)) }
        if (m.format != FORMAT) throw IllegalArgumentException(I18n.s(R.string.util_4cb4dd))
        if (m.formatVersion < 1) throw IllegalArgumentException(I18n.s(R.string.util_bfb93b))
        if (m.formatVersion > FORMAT_VERSION) throw IllegalArgumentException(I18n.s(R.string.util_c7042d, m.formatVersion))
        return m
    }

    /**
     * Drops the local API server key from the settings prefs XML (SharedPreferences stores the
     * settings JSON as an XML-escaped string). Pure, unit-tested.
     */
    fun stripApiKey(prefsXml: String): String =
        prefsXml.replace(Regex("(&quot;apiKey&quot;\\s*:\\s*&quot;).*?(&quot;)"), "$1$2")
            .replace(Regex("(\"apiKey\"\\s*:\\s*\")[^\"]*(\")"), "$1$2")

    fun dataDir(ctx: Context): File = ctx.filesDir.parentFile ?: ctx.filesDir

    /**
     * Writes the zip; returns how many data files went in (marker and manifest not counted).
     * [workspace] = the folder whose `skills` subfolder is included when present (2.1.1: the app's resource
     * root Download/IRIDIS, not the agent sandbox).
     */
    fun export(
        root: File, out: OutputStream, version: String,
        workspace: File? = null, includeApiKey: Boolean = false, now: Long = System.currentTimeMillis(),
        /** 4.0.0 Beta6（M8-a）：记忆实际所在的文件夹；不在 files/memory（已搬到 config/memory）时单独带上。 */
        memoryDir: File? = null,
    ): Int {
        val entries = ArrayList<Pair<String, File>>()
        ITEMS.map { File(root, it) }.filter { it.exists() }.forEach { top ->
            top.walkTopDown().onFail { _, error -> throw error }
                .onEnter { !Files.isSymbolicLink(it.toPath()) }
                .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                .forEach { f -> entries += f.relativeTo(root).invariantSeparatorsPath to f }
        }
        // v3 布局下 skills / knowledge / characters 在 config/ 里（[IridisLayout.configRoot]）
        val cfg = workspace?.let { com.iris.localai.agent.workspace.IridisLayout.configRoot(it) }
        cfg?.let { File(it, "skills") }?.takeIf { it.isDirectory }?.let { skills ->
            skills.walkTopDown().onFail { _, error -> throw error }
                .onEnter { !Files.isSymbolicLink(it.toPath()) }
                .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.forEach { f ->
                entries += SKILLS_PREFIX + f.relativeTo(skills).path.replace('\\', '/') to f
            }
        }
        if (cfg != null) for (item in CONFIG_ITEMS) {
            val dir = File(cfg, item)
            userFiles(dir).forEach { f -> entries += CONFIG_PREFIX + item + "/" + f.relativeTo(dir).path.replace('\\', '/') to f }
        }
        if (memoryDir != null && sharedMemory(root, memoryDir)) {
            userFiles(memoryDir).forEach { f -> entries += MEMORY_PREFIX + f.relativeTo(memoryDir).path.replace('\\', '/') to f }
        }
        val prefixes = (listOf(SKILLS_PREFIX) + CONFIG_ITEMS.map { "$CONFIG_PREFIX$it/" } + MEMORY_PREFIX)
            .filter { p -> entries.any { e -> e.first.startsWith(p) } }
        val manifest = Manifest(appVersion = version, createdAt = now, includesApiKey = includeApiKey, files = entries.size,
            items = ITEMS.filter { File(root, it).exists() } + prefixes)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MARKER)); zip.write("IRIDIS backup\nversion=$version\nformat=$FORMAT_VERSION\n".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(manifestJson(manifest).toByteArray()); zip.closeEntry()
            entries.forEach { (name, f) ->
                zip.putNextEntry(ZipEntry(name))
                if (name == SETTINGS_PREFS && !includeApiKey) zip.write(stripApiKey(f.readText()).toByteArray())
                else f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return entries.size
    }

    /** [memoryDir] 不是私有的 files/memory（第三版布局下搬到了 config/memory）。 */
    fun sharedMemory(root: File, memoryDir: File): Boolean =
        runCatching { memoryDir.canonicalPath != File(root, "files/memory").canonicalPath }.getOrDefault(false)

    /** What a backup holds, for the confirm dialog. Legacy (1.12.0 – 2.0.0) zips get formatVersion 1. */
    data class Info(val manifest: Manifest, val dataFiles: Int, val legacy: Boolean, val warnMissingResources: Boolean)

    /** Reads only the zip directory/manifest; throws [IllegalArgumentException] when it is not a usable backup. */
    fun inspect(input: InputStream): Info {
        var marked = false
        var manifest: Manifest? = null
        // A 3.7.x manifest may list an empty files/memory directory after migration.
        // Inspect the ZIP entries themselves before promising the user those resources.
        var hasSkill = false
        var hasMemory = false
        var n = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                when {
                    e.name == MARKER -> marked = true
                    e.name == MANIFEST -> manifest = parseManifest(zip.readBytes().toString(Charsets.UTF_8))
                    !e.isDirectory -> {
                        n++
                        if (e.name.startsWith(SKILLS_PREFIX) && e.name.endsWith("/SKILL.md", ignoreCase = true)) hasSkill = true
                        if (e.name == LEGACY_MEMORY_PREFIX + IridisLayout.MEMORY_FILE ||
                            e.name == MEMORY_PREFIX + IridisLayout.MEMORY_FILE) hasMemory = true
                    }
                }
            }
        }
        val m = manifest
        if (m != null) {
            require(m.files == n) { I18n.s(R.string.util_10f88b) }
            return Info(m, n, legacy = false,
                warnMissingResources = m.appVersion.startsWith("3.7.") && (!hasSkill || !hasMemory))
        }
        if (!marked) throw IllegalArgumentException(I18n.s(R.string.util_584fd2))
        return Info(Manifest(formatVersion = 1, app = "IRIS LocalAI", files = n, includesApiKey = true),
            n, legacy = true, warnMissingResources = true)
    }

    /**
     * Restores a zip made by [export] (or by 1.12.0 – 2.0.0); only the listed paths are written.
     * Skills go into [workspace]`/skills` (merged, same-named files replaced) when given (2.1.1: Download/IRIDIS).
     * Returns the file count.
     */
    fun restore(
        root: File, input: InputStream, workspace: File? = null, memoryDir: File? = null,
        downloads: File? = null,
    ): Int {
        val result = restoreChecked(root, input, workspace, memoryDir, downloads)
        if (result.failed != 0) throw IOException("Backup restore failed")
        return result.files
    }

    /** files counts planned files, touched includes changes subsequently rolled back. */
    data class Restored(val files: Int, val failed: Int, val touched: Boolean, val recoveryRequired: Boolean = false)
    enum class After { RESTART, WARN_THEN_RESTART, FAILED, RECOVERY_REQUIRED }
    fun after(r: Restored): After = when {
        r.recoveryRequired -> After.RECOVERY_REQUIRED
        r.failed == 0 -> After.RESTART
        r.touched -> After.WARN_THEN_RESTART
        else -> After.FAILED
    }

    private const val AGENT_PREFS = "shared_prefs/iris_agent.xml"
    private const val HISTORY = "databases/iris_history.db"

    /** Parse only the location. Never use a path or URI supplied in the archive as a destination. */
    private fun preference(file: File): WorkspaceLocation {
        val xml = file.readText()
        require(!xml.contains("<!DOCTYPE", ignoreCase = true))
        val factory = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }
        val document = factory.newDocumentBuilder().apply {
            setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External reference") }
        }.parse(org.xml.sax.InputSource(xml.reader()))
        require(document.documentElement.tagName == "map")
        val strings = document.getElementsByTagName("string")
        val entry = (0 until strings.length).map { strings.item(it) }
            .lastOrNull { it.attributes.getNamedItem("name")?.nodeValue == "agent" }
            ?: return AgentSettings().workspaceLocation
        val settings = json.decodeFromString(AgentSettings.serializer(), entry.textContent)
        require(WorkspaceLocation.entries.any { it.name.equals(settings.workspace.trim(), true) })
        return settings.workspaceLocation
    }

    @Synchronized
    fun recover(root: File): Boolean {
        val tx = RestoreTransaction(root)
        return runCatching {
            tx.exclusive {
                if (!tx.recover()) return@exclusive false
                // A killed installer can leave a complete, sensitive plaintext staging tree.
                Trees.deleteNoFollow(File(root, "files/.restore").toPath())
                true
            }
        }.getOrDefault(false)
    }

    @Synchronized
    fun restoreChecked(
        root: File, input: InputStream, workspace: File? = null, memoryDir: File? = null,
        downloads: File? = null,
    ): Restored {
        val tx = RestoreTransaction(root)
        return tx.exclusive {
            if (!tx.recover()) return@exclusive Restored(0, 1, false, recoveryRequired = true)
            val stage = File(root, "files/.restore")
            Trees.deleteNoFollow(stage.toPath())
            check(stage.mkdir())
            try {
                val entries = linkedMapOf<String, File>()
                var marked = false
                var manifest: Manifest? = null
                var total = 0
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        if (e.isDirectory) continue
                        val name = e.name
                        if (name == MARKER) { marked = true; continue }
                        if (name == MANIFEST) {
                            manifest = parseManifest(zip.readBytes().decodeToString())
                            marked = true
                            continue
                        }
                        total++
                        if ('\\' in name || name.split('/').any { it == ".." || it == "." || it.isBlank() || ':' in it }) continue
                        if (name !in ITEMS && !name.startsWith("files/conversations/") &&
                            !name.startsWith(LEGACY_MEMORY_PREFIX) && !name.startsWith(MEMORY_PREFIX) &&
                            !name.startsWith(SKILLS_PREFIX) && CONFIG_ITEMS.none { name.startsWith("$CONFIG_PREFIX$it/") }) continue
                        require(name !in entries && name != "files/conversations" && name != "files/memory")
                        val tmp = File(stage, entries.size.toString())
                        tmp.outputStream().use { zip.copyTo(it) }
                        entries[name] = tmp
                    }
                }
                require(marked) { I18n.s(R.string.util_584fd2) }
                manifest?.let { require(it.files == total) { I18n.s(R.string.util_10f88b) } }

                val privateRoot = File(root, "files/workspace")
                val privateApp = WorkspaceResolver.privateAppRoot(privateRoot)
                val privateMemory = File(root, "files/memory")
                val loc = entries[AGENT_PREFS]?.let(::preference)
                val target = when (loc) {
                    null -> workspace
                    WorkspaceLocation.PRIVATE -> privateApp
                    else -> {
                        val dl = downloads ?: workspace?.takeIf { it.canonicalFile != privateApp.canonicalFile }?.parentFile
                        val choice = WorkspaceResolver.resolve(WorkspaceLocation.DOWNLOADS, dl, WorkspaceResolver.MOUNTED, privateRoot)
                        // Never silently place shared resources into a transient fallback.
                        if (choice.location != WorkspaceLocation.DOWNLOADS) return@exclusive Restored(entries.size, 1, false)
                        choice.appRoot
                    }
                }
                val cfg = target?.let(IridisLayout::configRoot)
                val mem = if (loc == null) memoryDir ?: privateMemory else
                    IridisLayout.memoryDir(target, loc != WorkspaceLocation.PRIVATE, privateMemory)
                val sources = linkedMapOf<File, File?>()
                val folders = linkedMapOf<File, File>()
                var count = 0
                fun checked(base: File, relative: String): File {
                    val dst = File(base, relative)
                    require(dst.canonicalFile == File(base.canonicalFile, relative).absoluteFile)
                    require(generateSequence(dst) { it.parentFile }.takeWhile { it != base.parentFile }
                        .none { Files.isSymbolicLink(it.toPath()) })
                    return dst
                }
                for ((name, tmp) in entries) {
                    val memory = name.startsWith(MEMORY_PREFIX) || name.startsWith(LEGACY_MEMORY_PREFIX)
                    val relative = if (name.startsWith(LEGACY_MEMORY_PREFIX)) name.removePrefix(LEGACY_MEMORY_PREFIX) else name.removePrefix(MEMORY_PREFIX)
                    if (name.startsWith(LEGACY_MEMORY_PREFIX) && MEMORY_PREFIX + relative in entries) continue
                    val dst = when {
                        name.startsWith(SKILLS_PREFIX) -> checked(requireNotNull(cfg), "skills/" + name.removePrefix(SKILLS_PREFIX))
                        memory -> checked(mem, relative)
                        name.startsWith(CONFIG_PREFIX) -> checked(requireNotNull(cfg), name.removePrefix(CONFIG_PREFIX))
                        else -> checked(root, name)
                    }
                    val folder = when {
                        name.startsWith("files/conversations/") -> File(root, "files/conversations")
                        memory && mem.canonicalFile == privateMemory.canonicalFile -> mem
                        else -> null
                    }
                    if (folder != null) {
                        val replacement = folders.getOrPut(folder) {
                            File(stage, "folder-" + folders.size).also { check(it.mkdir()); sources[folder] = it }
                        }
                        val staged = File(replacement, dst.relativeTo(folder).path)
                        staged.parentFile!!.mkdirs()
                        check(!staged.exists() && tmp.renameTo(staged))
                    } else {
                        require(dst !in sources)
                        sources[dst] = tmp
                    }
                    count++
                }
                // Unrelated databases and their sidecars must survive a settings-only import.
                if (HISTORY in entries || File(root, "files/conversations") in folders) {
                    for (suffix in listOf("", "-wal", "-shm", "-journal")) {
                        val db = checked(root, HISTORY + suffix)
                        if (db.exists() && db !in sources) sources[db] = null
                    }
                }
                for (name in entries.keys.filter { it.startsWith("shared_prefs/") }) {
                    val stale = checked(root, "$name.bak")
                    if (stale.exists()) sources[stale] = null
                }
                tx.apply(sources.map { (dst, src) -> RestoreTransaction.Operation(dst, src) }, count)
            } finally { Trees.deleteNoFollow(stage.toPath()) }
        }
    }

    /** 旧版（3.7.x / 私有模式）备份里的记忆条目前缀。 */
    const val LEGACY_MEMORY_PREFIX = "files/memory/"

    /** files/memory/… 在 [memRoot] 下的目标；越界（含 ..、符号链接跳出）返回 null。Pure java.io. */
    fun legacyMemoryDest(memRoot: File, name: String): File? {
        if (!name.startsWith(LEGACY_MEMORY_PREFIX) || name.split('/', '\\').any { it == ".." }) return null
        val rel = name.removePrefix(LEGACY_MEMORY_PREFIX).ifEmpty { return null }
        return File(memRoot, rel).takeIf { it.canonicalPath.startsWith(memRoot.canonicalPath + File.separator) }
    }

    /** Never truncate the old file when a copy fails. */
    fun copyOne(tmp: File, dest: File): Boolean = runCatching {
        dest.parentFile?.mkdirs()
        val next = File.createTempFile(".restore-", ".tmp", dest.parentFile)
        try {
            tmp.inputStream().use { input -> next.outputStream().use { input.copyTo(it); it.fd.sync() } }
            check(next.length() == tmp.length())
            Files.move(next.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            true
        } finally { next.delete() }
    }.getOrDefault(false)

}

/** the app's own log lines (IrisLoad, IrisGen, IrisAgent …) for bug reports, no adb needed. */
object LogExport {
    fun collect(maxLines: Int = 20_000): String {
        val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", maxLines.toString(), "--pid=" + android.os.Process.myPid()).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        val header = "IRIDIS ${com.iris.localai.BuildConfig.VERSION_NAME} (${com.iris.localai.BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n\n"
        return header + text
    }
}
