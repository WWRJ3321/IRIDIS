package com.iris.localai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 3.2.3 vc330：检查更新——问 GitHub 最新正式版（无需登录），跟本机版本号按数字比较。
 * 解析与比较是纯函数（V330Test）；[fetch] 只做一次短超时的 HTTPS 请求，不带任何用户数据。
 */
object UpdateCheck {
    const val API = "https://api.github.com/repos/WWRJ3321/IRIDIS/releases/latest"
    const val RELEASES = "https://github.com/WWRJ3321/IRIDIS/releases"
    const val TIMEOUT_MS = 8_000
    /** 自动检查最多每 24 小时一次。 */
    const val AUTO_INTERVAL_MS = 24L * 60 * 60 * 1000

    data class Release(val tag: String, val version: String, val url: String)

    sealed interface Result {
        data object UpToDate : Result
        data class Newer(val release: Release) : Result
        data class Failed(val reason: String) : Result
    }

    private val VERSION = Regex("""^\d+(\.\d+)*$""")

    /** "v3.1.6" → "3.1.6"；"3.2.3-full" / "3.2.3-compat" / "3.2.3+5" → "3.2.3"。 */
    fun normalize(v: String): String =
        v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').substringBefore(' ').trim()

    /** 看起来是数字版本号（normalize 之后）。 */
    fun isVersion(v: String): Boolean = VERSION.matches(normalize(v))

    /** 按段数字比较（缺的段当 0）：>0 = [a] 比 [b] 新。 */
    fun compare(a: String, b: String): Int {
        val x = normalize(a).split('.').map { it.toIntOrNull() ?: 0 }
        val y = normalize(b).split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** [remoteTag] 是合法版本号且比 [local] 新。 */
    fun isNewer(remoteTag: String, local: String): Boolean =
        isVersion(remoteTag) && isVersion(local) && compare(remoteTag, local) > 0

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** GitHub releases/latest 的 JSON → [Release]；草稿 / 预发布 / 没有 tag 返回 null。 */
    fun parse(body: String): Release? = runCatching {
        val o = json.parseToJsonElement(body) as? JsonObject ?: return null
        fun str(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        fun flag(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull == true
        if (flag("draft") || flag("prerelease")) return null
        val tag = str("tag_name")?.trim().orEmpty()
        if (!isVersion(tag)) return null
        val url = str("html_url")?.takeIf { it.startsWith("https://") } ?: RELEASES
        Release(tag, normalize(tag), url)
    }.getOrNull()

    /** 比较结果（纯函数）。 */
    fun judge(release: Release?, local: String): Result = when {
        release == null -> Result.Failed("bad response")
        isNewer(release.tag, local) -> Result.Newer(release)
        else -> Result.UpToDate
    }

    /** 自动检查到时间了（开着开关、距上次满 24 小时；时钟被调回过也算到期）。 */
    fun autoDue(enabled: Boolean, lastCheck: Long, now: Long): Boolean =
        enabled && (lastCheck <= 0L || now - lastCheck >= AUTO_INTERVAL_MS || now < lastCheck)

    /** 自动检查发现的新版本要不要弹窗：用户「忽略此版本」过的 tag 不再弹。 */
    fun shouldPrompt(result: Result, skippedTag: String): Boolean =
        result is Result.Newer && (skippedTag.isBlank() || normalize(result.release.tag) != normalize(skippedTag))

    /** 联网问一次（IO 线程，8 秒超时）。失败返回 [Result.Failed]，不抛异常。 */
    suspend fun fetch(localVersion: String): Result = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "IRIDIS-UpdateCheck/${normalize(localVersion)}")
            }
            try {
                if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
                val body = c.inputStream.use { s -> s.readBytes().decodeToString() }
                judge(parse(body), localVersion)
            } finally {
                c.disconnect()
            }
        }.getOrElse { Result.Failed(it.message ?: it.javaClass.simpleName) }
    }
}
