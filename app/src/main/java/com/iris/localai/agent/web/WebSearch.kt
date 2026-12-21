package com.iris.localai.agent.web

import com.iris.localai.agent.tools.WebFetchTool
import com.iris.localai.agent.core.*
import com.iris.localai.agent.tools.*
import com.iris.localai.agent.workspace.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

/**
 * which search service web_search uses (设置 › 智能体 › 联网搜索). 2.0.0: GOOGLE_BROWSER
 * (the default) and BING_BROWSER search in the in-app browser like on the phone; [short] is the
 * picker's label.
 */
enum class SearchProvider(val label: String, val short: String) {
    GOOGLE_BROWSER("谷歌（浏览器）：像在手机上搜索，验证失败时改用必应", "谷歌"),
    BING_BROWSER("必应（浏览器）：内置浏览器打开必应", "必应"),
    AUTO("自动（必应，失败时 DuckDuckGo）", "自动"),
    BING("必应", "必应"),
    DUCKDUCKGO("DuckDuckGo", "DuckDuckGo"),
    SEARXNG("自建 SearXNG", "自建 SearXNG");

    companion object {
        val DEFAULT = GOOGLE_BROWSER
        /**
         * the picker lists these; AUTO/BING/DUCKDUCKGO stay readable and show as 必应.
         * 4.0.0 Beta4 第3包：「自建 SearXNG」从设置里去掉（RJ 12-22）；存过它的设置照样读得出来，生效时按默认（谷歌）。
         */
        val LISTED = listOf(GOOGLE_BROWSER, BING_BROWSER)
        /** 去掉的选项：读得出、不再生效。 */
        val RETIRED = setOf(SEARXNG)
        /** 实际生效的服务：去掉的选项回落到 [DEFAULT]。 */
        fun effective(p: SearchProvider): SearchProvider = if (p in RETIRED) DEFAULT else p
        fun shownAs(p: SearchProvider): SearchProvider = effective(p).let { if (it in LISTED) it else BING_BROWSER }
        fun parse(s: String?): SearchProvider = entries.firstOrNull { it.name.equals(s?.trim(), true) } ?: DEFAULT
    }
}

/** one search hit. */
data class SearchHit(val title: String, val url: String, val snippet: String, val source: String = "", val date: String = "")

/**
 * 1.11.1 `web_search`: the agent's way online for news, weather, prices and anything recent.
 * Reads Bing's RSS results (web, or news when the query asks for news), falling back to the
 * HTML result page. Read-only (only the query leaves the phone), on and allowed by default, so a
 * small model asked "找一下新闻" no longer answers that it has no internet.
 */
object WebSearchTool : AgentTool {
    override val group = ToolGroup.WEB
    override val name = "web_search"
    override val label = "联网搜索"
    override val description = "搜索网页或新闻，返回前几条结果的标题、摘要和链接；有链接就用 web_fetch（或 url 参数）直接读该页"
    override val promptLine = "web_search(query, news?: bool) | have a link? web_fetch(url) / web_search(url): read that page, don't search it"
    override val risk = ToolRisk.NETWORK
    override val defaultPermission: Permission = Permission.ALLOW

    override fun run(args: JsonObject, env: ToolEnv): ToolResult {
        // one web tool — a url reads that page (the former web_fetch).
        if (Args.str(args, "url", "link", "href") != null && Args.str(args, "query", "q") == null) return WebFetchTool.run(args, env)
        val q = query(args)?.trim()
            ?: throw IllegalArgumentException("缺少参数 query")
        if (q.isEmpty()) throw IllegalArgumentException("缺少参数 query")
        // 小模型常把整条链接当搜索词：直接读该页
        SearchText.asUrl(q)?.let { u -> return WebFetchTool.run(JsonObject(mapOf("url" to JsonPrimitive(u))), env) }
        val news = Args.bool(args, "news") ?: SearchText.looksLikeNews(q)
        // 3.7.1 第二包（RJ 12-17：问「今日新闻」搜出来全是几个月前的旧闻）：时效词 → 按后端加时间过滤
        val fresh = Fresh.of(q)
        val today = runCatching { java.time.LocalDate.now(env.zone()) }.getOrDefault(java.time.LocalDate.now())
        // 谷歌/必应（浏览器） search in the shared in-app browser; a captcha (or no readable
        // results) falls back to Bing over HTTP for this query, with the reason in the output.
        var notice: String? = null
        var blocked: String? = null
        // news goes to Bing's news feed first (dated articles, not portal home pages).
        if (news && env.fetcher != null) {
            val nh = runCatching { SearchText.newsFeed(env.fetcher, q, fresh) }.getOrDefault(emptyList())
            if (nh.isNotEmpty()) return ok(q, "必应新闻", nh, null, env, today = today, fresh = fresh)
        }
        if (BrowserSearch.isBrowser(env.searchProvider) && env.searchBrowser != null) {
            var o = BrowserSearch.search(env.searchBrowser, env.searchProvider, q, news, fresh = fresh)
            // 过滤后一条都没有（不是被拦）：不加过滤再搜一次，「今天」类把日期拼进搜索词
            if (fresh != null && o.hits.isEmpty() && o.block == null) o = BrowserSearch.search(env.searchBrowser, env.searchProvider, Fresh.dated(q, fresh, today), news)
            if (o.hits.isNotEmpty()) return ok(q, o.engine, o.hits, null, env, today = today, fresh = fresh)
            notice = o.notice ?: "Note: ${o.engine} gave no readable results"
            blocked = when (o.block) {
                BrowserSearch.Block.CAPTCHA -> "需人机验证"
                BrowserSearch.Block.CONSENT -> "需手动同意"
                null -> "无结果"
            }.let { o.engine.substringBefore('（') + it }
        }
        val fetcher = env.fetcher ?: return ToolResult(false, "Error: network is not available" + (notice?.let { " ($it)" } ?: ""), blocked ?: "不可用")
        val http = if (BrowserSearch.isBrowser(env.searchProvider)) SearchProvider.AUTO else env.searchProvider
        val (engine, hits) = SearchText.search(fetcher, q, news, http, env.searxUrl, fresh, today)
        if (hits.isEmpty()) return ToolResult(false, "Error: no results for \"$q\" (try other keywords)" + (notice?.let { "\n$it" } ?: ""), blocked ?: "没有结果")
        return ok(q, engine, hits, notice?.let { if (isZh(it)) "$it（本次改用$engine）" else "$it; used $engine instead." }, env, blocked, today, fresh)
    }

    private fun isZh(s: String) = s.any { it.code > 0x2E80 }

    private val QUERY_KEYS = arrayOf("query", "q", "keywords", "keyword", "text", "search")

    /** the query; a list of words (`"query": ["三体", "小说"]`) is joined with spaces. */
    internal fun query(args: JsonObject): String? = QUERY_KEYS.firstNotNullOfOrNull { k ->
        when (val v = args[k]) {
            is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.trim() }
                .filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
            is JsonPrimitive -> v.takeIf { it !is JsonNull }?.content
            else -> null
        }
    }

    private fun ok(q: String, engine: String, hits: List<SearchHit>, notice: String?, env: ToolEnv, blocked: String? = null,
                   today: java.time.LocalDate = java.time.LocalDate.now(), fresh: Fresh? = null): ToolResult {
        val shown = if (fresh != null) SearchText.newestFirstIso(hits, today) else hits
        val text = (notice?.let { "$it\n" } ?: "") + SearchText.render(q, shown, today)
        val summary = "$engine · ${hits.size} 条结果" + (blocked?.let { " · $it" } ?: "")
        // 3.7.1 第二包：日期提示放在截断之后，结果再长也在最后一行
        return ToolResult(true, com.iris.localai.agent.tools.capTokens(text, env.outputTokens - 60) + "\n" + SearchText.staleNote(today), summary)
    }
}

/**
 * 3.7.1 第二包：搜索时间范围。query 里有「今天 / 今日 / 现在 / today」→ 一天；「最新 / 最近 / 新闻 / news」等 → 一周。
 * 各后端的参数：谷歌 tbs=qdr:d|w，必应网页 filters=ex1:"ez1|ez2"，必应新闻 qft=interval="7|8"，DuckDuckGo df=d|w，SearXNG time_range=day|week。
 * 过滤后没结果时退回不过滤，「今天」类把当天日期拼进搜索词（[dated]）。纯函数（V3070102Test）。
 */
enum class Fresh(val google: String, val bingWeb: String, val bingNews: String, val ddg: String, val searx: String) {
    DAY("qdr:d", "ex1%3a%22ez1%22", "interval%3d%227%22", "d", "day"),
    WEEK("qdr:w", "ex1%3a%22ez2%22", "interval%3d%228%22", "w", "week");

    companion object {
        private val DAY_WORDS = Regex("(?i)今天|今日|今早|今晚|现在|現在|此刻|刚刚|剛剛|当下|\\btoday\\b|\\btonight\\b|right now|breaking")
        private val WEEK_WORDS = Regex("(?i)最新|最近|近期|近日|这几天|這幾天|本周|本週|这周|這週|新闻|新聞|头条|頭條|热点|熱點|热搜|熱搜|\\blatest\\b|\\brecent\\b|this week|\\bnews\\b|headlines?")
        fun of(q: String): Fresh? = when { DAY_WORDS.containsMatchIn(q) -> DAY; WEEK_WORDS.containsMatchIn(q) -> WEEK; else -> null }
        /** 后端不认时间参数 / 过滤后没结果：把日期拼进搜索词（只给「今天」类；一周的拼日期反而搜不到）。 */
        fun dated(q: String, fresh: Fresh?, today: java.time.LocalDate): String =
            if (fresh == DAY) "$q ${today.year}年${today.monthValue}月${today.dayOfMonth}日" else q
        fun weekdayZh(d: java.time.LocalDate): String = "星期" + "一二三四五六日"[d.dayOfWeek.value - 1]
    }
}

/** Pure helpers of web_search (unit-tested on saved pages). */
object SearchText {
    const val MAX_HITS = 5
    const val SNIPPET_CHARS = 160
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36"

    private val NEWS = Regex("(?i)新闻|新聞|头条|頭條|热点|熱點|最新消息|今日要闻|\\bnews\\b|headlines?")

    fun looksLikeNews(q: String): Boolean = NEWS.containsMatchIn(q)

    private val BARE_HOST = Regex("^(?:www\\.)?(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}(?::\\d{1,5})?(?:[/?#]\\S*)?$", RegexOption.IGNORE_CASE)

    /** 搜索词（去空白、去包裹的引号/尖括号）本身是 http(s) 链接或「域名/路径」时返回要读的 URL，否则 null。 */
    fun asUrl(q: String): String? {
        val t = q.trim().trim('"', '\'', '<', '>', '`', '“', '”').trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        if (Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t)) return t
        // 裸域名要带路径（github.com/a/b）或以 www. 开头，免得把「node.js」「v2.6」之类当网址
        if (!BARE_HOST.matches(t)) return null
        if (!(t.contains('/') || t.startsWith("www.", ignoreCase = true))) return null
        return "https://$t"
    }

    fun rssUrl(q: String, news: Boolean, fresh: Fresh? = null): String {
        val e = URLEncoder.encode(q, "UTF-8")
        return if (news) "https://www.bing.com/news/search?q=$e&format=rss" + (fresh?.let { "&qft=" + it.bingNews } ?: "")
        else "https://www.bing.com/search?format=rss&q=$e" + (fresh?.let { "&filters=" + it.bingWeb } ?: "")
    }

    /** Bing news RSS, newest first; a bare 「新闻」 asks for today's headlines. */
    fun newsFeed(f: WebFetcher, q: String, fresh: Fresh? = null): List<SearchHit> {
        val bare = q.replace(NEWS, "").replace(Regex("[\\s最近期今日今天的一下帮我找看]+"), "").isEmpty()
        val query = if (bare) "今日要闻" else q
        fun get(fr: Fresh?) = runCatching { f.fetch(rssUrl(query, true, fr), UA) }.getOrNull()?.takeIf { it.status in 200..299 }?.body?.let { parseRss(it) }.orEmpty()
        val hits = get(fresh).ifEmpty { if (fresh != null) get(null) else emptyList() }
        return newestFirst(hits).take(MAX_HITS)
    }

    private val RSS_DATE = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US)
    /** Hits with a date first, newest first; undated keep their order after them. */
    fun newestFirst(hits: List<SearchHit>): List<SearchHit> = hits.withIndex().sortedWith(compareByDescending<IndexedValue<SearchHit>> {
        runCatching { synchronized(RSS_DATE) { RSS_DATE.parse(it.value.date)?.time } }.getOrNull() ?: Long.MIN_VALUE
    }.thenBy { it.index }).map { it.value }

    fun htmlUrl(q: String, fresh: Fresh? = null): String = "https://www.bing.com/search?q=" + URLEncoder.encode(q, "UTF-8") + (fresh?.let { "&filters=" + it.bingWeb } ?: "")

    /** behaviour: Bing only. */
    fun search(f: WebFetcher, q: String, news: Boolean): List<SearchHit> = search(f, q, news, SearchProvider.AUTO, "").second

    /**
     * searches with [provider]; AUTO tries Bing, then DuckDuckGo. Returns the provider that
     * answered (label) and its hits.
     */
    fun search(f: WebFetcher, q: String, news: Boolean, provider: SearchProvider, searxUrl: String,
               fresh: Fresh? = null, today: java.time.LocalDate = java.time.LocalDate.now()): Pair<String, List<SearchHit>> {
        fun get(u: String): String? = runCatching { f.fetch(u, UA) }.getOrNull()?.takeIf { it.status in 200..299 }?.body
        // 3.7.1 第二包：先带时间过滤；一条都没有再不带过滤（「今天」类把日期拼进搜索词）
        fun twice(one: (String, Fresh?) -> List<SearchHit>): List<SearchHit> =
            one(q, fresh).ifEmpty { if (fresh != null) one(Fresh.dated(q, fresh, today), null) else emptyList() }
        fun bing(): List<SearchHit> = twice { qq, fr ->
            var hits = get(rssUrl(qq, news, fr))?.let { parseRss(it) }.orEmpty()
            if (hits.isEmpty() && news) hits = get(rssUrl(qq, false, fr))?.let { parseRss(it) }.orEmpty()
            if (hits.isEmpty()) hits = get(htmlUrl(qq, fr))?.let { parseHtml(it) }.orEmpty()
            hits
        }
        fun ddg(): List<SearchHit> = twice { qq, fr -> get(ddgUrl(qq, fr))?.let { parseDdgLite(it) }.orEmpty() }
        fun searx(): List<SearchHit> = twice { qq, fr -> searxApi(searxUrl, qq, fr)?.let { u -> get(u)?.let { parseSearx(it) } }.orEmpty() }
        val order: List<Pair<String, () -> List<SearchHit>>> = when (provider) {
            SearchProvider.BING -> listOf("必应" to ::bing)
            SearchProvider.DUCKDUCKGO -> listOf("DuckDuckGo" to ::ddg)
            SearchProvider.SEARXNG -> listOf("SearXNG" to ::searx, "必应" to ::bing)
            // the browser providers reach here only as the HTTP fallback (no browser / captcha)
            SearchProvider.AUTO, SearchProvider.GOOGLE_BROWSER, SearchProvider.BING_BROWSER -> listOf("必应" to ::bing, "DuckDuckGo" to ::ddg)
        }
        for ((label, run) in order) {
            val hits = runCatching { run() }.getOrDefault(emptyList())
            if (hits.isNotEmpty()) return label to hits.take(MAX_HITS)
        }
        return (order.firstOrNull()?.first ?: "") to emptyList()
    }

    fun ddgUrl(q: String, fresh: Fresh? = null): String = "https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(q, "UTF-8") + (fresh?.let { "&df=" + it.ddg } ?: "")

    /** `https://searx.example` → its JSON API url, or null when not http(s). */
    fun searxApi(base: String, q: String, fresh: Fresh? = null): String? {
        val b = base.trim().trimEnd('/')
        if (!b.startsWith("http://") && !b.startsWith("https://")) return null
        return "$b/search?format=json&q=" + URLEncoder.encode(q, "UTF-8") + (fresh?.let { "&time_range=" + it.searx } ?: "")
    }

    private val DDG_LINK = Regex("(?s)<a[^>]*href=[\"']([^\"']+)[\"'][^>]*class=[\"']result-link[\"'][^>]*>(.*?)</a>|<a[^>]*class=[\"']result-link[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
    private val DDG_SNIPPET = Regex("(?s)<td[^>]*class=[\"']result-snippet[\"'][^>]*>(.*?)</td>")

    fun parseDdgLite(html: String): List<SearchHit> {
        val links = DDG_LINK.findAll(html).toList()
        val snippets = DDG_SNIPPET.findAll(html).map { clean(it.groupValues[1]) }.toList()
        return links.mapIndexedNotNull { i, m ->
            val href = decode(m.groupValues[1].ifEmpty { m.groupValues[3] })
            val title = clean(m.groupValues[2].ifEmpty { m.groupValues[4] })
            val url = ddgRealUrl(href)
            // ads (duckduckgo.com/y.js) and links that did not unwrap are not results
            if (title.isEmpty() || !url.startsWith("http") || WebText.isEngineLink(url)) null
            else SearchHit(title, url, WebText.clip(snippets.getOrNull(i).orEmpty(), SNIPPET_CHARS))
        }.distinctBy { it.url }
    }

    /** `//duckduckgo.com/l/?uddg=<encoded>&rut=…` (also relative `/l/?uddg=`) → the real url. 2.5.2: [WebText.unwrapRedirect]. */
    fun ddgRealUrl(href: String): String = WebText.unwrapRedirect(href)

    fun parseSearx(json: String): List<SearchHit> = runCatching {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        val arr = root["results"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        arr.mapNotNull { e ->
            val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            fun str(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            val url = str("url"); val title = clean(str("title"))
            if (url.isEmpty() || title.isEmpty()) null else SearchHit(title, url, WebText.clip(clean(str("content")), SNIPPET_CHARS), str("engine"), str("publishedDate").take(10))
        }.distinctBy { it.url }
    }.getOrDefault(emptyList())

    private val ITEM = Regex("(?s)<item>(.*?)</item>")
    private fun tag(s: String, name: String): String =
        Regex("(?s)<$name>(.*?)</$name>").find(s)?.groupValues?.get(1)?.let { cdata(it) }.orEmpty()
    private fun cdata(s: String) = s.trim().removePrefix("<![CDATA[").removeSuffix("]]>")

    fun parseRss(xml: String): List<SearchHit> = ITEM.findAll(xml).mapNotNull { m ->
        val it = m.groupValues[1]
        val title = clean(tag(it, "title"))
        val url = realUrl(decode(tag(it, "link")))
        if (title.isEmpty() || url.isEmpty() || WebText.isEngineLink(url)) return@mapNotNull null
        SearchHit(title, url, WebText.clip(clean(tag(it, "description")), SNIPPET_CHARS), clean(tag(it, "News:Source")), shortDate(tag(it, "pubDate")))
    }.distinctBy { it.url }.toList()

    private val ALGO = Regex("(?s)<li class=\"b_algo\"(.*?)</li>")
    private val H2A = Regex("(?s)<h2[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>")
    private val PARA = Regex("(?s)<p[^>]*>(.*?)</p>")

    fun parseHtml(html: String): List<SearchHit> = ALGO.findAll(html).mapNotNull { m ->
        val b = m.groupValues[1]
        val a = H2A.find(b) ?: return@mapNotNull null
        val url = realUrl(decode(a.groupValues[1]))
        val title = clean(a.groupValues[2])
        if (title.isEmpty() || !url.startsWith("http") || WebText.isEngineLink(url)) return@mapNotNull null
        SearchHit(title, url, WebText.clip(clean(PARA.find(b)?.groupValues?.get(1).orEmpty()), SNIPPET_CHARS))
    }.distinctBy { it.url }.toList()

    /** Unwraps Bing's click-tracking links (`/ck/a?…&u=a1<base64url>`, `apiclick.aspx?…&url=`). */
    fun realUrl(u: String): String = WebText.unwrapRedirect(u) // one unwrapper (checks the decoded target is http/https)

    private fun decode(s: String) = s.replace("&amp;", "&")

    /** entities are decoded once inside [HtmlText.toText] (a second pass turned "&amp;#39;" into "'"). */
    fun clean(s: String): String = HtmlText.toText(cdata(s)).replace('\n', ' ').replace(Regex("\\s+"), " ").trim()

    /** "Fri, 16 Oct 2026 00:51:55 GMT" → "16 Oct 2026". */
    fun shortDate(s: String): String = Regex("\\d{1,2} \\w{3} \\d{4}").find(s)?.value.orEmpty()

    /** the expanded card without the model-facing instruction and notes. */
    fun forPeople(tool: String, detail: String): String =
        if ((tool != "web_search" && tool != "web") || !detail.contains("Search results for")) detail
        else detail.substringAfter("Search results for").substringAfter('\n').trimStart('\n')

    fun render(q: String, hits: List<SearchHit>, today: java.time.LocalDate = java.time.LocalDate.now()): String = buildString {
        // tells the model to answer from the snippets (it used to read "read a page for
        // details" as the next step and kept fetching until the step limit).
        // 3.7.1 第二包：引用用 [1]、[2] 角标，不贴整串网址（长链接在回答里折成好几行）
        append("Search results for \"").append(q).append("\" (today is ").append(today).append("; answer from these, citing them inline as [1], [2], never pasting bare URLs; web(url) a page only if more detail is needed):\n")
        hits.forEachIndexed { i, h ->
            append(i + 1).append(". ").append(h.title)
            // 3.7.1 第二包：每条尽量带日期（统一成 yyyy-MM-dd：RSS / 页面上的日期、「3 小时前」、网址里的日期）
            val meta = listOf(h.source, isoDate(h, today) ?: h.date).filter { it.isNotBlank() }.joinToString(", ")
            if (meta.isNotEmpty()) append(" (").append(meta).append(')')
            append('\n')
            if (h.snippet.isNotBlank()) append("   ").append(h.snippet).append('\n')
            append("   ").append(h.url).append('\n')
        }
    }.trimEnd()

    /** 工具结果末尾一行：今天几号，旧结果别当今日新闻。 */
    fun staleNote(today: java.time.LocalDate): String =
        "今天是 $today（${Fresh.weekdayZh(today)}）。早于近几天的结果不要当成今日新闻；没有近期结果就如实告诉用户。引用写 [1]、[2]，不要贴整串网址。"

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val D_ISO = Regex("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})")
    private val D_DMY = Regex("(?i)\\b(\\d{1,2}) ([A-Z][a-z]{2})[a-z]* (20\\d{2})")
    private val D_MDY = Regex("(?i)\\b([A-Z][a-z]{2})[a-z]* (\\d{1,2}), (20\\d{2})")
    private val D_AGO = Regex("(?i)(\\d+)\\s*(分钟|分鐘|小时|小時|天|周|週|个月|個月|mins?|minutes?|hours?|days?|weeks?|months?)\\s*(前|ago)")
    private val D_URL = Regex("/(20\\d{2})[-/]?(\\d{2})[-/]?(\\d{2})(?:/|[^\\d]|$)")

    /** 一条结果的日期（yyyy-MM-dd）：先看结果自带的日期，再看摘要开头，最后看网址里的日期；取不到 = null。纯函数。 */
    fun isoDate(h: SearchHit, today: java.time.LocalDate): String? =
        parseDate(h.date, today) ?: parseDate(h.snippet.take(40), today) ?: urlDate(h.url, today)

    fun parseDate(s: String, today: java.time.LocalDate): String? {
        val t = s.trim(); if (t.isEmpty()) return null
        fun ok(y: Int, m: Int, d: Int) = runCatching { java.time.LocalDate.of(y, m, d) }.getOrNull()?.takeIf { !it.isAfter(today.plusDays(1)) }?.toString()
        D_ISO.find(t)?.let { m -> return ok(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        D_DMY.find(t)?.let { m -> val mo = MONTHS.indexOf(m.groupValues[2].lowercase()); if (mo >= 0) return ok(m.groupValues[3].toInt(), mo + 1, m.groupValues[1].toInt()) }
        D_MDY.find(t)?.let { m -> val mo = MONTHS.indexOf(m.groupValues[1].lowercase()); if (mo >= 0) return ok(m.groupValues[3].toInt(), mo + 1, m.groupValues[2].toInt()) }
        if (t.startsWith("昨天") || t.startsWith("yesterday", true)) return today.minusDays(1).toString()
        if (t.startsWith("前天")) return today.minusDays(2).toString()
        if (t.startsWith("今天") || t.startsWith("today", true)) return today.toString()
        D_AGO.find(t)?.let { m ->
            val n = m.groupValues[1].toLong(); val u = m.groupValues[2].lowercase()
            return when {
                u.startsWith("分") || u.startsWith("小") || u.startsWith("min") || u.startsWith("hour") -> today
                u == "天" || u.startsWith("day") -> today.minusDays(n)
                u == "周" || u == "週" || u.startsWith("week") -> today.minusWeeks(n)
                else -> today.minusMonths(n)
            }.toString()
        }
        return null
    }

    fun urlDate(url: String, today: java.time.LocalDate): String? = D_URL.find(url.substringAfter("://").substringAfter('/', "").let { "/$it" })?.let { m ->
        runCatching { java.time.LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
            ?.takeIf { !it.isAfter(today.plusDays(1)) }?.toString()
    }

    /** 有日期的按新到旧排在前，没日期的保持原顺序排在后。 */
    fun newestFirstIso(hits: List<SearchHit>, today: java.time.LocalDate): List<SearchHit> =
        hits.withIndex().sortedWith(compareByDescending<IndexedValue<SearchHit>> { isoDate(it.value, today) ?: "" }.thenBy { it.index }).map { it.value }

    /** a request that needs the internet (news, weather, prices, "search …"). */
    private val NEEDS_WEB = Regex("(?i)新闻|新聞|头条|热搜|天气|天氣|气温|汇率|匯率|股价|股價|比分|最新|今天.*(发生|消息)|搜一下|搜索|搜搜|查一下.*(网|网上)|上网|联网|\\bnews\\b|weather|search the web|latest")

    fun needsWeb(text: String): Boolean = NEEDS_WEB.containsMatchIn(text)

    /** The tools that can reach the internet. */
    val NETWORK_TOOLS = setOf("web_search", "web_fetch", "browser", "web")
}

/** the notice shown when the user asks for something online that the current mode cannot reach. Pure. */
object NetworkHint {
    const val CHAT_MODE = "对话模式不能联网，可切到智能体"
    const val TOOLS_OFF = "联网工具都关了，模型上不了网"

    fun forRequest(text: String, agentMode: Boolean, online: Boolean): String? = when {
        !SearchText.needsWeb(text) -> null
        !agentMode -> CHAT_MODE
        !online -> TOOLS_OFF
        else -> null
    }
}
