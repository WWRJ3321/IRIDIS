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

    /**
     * 3.7.0：[assets] = Release 里的文件（App 内下载挑本机变体那个），[body] = 发布说明（弹窗里显示，纯文本）。
     */
    data class Release(
        val tag: String, val version: String, val url: String,
        val assets: List<Asset> = emptyList(), val body: String = "",
    )

    /** Release 里的一个文件。[digest] = GitHub 给的 "sha256:…"（较新的 Release 才有），没有就空。 */
    data class Asset(val name: String, val url: String, val size: Long, val digest: String = "")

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
        return preRank(a).compareTo(preRank(b))
    }

    private val PRE = Regex("""(?i)(alpha|beta|rc)[\s._-]*(\d*)""")

    /**
     * 4.0.0 Beta5：预发布标记参与比较——数字相同时 正式版 > rc > beta > alpha，同类比后面的数字
     * （"4.0.0" > "4.0.0 Beta5" > "4.0.0 Beta4"）。"-full" / "-compat" / "+5" 这类变体后缀不算预发布。
     */
    private fun preRank(v: String): Long {
        val m = PRE.find(v.trim().removePrefix("v").removePrefix("V").substringAfter(' ', "").ifEmpty {
            v.trim().removePrefix("v").removePrefix("V").substringAfter('-', "")
        }) ?: return Long.MAX_VALUE
        val kind = when (m.groupValues[1].lowercase()) { "alpha" -> 0L; "beta" -> 1L; else -> 2L }
        return kind * 1_000_000L + (m.groupValues[2].toLongOrNull() ?: 0L).coerceAtMost(999_999L)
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
        val assets = (o["assets"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
            val a = e as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = (a[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            val name = s("name")?.trim().orEmpty()
            val dl = s("browser_download_url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val size = (a["size"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            if (name.isEmpty()) null else Asset(name, dl, size, s("digest").orEmpty())
        }
        Release(tag, normalize(tag), url, assets, str("body").orEmpty())
    }.getOrNull()

    // ---------------- 3.7.0 App 内更新：纯函数（V3070001Test） ----------------

    /** IRIDIS 正式签名证书的 SHA-256（发版 keystore「iris」别名；公钥证书指纹，不是机密）。下载的安装包证书必须等于它。 */
    const val CERT_SHA256 = "54219777ac7883fea4ec70f2b9e38afd70f07c71b868eb90cf8acc873e8a3ea4"

    /** 兼容版（老芯片，带 libiris_llama_compat.so）安装包文件名里的标记。 */
    private val COMPAT_MARK = Regex("""(?i)[-_.](compat|legacy)([-_.]|$)""")

    /** 不是给手机装的：源码包、bundle、调试版、lite。 */
    private val NOT_APP = Regex("""(?i)(source|debug|[-_.]lite([-_.]|$))""")

    fun isCompatAsset(name: String): Boolean = COMPAT_MARK.containsMatchIn(name.removeSuffix(".apk").removeSuffix(".APK") + ".")

    /**
     * 本机变体对应的安装包：[compat] = 本机装的是兼容版。只挑 .apk、去掉源码 / 调试 / lite；兼容版要名字带 compat / legacy，
     * 普通版要不带；有几个时优先「IRIDIS-<版本>.apk」这样最短的名字。没有合适的返回 null（界面改为打开发布页）。
     */
    fun pickAsset(assets: List<Asset>, compat: Boolean): Asset? = assets
        .filter { it.name.endsWith(".apk", ignoreCase = true) && !NOT_APP.containsMatchIn(it.name) && it.size > 0 }
        .filter { isCompatAsset(it.name) == compat }
        .minByOrNull { it.name.length }

    /** SHA256SUMS.txt（「<64 位 hex>  文件名」或「<hex> *文件名」，一行一个）→ 文件名 → 小写 hex。 */
    fun parseSums(text: String): Map<String, String> = text.lineSequence().mapNotNull { line ->
        val m = Regex("""^\s*([0-9a-fA-F]{64})\s+\*?(.+?)\s*$""").find(line) ?: return@mapNotNull null
        m.groupValues[2].substringAfterLast('/') to m.groupValues[1].lowercase()
    }.toMap()

    /** Release 里的校验文件（SHA256SUMS / SHA256SUMS.txt / *.sha256sums）。 */
    fun sumsAsset(assets: List<Asset>): Asset? =
        assets.firstOrNull { it.name.equals("SHA256SUMS.txt", true) || it.name.equals("SHA256SUMS", true) }
            ?: assets.firstOrNull { it.name.lowercase().contains("sha256sum") }

    /** GitHub 的 digest 字段「sha256:<hex>」→ hex；别的算法 / 格式 → null。 */
    fun digestSha(digest: String): String? =
        Regex("""^sha256:([0-9a-fA-F]{64})$""").find(digest.trim())?.groupValues?.get(1)?.lowercase()

    /** 该安装包应有的 sha256：先看 SHA256SUMS，再看 GitHub digest；都没有 = null（只靠签名证书把关）。 */
    fun expectedSha(asset: Asset, sums: Map<String, String>): String? = sums[asset.name] ?: digestSha(asset.digest)

    /** 证书指纹统一成小写无冒号 hex。 */
    fun normalizeFingerprint(f: String): String = f.filter { it.isLetterOrDigit() }.lowercase()

    /**
     * 下载的安装包签名是否可信：至少有一张证书，而且每一张都等于 IRIDIS 正式证书（多签名或换了别的证书都不行）。
     */
    fun certOk(fingerprints: List<String>, expected: String = CERT_SHA256): Boolean =
        fingerprints.isNotEmpty() && fingerprints.all { normalizeFingerprint(it) == normalizeFingerprint(expected) }

    /**
     * 镜像地址（设置 › 关于 › 下载镜像，默认空）。必须是 https://；含 {url} 时替换成原地址，否则把原地址接在镜像后面
     * （常见的「https://镜像/https://github.com/…」写法）。不合法 / 空 → null（只用 GitHub）。App 里不写死任何镜像。
     */
    fun mirrorUrl(mirror: String, original: String): String? {
        val m = mirror.trim()
        if (m.isEmpty() || !m.startsWith("https://", ignoreCase = true) || m.any { it.isWhitespace() }) return null
        return if (m.contains("{url}")) m.replace("{url}", original) else m.trimEnd('/') + "/" + original
    }

    /** 镜像地址填得对不对（空也算对 = 不用镜像）。 */
    fun mirrorValid(mirror: String): Boolean = mirror.isBlank() || mirrorUrl(mirror, "https://github.com/x") != null

    /** 下载顺序：设了镜像先走镜像，不通再回 GitHub；没设只有 GitHub。 */
    fun downloadUrls(mirror: String, original: String): List<String> = listOfNotNull(mirrorUrl(mirror, original), original).distinct()

    /** 发布说明 → 弹窗里的纯文本：去掉 Markdown 标题井号、粗体星号、图片、HTML 注释，限长。 */
    fun notesText(body: String, max: Int = 3000): String {
        var t = body.replace("\r\n", "\n")
        t = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL).replace(t, "")
        t = Regex("""!\[[^\]]*]\([^)]*\)""").replace(t, "")
        t = Regex("""(?m)^\s{0,3}#{1,6}\s*""").replace(t, "")
        t = t.replace("**", "").replace("__", "")
        t = Regex("""\[([^\]]+)]\((https?://[^)]+)\)""").replace(t, "$1")
        t = Regex("""\n{3,}""").replace(t, "\n\n").trim()
        return if (t.length <= max) t else t.take(max).trimEnd() + "…"
    }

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
