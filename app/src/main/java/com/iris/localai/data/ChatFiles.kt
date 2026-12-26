package com.iris.localai.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 3.7.0 聊天文件管理：一个对话里发过的附件和生成的文件集中列出来。纯函数（V3070001Test）。
 *
 * 只读现有存储、不改数据格式：
 * - 发送的：每条消息（含旧版本、旧版本后面的分支）的 [ChatMessage.attachments]（文件在 filesDir/attachments）。
 * - 生成的：智能体步骤里画出来的图（[com.iris.localai.agent.core.AgentStep.images]，工作区相对路径）、
 *   写过 / 改过 / 挪过去的工作区文件（write_file / edit_file / move_file 的目标路径）、回复里 Markdown 引用的本地图片。
 * 同一路径只列一次（取最早那次）。路径能不能在手机上找到、多大，由界面层去解析（工作区 / 私有目录 / 附件目录）。
 */
object ChatFiles {
    enum class Group { IMAGE, MEDIA, DOC, WORKSPACE }
    enum class Origin { SENT, GENERATED }

    data class Ref(
        val name: String,
        /** 附件是绝对路径；智能体产物是工作区相对路径（或模型写的绝对路径）。 */
        val path: String,
        val group: Group,
        val origin: Origin,
        val messageId: String,
        val createdAt: Long,
        val kind: AttachmentKind? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif", "avif")
    private val DOC_EXT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "epub", "txt", "md", "csv", "rtf")
    /** 智能体会写的工具及其目标路径参数。 */
    private val WRITE_TOOLS = mapOf(
        "write_file" to listOf("path", "file", "file_path", "filename"),
        "edit_file" to listOf("path", "file", "file_path", "filename"),
        "move_file" to listOf("to", "dest", "destination", "target"),
        // 3.7.1 新名字
        "write" to listOf("path", "file", "file_path", "filename"),
        "edit" to listOf("path", "file", "file_path", "filename"),
        "tidy" to listOf("to", "dest", "destination", "target", "new_path", "new_name"),
    )
    private val MD_IMAGE = Regex("""!\[[^\]]*]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)""")

    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    fun nameOf(path: String) = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

    /** 发送的附件按种类分组。 */
    fun groupOf(kind: AttachmentKind, name: String): Group = when (kind) {
        AttachmentKind.IMAGE -> Group.IMAGE
        AttachmentKind.AUDIO, AttachmentKind.VIDEO -> Group.MEDIA
        else -> if (ext(name) in IMAGE_EXT) Group.IMAGE else Group.DOC
    }

    /** 智能体产物：图片归图片，音视频归音视频，其余都算工作区文件。 */
    fun generatedGroup(name: String): Group {
        val e = ext(name)
        return when {
            e in IMAGE_EXT -> Group.IMAGE
            e in com.iris.localai.util.io.Attachments.AUDIO_EXT || e in com.iris.localai.util.io.Attachments.VIDEO_EXT -> Group.MEDIA
            else -> Group.WORKSPACE
        }
    }

    /** 本地引用（不是 https / data / content 等网络或内联地址）。 */
    fun isLocalRef(url: String): Boolean {
        val u = url.trim().lowercase()
        if (u.isEmpty() || u.startsWith("#")) return false
        if (u.startsWith("file://")) return true
        return !Regex("^[a-z][a-z0-9+.-]*:").containsMatchIn(u)
    }

    /** 工具参数（JSON）里的目标路径。 */
    fun writtenPath(tool: String, args: String): String? {
        val keys = WRITE_TOOLS[tool] ?: return null
        val o = runCatching { json.parseToJsonElement(args) as? JsonObject }.getOrNull() ?: return null
        return keys.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "." && it != "/" } }
    }

    /** 对话里所有消息（当前分支 + 旧版本里存着的分支），深度有限防坏数据。 */
    fun allMessages(list: List<ChatMessage>, depth: Int = 0): List<ChatMessage> = buildList {
        for (m in list) {
            add(m)
            if (depth < 4) for (v in m.versions) addAll(allMessages(v.tail, depth + 1))
        }
    }

    fun collect(conv: Conversation): List<Ref> {
        val out = LinkedHashMap<String, Ref>()
        fun put(r: Ref) { if (r.path.isNotBlank() && r.path !in out) out[r.path] = r }
        for (m in allMessages(conv.messages)) {
            val atts = m.attachments + m.versions.flatMap { it.attachments }
            for (a in atts) put(Ref(a.name, a.path, groupOf(a.kind, a.name), Origin.SENT, m.id, m.createdAt, a.kind))
            val steps = m.agentSteps + m.versions.flatMap { it.agentSteps }
            for (s in steps) {
                for (img in s.images) put(Ref(nameOf(img), img, Group.IMAGE, Origin.GENERATED, m.id, m.createdAt))
                for (fp in s.files) put(Ref(nameOf(fp), fp, generatedGroup(fp), Origin.GENERATED, m.id, m.createdAt))
                writtenPath(s.tool, s.args)?.let { p -> put(Ref(nameOf(p), p, generatedGroup(p), Origin.GENERATED, m.id, m.createdAt)) }
            }
            if (m.role == Role.ASSISTANT) for (mt in MD_IMAGE.findAll(m.content)) {
                val url = mt.groupValues[1]
                if (!isLocalRef(url)) continue
                val p = if (url.lowercase().startsWith("file://")) runCatching { java.net.URI(url).path }.getOrNull() ?: continue else url
                put(Ref(nameOf(p), p, Group.IMAGE, Origin.GENERATED, m.id, m.createdAt))
            }
        }
        return out.values.toList()
    }

    /** 按分组（图片、音视频、文档、工作区）排，组内按时间先后。 */
    fun grouped(refs: List<Ref>): List<Pair<Group, List<Ref>>> =
        Group.entries.mapNotNull { g -> refs.filter { it.group == g }.sortedBy { it.createdAt }.takeIf { it.isNotEmpty() }?.let { g to it } }

    /** 文本类，App 里直接预览前一段。 */
    fun textPreviewable(name: String): Boolean = ext(name) in setOf("txt", "md", "markdown", "csv", "json", "log", "xml", "yaml", "yml", "html", "htm", "py", "kt", "js", "ts", "java", "c", "cpp", "h", "sh", "srt")

    fun isImage(name: String) = ext(name) in IMAGE_EXT

    /**
     * 4000044：文件卡点一下做什么。网页（html / htm）在 App 内全屏运行（同工坊小游戏的沙箱）；
     * 图片和文本照旧预览；其余交给别的应用打开。纯函数，单测 V4000044Test。
     */
    enum class Tap { RUN, PREVIEW, EXTERNAL }

    private val RUN_EXT = setOf("html", "htm")

    fun runsInApp(name: String): Boolean = ext(name) in RUN_EXT

    fun tapAction(name: String): Tap = when {
        runsInApp(name) -> Tap.RUN
        isImage(name) || textPreviewable(name) -> Tap.PREVIEW
        else -> Tap.EXTERNAL
    }

    /** 能直接运行的网页最大字节数（再大就提示，不硬塞进 WebView 白屏）。 */
    const val RUN_MAX_BYTES: Long = 5L * 1024 * 1024

    enum class RunCheck { OK, EMPTY, TOO_BIG }

    fun runCheck(size: Long): RunCheck = when {
        size <= 0L -> RunCheck.EMPTY
        size > RUN_MAX_BYTES -> RunCheck.TOO_BIG
        else -> RunCheck.OK
    }

    /** 4000043：文件卡左侧图标按类型（网页用地球，不再和「存进小游戏」的手柄重复）。纯函数，单测 V4000043Test。 */
    enum class Kind { WEB, IMAGE, AUDIO, VIDEO, CODE, ARCHIVE, TEXT, OTHER }

    private val AUDIO_EXT = setOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "amr")
    private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp")
    private val CODE_EXT = setOf("py", "kt", "kts", "js", "mjs", "ts", "java", "c", "cpp", "cc", "h", "hpp", "sh", "css", "json", "xml", "yaml", "yml", "go", "rs", "swift", "sql")
    private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")

    fun kindOf(name: String): Kind = when (ext(name)) {
        "html", "htm", "xhtml", "svg" -> Kind.WEB
        in IMAGE_EXT -> Kind.IMAGE
        in AUDIO_EXT -> Kind.AUDIO
        in VIDEO_EXT -> Kind.VIDEO
        in CODE_EXT -> Kind.CODE
        in ARCHIVE_EXT -> Kind.ARCHIVE
        in DOC_EXT, "log", "srt" -> Kind.TEXT
        else -> Kind.OTHER
    }
}
