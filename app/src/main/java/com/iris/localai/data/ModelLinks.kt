package com.iris.localai.data

import java.io.File

/**
 * 3.3.2「直接使用原文件」：开了全部文件访问时，手机存储里（如 Download）的单个 GGUF 不再复制一份到
 * 模型文件夹，而是记下它的路径直接加载。移除时只从列表去掉，**绝不删原文件**。
 * 纯 java.io（V340Test 覆盖）；ModelRepository 负责 SharedPreferences 与系统选择器的 Uri。
 */
object ModelLinks {
    const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"
    const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"

    /**
     * 系统文件选择器的文档 id → 真实路径（拿不准返回 null，就照旧复制）。
     * 外部存储：`primary:Download/a.gguf` → `<primaryRoot>/Download/a.gguf`；
     * 下载提供者：`raw:/storage/emulated/0/Download/a.gguf` → 原样。其他（msf:123、SD 卡卷）不处理。
     */
    fun pathFromDocId(authority: String?, docId: String?, primaryRoot: String = "/storage/emulated/0"): String? {
        if (authority == null || docId.isNullOrBlank()) return null
        return when (authority) {
            EXTERNAL_AUTHORITY -> {
                val vol = docId.substringBefore(':', "")
                val rel = docId.substringAfter(':', "")
                if (vol == "primary" && rel.isNotBlank() && ".." !in rel.split('/')) "$primaryRoot/${rel.trimStart('/')}" else null
            }
            DOWNLOADS_AUTHORITY -> docId.removePrefix("raw:").takeIf { docId.startsWith("raw:") && it.startsWith("/") && "/../" !in it }
            else -> null
        }
    }

    /**
     * 能直接用：单个 GGUF（不是分片的后几片、不是视觉投影），文件可读，且不在模型文件夹里（那里本来就会列出）。
     */
    fun canLink(file: File, modelDirs: List<File>): Boolean {
        val n = file.name
        if (!GgufFolder.isGguf(n) || isSplitTail(n) || isProjectorFile(n)) return false
        if (!GgufFolder.isReadyOnDisk(file)) return false
        val p = runCatching { file.canonicalFile.toPath() }.getOrNull() ?: return false
        return modelDirs.none { d -> runCatching { p.startsWith(d.canonicalFile.toPath()) }.getOrDefault(true) }
    }

    /** 3.4.2：文件夹里（两层内）能直接用的 GGUF 主文件。 */
    fun folderGgufs(dir: File, modelDirs: List<File>): List<File> =
        if (!dir.isDirectory) emptyList() else dir.walkTopDown().maxDepth(2).filter { it.isFile && canLink(it, modelDirs) }.sortedBy { it.name.lowercase() }.toList()

    fun encode(paths: Collection<String>): String = paths.filter { it.startsWith("/") && '\n' !in it }.distinct().joinToString("\n")
    fun decode(s: String?): List<String> = s.orEmpty().split('\n').map { it.trim() }.filter { it.startsWith("/") }.distinct()

    /**
     * 3.4.5（I-021）：「直接使用」的路径另存一份到 下载/IRIDIS/[BACKUP_NAME]（重装不会删），
     * 新安装 SharedPreferences 里还没有记录（[prefsValue] 为 null）时，从备份读回。已有记录（包括清空后的 ""）不覆盖。
     */
    const val BACKUP_NAME = ".model-links"
    fun restore(prefsValue: String?, backup: String?): String? = if (prefsValue != null) prefsValue else backup?.let { encode(decode(it)) }

    /** GGUF 文件头 "GGUF"。 */
    fun isGgufHeader(head: ByteArray, n: Int = head.size): Boolean =
        n >= 4 && head[0] == 'G'.code.toByte() && head[1] == 'G'.code.toByte() && head[2] == 'U'.code.toByte() && head[3] == 'F'.code.toByte()
}

/**
 * 3.4.4（I-007）：重装后模型不显示。旧安装放在 下载/IRIDIS/models 的文件，新安装在没有「全部文件访问」时看不到
 * （Android 11+ 分区存储只让 App 看到自己建的文件；「直接使用」的路径记在 SharedPreferences，allowBackup=false 重装丢失）。
 * 模型页据此显示授权提示卡片。纯函数（V3040401Test）。
 */
object LostModelsHint {
    /**
     * [sdk] < 30 没有「全部文件访问」这一项；已授权不提示；共享模型目录不存在不提示；
     * 目录在、但一个模型都没从那里列出来（列不出或只看到空文件夹）→ 提示。
     */
    fun show(sdk: Int, allFilesAccess: Boolean, sharedDirExists: Boolean, modelsFromShared: Int): Boolean =
        sdk >= 30 && !allFilesAccess && sharedDirExists && modelsFromShared == 0

    private const val PREFS = "iris_lost_hint"
    private const val KEY = "shared_preexisted"

    /** 本次安装第一次启动时只记一次（升级用户此时目录多半已在 → true，提示照旧）。 */
    fun recordFirstLaunch(ctx: android.content.Context) {
        runCatching {
            val p = ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            if (p.contains(KEY)) return
            @Suppress("DEPRECATION")
            val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            p.edit().putBoolean(KEY, ModelDirs.sharedDir(dl).isDirectory).apply()
        }
    }

    /** 没记过（读不到）按 true，保持原来的提示。 */
    fun preexisted(ctx: android.content.Context): Boolean =
        runCatching { ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY, true) }.getOrDefault(true)

    /** [paths] 里位于 [sharedDir] 下的个数。 */
    fun countUnder(sharedDir: File?, paths: List<String>): Int {
        val base = sharedDir?.let(ModelDirs::norm) ?: return 0
        return paths.count { ModelDirs.norm(File(it)).startsWith("$base/") }
    }
}
