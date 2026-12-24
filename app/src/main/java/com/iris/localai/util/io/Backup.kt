package com.iris.localai.util.io

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.util.*
import com.iris.localai.util.diagnostics.*
import com.iris.localai.util.streaming.*
import com.iris.localai.util.thinking.*
import android.content.Context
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
        return dir.walkTopDown().onEnter { d -> d == dir || !d.name.startsWith(".") }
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
            top.walkTopDown().filter { it.isFile }.forEach { f -> entries += f.relativeTo(root).path.replace('\\', '/') to f }
        }
        // v3 布局下 skills / knowledge / characters 在 config/ 里（[IridisLayout.configRoot]）
        val cfg = workspace?.let { com.iris.localai.agent.workspace.IridisLayout.configRoot(it) }
        cfg?.let { File(it, "skills") }?.takeIf { it.isDirectory }?.let { skills ->
            skills.walkTopDown().filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }.forEach { f ->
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
    data class Info(val manifest: Manifest, val dataFiles: Int, val legacy: Boolean)

    /** Reads only the zip directory/manifest; throws [IllegalArgumentException] when it is not a usable backup. */
    fun inspect(input: InputStream): Info {
        var marked = false
        var manifest: Manifest? = null
        var n = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                when {
                    e.name == MARKER -> marked = true
                    e.name == MANIFEST -> manifest = parseManifest(zip.readBytes().toString(Charsets.UTF_8))
                    !e.isDirectory -> n++
                }
            }
        }
        val m = manifest
        if (m != null) return Info(m, n, legacy = false)
        if (!marked) throw IllegalArgumentException(I18n.s(R.string.util_584fd2))
        return Info(Manifest(formatVersion = 1, app = "IRIS LocalAI", files = n, includesApiKey = true), n, legacy = true)
    }

    /**
     * Restores a zip made by [export] (or by 1.12.0 – 2.0.0); only the listed paths are written.
     * Skills go into [workspace]`/skills` (merged, same-named files replaced) when given (2.1.1: Download/IRIDIS).
     * Returns the file count.
     */
    fun restore(root: File, input: InputStream, workspace: File? = null, memoryDir: File? = null): Int {
        val canon = root.canonicalPath
        var n = 0
        var marked = false
        val staged = ArrayList<Pair<File, File>>()
        val stage = File(root, "files/.restore").apply { deleteRecursively(); mkdirs() }
        val cfg = workspace?.let { com.iris.localai.agent.workspace.IridisLayout.configRoot(it) }
        val skillsRoot = cfg?.let { File(it, "skills") }
        // 4.0.0 Beta6（M8-a）：记忆写回当前记忆文件夹（没给就私有 files/memory）
        val memRoot = memoryDir ?: File(root, "files/memory")
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == MARKER) { marked = true; continue }
                    if (e.name == MANIFEST) { parseManifest(zip.readBytes().toString(Charsets.UTF_8)); marked = true; continue }
                    if (e.isDirectory) continue
                    // no "..", and the file must stay inside its own item folder.
                    if (e.name.split('/', '\\').any { it == ".." }) continue
                    if (e.name.startsWith(SKILLS_PREFIX)) {
                        val sr = skillsRoot ?: continue
                        val dest = File(sr, e.name.removePrefix(SKILLS_PREFIX))
                        if (!dest.canonicalPath.startsWith(sr.canonicalPath + File.separator)) continue
                        val tmp = File(stage, "$n")
                        tmp.outputStream().use { zip.copyTo(it) }
                        staged += tmp to dest; n++
                        continue
                    }
                    // 4.0.0 Beta6（M8-a）：config/memory/… → 记忆文件夹；config/knowledge|characters/… → config 根下（同名替换、其余保留）
                    val cfgDest: File? = when {
                        e.name.startsWith(MEMORY_PREFIX) -> File(memRoot, e.name.removePrefix(MEMORY_PREFIX)).takeIf { it.canonicalPath.startsWith(memRoot.canonicalPath + File.separator) }
                        e.name.startsWith(CONFIG_PREFIX) -> cfg?.let { c ->
                            val item = CONFIG_ITEMS.firstOrNull { e.name.startsWith("$CONFIG_PREFIX$it/") } ?: return@let null
                            val base = File(c, item)
                            File(base, e.name.removePrefix("$CONFIG_PREFIX$item/")).takeIf { it.canonicalPath.startsWith(base.canonicalPath + File.separator) }
                        }
                        else -> null
                    }
                    if (e.name.startsWith(CONFIG_PREFIX)) {
                        val dest = cfgDest ?: continue
                        val tmp = File(stage, "$n")
                        tmp.outputStream().use { zip.copyTo(it) }
                        staged += tmp to dest; n++
                        continue
                    }
                    if (ITEMS.none { e.name == it || e.name.startsWith("$it/") }) continue
                    val dest = File(root, e.name)
                    val inItem = ITEMS.any { item ->
                        val base = File(root, item).canonicalPath
                        dest.canonicalPath == base || dest.canonicalPath.startsWith(base + File.separator)
                    }
                    if (!inItem || !dest.canonicalPath.startsWith(canon + File.separator)) continue
                    val tmp = File(stage, "$n")
                    tmp.outputStream().use { zip.copyTo(it) }
                    staged += tmp to dest; n++
                }
            }
            if (!marked) throw IllegalArgumentException(I18n.s(R.string.util_584fd2))
            // Replace whole folders so deleted conversations do not come back half-merged.
            ITEMS.filter { item -> staged.any { (_, d) -> d.path.startsWith(File(root, item).path) } }
                .map { File(root, it) }.filter { it.isDirectory }.forEach { it.deleteRecursively() }
            staged.forEach { (tmp, dest) -> dest.parentFile?.mkdirs(); tmp.copyTo(dest, overwrite = true) }
            File(root, "databases/iris_history.db-wal").delete(); File(root, "databases/iris_history.db-shm").delete()
        } finally { stage.deleteRecursively() }
        return n
    }

    /** Restarts the app (after a restore). */
    fun restart(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (i != null) ctx.startActivity(i)
        android.os.Process.killProcess(android.os.Process.myPid())
    }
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
