package com.iris.localai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 3.7.0 远程内容：仓库里一个 JSON（docs/remote.json，可以不存在），放公告，不用发新包。
 * 只读文字（标题 / 正文 / 一个 https 链接），不下发任何代码；拉不到、格式不对都静默。
 * 跟「自动检查更新」同一个开关，每 24 小时最多拉一次。
 *
 * 格式：
 * ```
 * {"version":1,"announcements":[
 *   {"id":"2026-12-xmas","title":{"zh":"…","en":"…"},"body":"…或按语言的对象",
 *    "url":"https://…（可选）","minVersion":"3.7.0（可选）","maxVersion":"（可选）","until":"2027-01-05（可选，当天结束前显示）"}
 * ]}
 * ```
 */
object RemoteNotice {
    const val URL = "https://raw.githubusercontent.com/WWRJ3321/IRIDIS/main/docs/remote.json"
    const val MAX_BYTES = 64 * 1024

    data class Notice(
        val id: String, val title: Map<String, String>, val body: Map<String, String>,
        val url: String? = null, val minVersion: String = "", val maxVersion: String = "", val until: String = "",
    ) {
        fun title(lang: String) = pick(title, lang)
        fun body(lang: String) = pick(body, lang)
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 文字字段：字符串 = 所有语言同一句；对象 = 按语言（zh / zh-TW / en / ja / de / es …）。 */
    private fun texts(e: kotlinx.serialization.json.JsonElement?): Map<String, String> = when (e) {
        is JsonPrimitive -> e.contentOrNull?.takeIf { it.isNotBlank() }?.let { mapOf("" to it.take(2000)) }.orEmpty()
        is JsonObject -> e.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { k to it.take(2000) } }.toMap()
        else -> emptyMap()
    }

    /** 按语言取：完全相同 → 同一主语言（zh-TW 退 zh）→ en → 不分语言 → 任意一个。 */
    fun pick(m: Map<String, String>, lang: String): String {
        if (m.isEmpty()) return ""
        val l = lang.replace('_', '-')
        return m[l] ?: m.entries.firstOrNull { it.key.equals(l, true) }?.value
            ?: m[l.substringBefore('-')] ?: m["en"] ?: m[""] ?: m.values.first()
    }

    /** JSON → 公告列表；坏的 / 没有 id 或标题的条目丢掉。整体坏掉 → 空列表。 */
    fun parse(body: String): List<Notice> = runCatching {
        val o = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val list = o["announcements"] as? JsonArray ?: return emptyList()
        list.mapNotNull { e ->
            val a = e as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = (a[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val id = s("id").take(80)
            val title = texts(a["title"])
            if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
            Notice(
                id, title, texts(a["body"]),
                url = s("url").takeIf { it.startsWith("https://") && it.none(Char::isWhitespace) },
                minVersion = s("minVersion"), maxVersion = s("maxVersion"), until = s("until"),
            )
        }
    }.getOrDefault(emptyList())

    /** "2027-01-05" → 那天结束的时刻（按 UTC 当天结束再加 10 小时：西边时区也过完这天才消失，宁可多显示一会儿）；不认识 → null（不限）。 */
    fun untilMs(until: String): Long? {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").find(until.trim()) ?: return null
        val (y, mo, d) = m.destructured
        val days = java.time.LocalDate.of(y.toInt(), mo.toInt(), d.toInt()).toEpochDay() + 1
        return days * 86_400_000L + 10 * 3_600_000L
    }

    /** 这条公告现在要不要给这个版本看。 */
    fun applies(n: Notice, version: String, now: Long): Boolean {
        if (n.minVersion.isNotEmpty() && UpdateCheck.isVersion(n.minVersion) && UpdateCheck.compare(version, n.minVersion) < 0) return false
        if (n.maxVersion.isNotEmpty() && UpdateCheck.isVersion(n.maxVersion) && UpdateCheck.compare(version, n.maxVersion) > 0) return false
        val end = runCatching { untilMs(n.until) }.getOrNull()
        return end == null || now < end
    }

    /** 下一条要弹的：没看过、适用于本版本，按文件里的顺序取第一条。 */
    fun next(list: List<Notice>, seen: Set<String>, version: String, now: Long): Notice? =
        list.firstOrNull { it.id !in seen && applies(it, version, now) }

    /** 联网拉一次（IO，8 秒超时）。失败 / 404 → 空列表，不出声。 */
    suspend fun fetch(mirror: String): List<Notice> = withContext(Dispatchers.IO) {
        for (u in UpdateCheck.downloadUrls(mirror, URL)) {
            val text = runCatching { AppUpdater.httpText(u, MAX_BYTES) }.getOrNull() ?: continue
            return@withContext parse(text)
        }
        emptyList()
    }
}
