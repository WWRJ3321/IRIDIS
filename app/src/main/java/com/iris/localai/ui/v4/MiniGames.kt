package com.iris.localai.ui.v4

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * 4.0.0 Beta4 工坊 › 小游戏：一句话让已加载的对话模型写一个单文件 HTML 小游戏，在沙箱 WebView 里全屏玩。
 * 纯逻辑（提示词、HTML 提取、完整性检查、存储命名、元数据）放这里，单测 V4000019Test。
 */
object MiniGames {
    /** 生成的游戏放 filesDir/games/：<id>.html + <id>.json（标题、描述、创建时间）。 */
    const val DIR = "games"
    /** 内置示例：assets/games/ 下手写的三个，不需要模型。 */
    const val ASSET_DIR = "games"
    val SAMPLES = listOf("2048.html", "snake.html", "jump.html")

    /** 小模型提示：参数量 < 4B 或文件 < 2.5 GB（没有参数量信息时按文件大小）。 */
    const val SMALL_PARAMS_B = 4.0
    const val SMALL_BYTES = 2_500_000_000L

    /** 生成上限：至少给这么多 token（游戏代码比普通回复长）。 */
    const val MIN_NEW_TOKENS = 4096
    /** 提示词里带回去的旧代码上限（字符），太长就截掉尾部，免得撑爆上下文。 */
    const val MAX_FEEDBACK_CHARS = 24_000

    const val SYSTEM = "你是 IRIS 的网页小应用作者，为安卓手机写能直接用的 HTML5 小应用（工具或小游戏，按用户要求）。\n" +
        "# 规则\n" +
        "- 只写一个完整的 HTML 文件：<!DOCTYPE html> 开头、</html> 结尾，CSS 写在 <style>，JS 写在 <script>。\n" +
        "- 不用任何外部资源：不引用 CDN、图片、字体、音频文件，不联网（fetch / XHR / WebSocket 都会被拦截）；图形用 Canvas 或 CSS 画。\n" +
        "- 手机竖屏：<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">，布局随屏幕宽高自适应，不出现横向滚动。\n" +
        "- 触屏操作：用 touchstart / pointerdown 或滑动手势，按钮够大（≥44px）；不依赖键盘和鼠标悬停。\n" +
        "- 游戏要有开始、得分、结束和「再来一局」；工具要能直接输入、结果清楚；不要用 localStorage、alert、prompt。\n" +
        "- 代码精简，能用就好，控制在 300 行以内。\n" +
        "- 只输出 HTML 代码本身，不要解释，不要分段说明。"

    fun userPrompt(desc: String): String = "做一个小应用：${desc.trim()}"

    fun revisePrompt(oldHtml: String, change: String): String =
        "下面是现在的代码：\n```html\n${clip(oldHtml)}\n```\n按这个要求修改：${change.trim()}\n输出修改后的完整 HTML 文件。"

    /** 没写到 </html> 时把已写的部分作为助手回复，再让它接着写（只续一次）。 */
    const val CONTINUE = "上面的代码没写完。从断开的地方直接接着写，不要重复已经写过的内容，不要加解释，一直写到 </html>。"

    private fun clip(s: String): String = if (s.length <= MAX_FEEDBACK_CHARS) s else s.take(MAX_FEEDBACK_CHARS)

    private val THINK = Regex("<think>.*?</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val FENCE_OPEN = Regex("```[ \\t]*(?:html|htm|xhtml)?[ \\t]*\\r?\\n", RegexOption.IGNORE_CASE)
    private val DOC_START = Regex("<!doctype\\s+html|<html[\\s>]", RegexOption.IGNORE_CASE)
    private const val END = "</html>"

    /** 去掉思考段（含没闭合的 <think>）。 */
    fun stripThink(raw: String): String {
        var t = THINK.replace(raw, "")
        val open = t.indexOf("<think>", ignoreCase = true)
        if (open >= 0) t = t.substring(0, open)
        return t
    }

    /**
     * 从模型输出里取出 HTML：优先代码块（```html … ```，没闭合也取到末尾），再从 <!DOCTYPE / <html 截到 </html>。
     * 都没有时返回去掉围栏的原文（trim）。
     */
    fun extractHtml(raw: String): String {
        var t = stripThink(raw)
        FENCE_OPEN.find(t)?.let { m ->
            val body = t.substring(m.range.last + 1)
            val close = body.indexOf("```")
            t = if (close >= 0) body.substring(0, close) else body
        }
        val start = DOC_START.find(t)?.range?.first ?: -1
        if (start > 0) t = t.substring(start)
        val end = t.lastIndexOf(END, ignoreCase = true)
        if (end >= 0) t = t.substring(0, end + END.length)
        return t.trim()
    }

    /** 写完整了：有文档开头也有 </html>。 */
    fun isComplete(html: String): Boolean = DOC_START.containsMatchIn(html) && html.contains(END, ignoreCase = true)

    /** 能存进「我的游戏」：必须写完整（有文档开头也有 </html>），半截的不存。 */
    fun canSave(html: String?): Boolean = html != null && isComplete(html)

    enum class Fail { ERROR, INCOMPLETE, NOT_PLAYABLE }

    /** 存不了的原因：引擎报错优先，其次是写了一半，再其次是根本不像网页；能存返回 null。 */
    fun failReason(html: String?, error: String?): Fail? = when {
        canSave(html) -> null
        !error.isNullOrBlank() -> Fail.ERROR
        html != null && looksPlayable(html) -> Fail.INCOMPLETE
        else -> Fail.NOT_PLAYABLE
    }

    /** 看起来像游戏网页（至少有文档开头或 <script>/<canvas>），用来判定生成失败。 */
    fun looksPlayable(html: String): Boolean =
        DOC_START.containsMatchIn(html) || html.contains("<script", ignoreCase = true) || html.contains("<canvas", ignoreCase = true)

    /**
     * 续写拼接：续写部分去掉思考与围栏后接在已写的后面；若模型重写了整份（续写里又有 <!DOCTYPE），用重写的那份。
     */
    fun merge(first: String, continuation: String): String {
        var c = stripThink(continuation)
        FENCE_OPEN.find(c)?.let { m -> if (c.substring(0, m.range.first).isBlank()) c = c.substring(m.range.last + 1) }
        val close = c.indexOf("```")
        if (close >= 0) c = c.substring(0, close)
        if (DOC_START.containsMatchIn(c) && c.contains(END, ignoreCase = true)) return extractHtml(c)
        val joined = first.trimEnd() + "\n" + c.trimStart()
        val end = joined.lastIndexOf(END, ignoreCase = true)
        return (if (end >= 0) joined.substring(0, end + END.length) else joined).trim()
    }

    private val PARAMS = Regex("(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*[bB](?![a-zA-Z])")

    /** 名字里的参数量（B）：「Qwen3.5-4B」→ 4.0；MoE「35B-A3B」取第一个 35。没有 → null。 */
    fun paramsB(name: String): Double? = PARAMS.find(name)?.groupValues?.get(1)?.toDoubleOrNull()

    /** 小模型（写游戏容易出错）：名字参数量 < 4B；看不出参数量时按文件 < 2.5 GB。外部模型（remote）永远不算小。 */
    fun isSmall(name: String, sizeBytes: Long, remote: Boolean = false): Boolean {
        if (remote) return false
        paramsB(name)?.let { return it < SMALL_PARAMS_B }
        return sizeBytes in 1 until SMALL_BYTES
    }

    /** 新游戏的文件名主干（按创建时间，唯一且可排序）。 */
    fun idFor(createdAt: Long): String = "g$createdAt"

    private val ID_OK = Regex("^g\\d+$")
    fun validId(id: String): Boolean = ID_OK.matches(id)

    private val TITLE_TAG = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** 标题：HTML 的 <title>，没有就取描述前 12 个字；都空 → [fallback]。最长 24 字。 */
    fun titleFor(html: String, prompt: String, fallback: String): String {
        val t = TITLE_TAG.find(html)?.groupValues?.get(1)?.trim().orEmpty()
        val p = prompt.trim().replace(Regex("\\s+"), " ").trimEnd('。', '.', '！', '!').take(12)
        return cleanTitle(t.ifBlank { p }).ifBlank { fallback }
    }

    fun cleanTitle(t: String): String = t.replace(Regex("[\\r\\n\\t]"), " ").trim().take(24)

    data class Meta(val id: String, val title: String, val prompt: String, val createdAt: Long)

    fun encode(m: Meta): String = buildJsonObject {
        put("title", JsonPrimitive(m.title)); put("prompt", JsonPrimitive(m.prompt)); put("createdAt", JsonPrimitive(m.createdAt))
    }.toString()

    fun decode(id: String, json: String): Meta? = runCatching {
        val o = Json.parseToJsonElement(json).jsonObject
        Meta(id, o["title"]?.jsonPrimitive?.content.orEmpty(), o["prompt"]?.jsonPrimitive?.content.orEmpty(),
            o["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L)
    }.getOrNull()
}

/** 「我的游戏」：一个目录，<id>.html + <id>.json。纯 java.io，单测用临时目录。 */
class MiniGameStore(private val dir: File) {
    fun html(id: String): File = File(dir, "$id.html")
    private fun meta(id: String): File = File(dir, "$id.json")

    /** 新的在前；有 html 没 meta 的也列出（标题用 id）。 */
    fun list(): List<MiniGames.Meta> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".html") } ?: return emptyList()
        return files.mapNotNull { f ->
            val id = f.name.removeSuffix(".html")
            if (!MiniGames.validId(id)) return@mapNotNull null
            val m = meta(id).takeIf { it.isFile }?.let { MiniGames.decode(id, it.readText()) }
            m ?: MiniGames.Meta(id, id, "", id.removePrefix("g").toLongOrNull() ?: 0L)
        }.sortedByDescending { it.createdAt }
    }

    /** 保存新游戏；[replaceId] 不为空时覆盖那一个（「让它改一下」），保留原创建时间。 */
    fun save(html: String, title: String, prompt: String, now: Long, replaceId: String? = null): MiniGames.Meta {
        dir.mkdirs()
        val old = replaceId?.takeIf { MiniGames.validId(it) && html(it).isFile }
        var created = now
        var id = old ?: MiniGames.idFor(created)
        if (old == null) while (html(id).exists()) { created++; id = MiniGames.idFor(created) }
        val keepCreated = old?.let { o -> list().firstOrNull { it.id == o }?.createdAt } ?: created
        val m = MiniGames.Meta(id, MiniGames.cleanTitle(title), prompt, keepCreated)
        html(id).writeText(html)
        meta(id).writeText(MiniGames.encode(m))
        return m
    }

    fun rename(id: String, title: String): Boolean {
        if (!MiniGames.validId(id) || !html(id).isFile) return false
        val cur = list().firstOrNull { it.id == id } ?: return false
        meta(id).writeText(MiniGames.encode(cur.copy(title = MiniGames.cleanTitle(title).ifBlank { cur.title })))
        return true
    }

    fun delete(id: String): Boolean {
        if (!MiniGames.validId(id)) return false
        val a = html(id).delete()
        meta(id).delete()
        return a
    }

    fun read(id: String): String? = if (MiniGames.validId(id)) html(id).takeIf { it.isFile }?.readText() else null
}

/** 4000043：聊天里的网页文件存进 工坊 › 小游戏（和工坊同一个目录）。 */
internal object MiniGameSave {
    fun store(ctx: android.content.Context, html: String, title: String) {
        val store = MiniGameStore(File(ctx.applicationContext.filesDir, MiniGames.DIR))
        val clean = com.iris.localai.ui.markdown.GameLoad.normalize(html)
        store.save(clean, MiniGames.titleFor(clean, title, title), title, System.currentTimeMillis())
    }
}
