package com.iris.localai.v37

import com.iris.localai.agent.core.AgentCallbacks
import com.iris.localai.agent.core.AgentLoop
import com.iris.localai.agent.core.AgentModel
import com.iris.localai.agent.core.AgentOutput
import com.iris.localai.agent.core.AgentPrompt
import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.core.AgentStep
import com.iris.localai.agent.core.AgentStop
import com.iris.localai.agent.core.ModelTurn
import com.iris.localai.agent.core.ToolCall
import com.iris.localai.agent.core.UserDecision
import com.iris.localai.agent.core.WorkspaceNotes
import com.iris.localai.agent.tools.AgentTool
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.tools.ReadTool
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import com.iris.localai.prompts.PromptKey
import com.iris.localai.prompts.Prompts
import com.iris.localai.util.TokenEstimator
import com.iris.localai.agent.tools.FetchResult
import com.iris.localai.agent.tools.WebFetcher
import com.iris.localai.agent.web.WebSearchTool
import com.iris.localai.agent.web.BrowserSearch
import com.iris.localai.agent.web.Fresh
import com.iris.localai.agent.web.SearchHit
import com.iris.localai.agent.web.SearchText
import com.iris.localai.ui.markdown.InlineParser
import com.iris.localai.ui.markdown.MdInline
import com.iris.localai.ui.markdown.ShortLink
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 3.7.1 第二包（3070102，RJ 12-17 22:24 录屏：只说「你好」，模型连读工作区 ATRI.txt 到 8 步上限）：
 * 文件名清单不在用户消息上、规则「打招呼不调工具」+ 反例、read 进度提示、提示词精简、步数默认 8 的来源。
 */
class V3070102Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun args(vararg kv: Pair<String, Any>) = JsonObject(kv.associate { it.first to (it.second.let { v -> if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }) })
    private fun tools() = AgentSettings().let { s -> AgentTools.all.filter { s.isEnabled(it) } }

    @Test fun listingGoesToSystemNotUserMessage() {
        val sys = AgentPrompt.build(tools())
        val msgs = listOf(PromptMessage(PromptMessage.SYSTEM, sys), PromptMessage(PromptMessage.USER, "你好"))
        val full = WorkspaceNotes.full(listOf("ATRI.txt", "notes/a.md"))
        assertTrue(full.startsWith(WorkspaceNotes.HEAD))
        assertTrue(WorkspaceNotes.HEAD.contains("仅供参考") && WorkspaceNotes.HEAD.contains("用户没提到就不要读"))
        val out = WorkspaceNotes.apply(msgs, full)
        assertEquals("你好", out[1].content)
        assertFalse(out[1].content.contains("ATRI"))
        assertTrue(out[0].content.endsWith(full))
        // 判断能否接着上一轮：去掉清单段后与新建的系统提示逐字相同；重复放不会叠两份
        assertEquals(sys, WorkspaceNotes.baseSystem(out[0].content))
        val again = WorkspaceNotes.apply(out, WorkspaceNotes.full(listOf("ATRI.txt")))
        assertEquals(1, Regex(Regex.escape(WorkspaceNotes.HEAD)).findAll(again[0].content).count())
        assertEquals(sys, WorkspaceNotes.baseSystem(sys))
        // 接着上一轮：变化是单独标注的一段，在用户的话前面，用户的话在最后
        val diff = WorkspaceNotes.diff(listOf("a.md"), listOf("a.md", "b.md"))!!
        val d = WorkspaceNotes.apply(msgs, diff)
        assertEquals(sys, d[0].content)
        assertTrue(d[1].content.startsWith(WorkspaceNotes.CHANGED)); assertTrue(d[1].content.endsWith("你好"))
        assertTrue(WorkspaceNotes.CHANGED.contains("不是用户的话"))
        assertEquals(msgs, WorkspaceNotes.apply(msgs, null))
        // App 里的接法
        val vm = src("ui/chat/ChatViewModelAgent.kt")
        assertTrue(vm.contains("WorkspaceNotes.apply(runBase0, wsNote)"))
        assertFalse(vm.contains("WorkspaceNotes.append("))
        assertTrue(vm.contains("WorkspaceNotes.baseSystem(t.messages.firstOrNull()?.content)"))
        assertFalse(src("agent/core/AgentLoop.kt").contains("newest user message lists"))
    }

    @Test fun listingCappedAt20() {
        assertEquals(20, WorkspaceNotes.MAX_LINES)
        val names = (1..50).map { "f%02d.md".format(it) }
        val full = WorkspaceNotes.full(names)
        assertEquals(22, full.lines().size)
        assertTrue(full.endsWith("…还有 30 个"))
        assertFalse(full.contains("要内容先 read"))
    }

    @Test fun greetingRuleAndCounterExample() {
        val rules = Prompts.builtin(PromptKey.AGENT_RULES)
        assertTrue(rules.contains("Greetings, small talk, general questions") && rules.contains("NO tool block"))
        assertTrue(rules.contains("Use a tool only when the user mentions files, the workspace, memory or the knowledge base"))
        assertTrue(rules.contains("list / read first") && rules.contains("never invent contents"))
        for (style in AgentPrompt.CallStyle.entries) {
            val p = AgentPrompt.build(tools(), style = style)
            assertTrue(p, p.contains("你好 → 你好！有什么可以帮你？"))
            // 示例只留两条：一个真实调用 + 「你好」反例
            assertEquals(1, Regex(if (style == AgentPrompt.CallStyle.QWEN) "<tool_call>" else "```tool").findAll(p).count())
            assertFalse(p.contains("# Workspace"))
            assertTrue(p.contains("config/ is read-only"))
            assertEquals(1, Regex("config/ is read-only").findAll(p).count())
        }
        // 用户改写过规则时反例仍在（写在调用格式段里）
        Prompts.overrides = mapOf(PromptKey.AGENT_RULES.id to "- 我的规则")
        try { assertTrue(AgentPrompt.build(tools()).contains("你好 → ")) } finally { Prompts.overrides = emptyMap() }
    }

    @Test fun promptShorterThanFirstBuild() {
        // e7764c32 实测（FENCE、默认工具、无技能/记忆）：系统提示 745 估算 token；本包要更短；清单 50 个文件也有上限
        val p = AgentPrompt.build(tools())
        val t = TokenEstimator.estimate(p)
        assertTrue("prompt ~$t tok", t < 745)
        val list = WorkspaceNotes.full((1..50).map { "资料/文档%02d.pdf".format(it) })
        assertTrue(TokenEstimator.estimate(list) < 200)
    }

    private object Cb : AgentCallbacks {
        override suspend fun confirm(tool: AgentTool, call: ToolCall) = UserDecision.ALLOW_ONCE
        override fun onSteps(steps: List<AgentStep>) {}
    }

    @Test fun helloRunsNoToolAndModelSeesPlainUserTurn() = runBlocking {
        val ws = Files.createTempDirectory("v3712").toFile()
        File(ws, "ATRI.txt").writeText((1..500).joinToString("\n") { "第 $it 行" })
        val sb = WorkspaceSandbox(ws)
        var seen: List<PromptMessage> = emptyList()
        val model = object : AgentModel {
            override suspend fun complete(messages: List<PromptMessage>, onText: (String) -> Unit): ModelTurn { seen = messages; return ModelTurn("你好！有什么可以帮你？") }
        }
        val base = WorkspaceNotes.apply(listOf(PromptMessage(PromptMessage.SYSTEM, AgentPrompt.build(tools())), PromptMessage(PromptMessage.USER, "你好")),
            WorkspaceNotes.full(WorkspaceNotes.snapshot(sb)))
        val s = AgentSettings()
        val o = AgentLoop(model, tools(), { s.permission(it) }, ToolEnv(sb, UndoStore(File(ws, ".u"))), Cb).run(base)
        assertEquals(AgentStop.DONE, o.stop); assertTrue(o.steps.isEmpty())
        assertEquals("你好", seen.last().content)
        assertTrue(seen.first().content.contains("ATRI.txt"))
    }

    @Test fun readTellsProgressAndStopsPaging() {
        val ws = Files.createTempDirectory("v3712r").toFile()
        // 8k 窗口：工具结果额度 900（与录屏同一档）
        assertEquals(900, AgentOutput.toolTokens(8192))
        File(ws, "ATRI.txt").writeText((1..11665).joinToString("\n") { "亚托莉：我是高性能的机器人哦。第 $it 行" })
        File(ws, "short.txt").writeText("a\nb\nc")
        val env = ToolEnv(WorkspaceSandbox(ws), UndoStore(File(ws, ".u")), outputTokens = AgentOutput.toolTokens(8192))
        val r1 = ReadTool.run(args("path" to "ATRI.txt"), env)
        val to1 = Regex("已读到第 (\\d+) 行").find(r1.output)!!.groupValues[1].toInt()
        assertTrue(r1.output, r1.output.contains("文件共 11665 行，已读到第 $to1 行"))
        assertTrue(r1.output.contains("offset=${to1 + 1}") && r1.output.contains("告诉用户只读了一部分"))
        assertFalse(r1.output.contains("已经读了这个文件"))
        val r2 = ReadTool.run(args("path" to "ATRI.txt", "offset" to to1 + 1), env)
        assertTrue(r2.output, r2.output.contains("这次回复已经读了这个文件 2 段"))
        assertTrue(r2.output.contains("用户没有要求读完全文就不要再往下翻") && r2.output.contains("全文太长时请告诉用户只读了一部分"))
        assertTrue(r2.output.contains("共 11665 行"))
        // 读完整的小文件不加提示；新的一次回复（新 ToolEnv）重新计数
        assertFalse(ReadTool.run(args("path" to "short.txt"), env).output.contains("文件共"))
        val env2 = ToolEnv(WorkspaceSandbox(ws), UndoStore(File(ws, ".u")), outputTokens = 900)
        assertFalse(ReadTool.run(args("path" to "ATRI.txt"), env2).output.contains("已经读了这个文件"))
    }

    @Test fun stepLimitDefaultIsEight() {
        // 录屏里的「8 步」= 默认值：DEFAULT_MAX_STEPS 自 2.1.0 起就是 8，3.6.3 只加了滑块最右「无限」（21），本包不改
        assertEquals(8, AgentSettings().maxSteps)
        assertEquals(8, AgentSettings().stepLimit)
        assertEquals(21, AgentSettings.UNLIMITED)
        assertEquals(Int.MAX_VALUE, AgentSettings(maxSteps = AgentSettings.UNLIMITED).stepLimit)
    }

    @Test fun stringsAndVersion() {
        for (l in LANGS) for (k in listOf("b371_n4", "b371_n5")) assertTrue("$l $k", file("src/main/res/$l/strings.xml").readText().contains("name=\"$k\""))
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070102)
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.1" } // 3.7.2 起不再是第一条
        assertEquals("3.7.1", r.version); assertEquals(5, r.items.size)
        for (i in 3..4) for (bad in listOf("WorkspaceNotes", "token", "prompt", "ATRI", "qdr", "Fresh", "URL")) assertFalse(bad, r.items[i].text.contains(bad))
        assertTrue(File("CHANGELOG.md").let { if (it.exists()) it else File("../CHANGELOG.md") }.readText().contains("3070102"))
    }

    // ---------------------------------------------------------------- 今日新闻 / 日期（RJ 12-17 真机：搜出几个月前的旧闻）

    @Test fun systemPromptHasTodayLine() {
        val now = ZonedDateTime.of(2026, 12, 17, 22, 45, 0, 0, ZoneId.of("Asia/Hong_Kong"))
        assertEquals("Today: 2026-12-17 Thursday, Asia/Hong_Kong (UTC+08:00)", AgentPrompt.todayLine(now))
        val p = AgentPrompt.build(tools(), today = now)
        assertTrue(p, p.contains("Today: 2026-12-17 Thursday, Asia/Hong_Kong (UTC+08:00)"))
        // 不含钟点：同一天不同时间逐字相同（KV 缓存）
        assertEquals(p, AgentPrompt.build(tools(), today = now.withHour(8)))
        assertTrue(AgentPrompt.build(tools()).contains("Today: "))
        assertFalse(AgentPrompt.build(tools(), today = null).contains("Today: "))
    }

    @Test fun freshnessWordsAndBackendParams() {
        assertEquals(Fresh.DAY, Fresh.of("今日新闻")); assertEquals(Fresh.DAY, Fresh.of("今天 香港 天气")); assertEquals(Fresh.DAY, Fresh.of("what happened today"))
        assertEquals(Fresh.WEEK, Fresh.of("最新 iPhone 价格")); assertEquals(Fresh.WEEK, Fresh.of("最近的新闻")); assertEquals(Fresh.WEEK, Fresh.of("tech news"))
        assertNull(Fresh.of("三体 作者")); assertNull(Fresh.of("newspaper history".replace("newspaper", "报纸")))
        assertTrue(BrowserSearch.googleUrl("今日新闻", "zh-CN", true, Fresh.DAY).endsWith("&tbm=nws&tbs=qdr:d"))
        assertTrue(BrowserSearch.bingUrl("x", "zh-CN", Fresh.WEEK).endsWith("&filters=ex1%3a%22ez2%22"))
        assertTrue(SearchText.rssUrl("x", true, Fresh.DAY).endsWith("&qft=interval%3d%227%22"))
        assertTrue(SearchText.rssUrl("x", false, Fresh.DAY).endsWith("&filters=ex1%3a%22ez1%22"))
        assertTrue(SearchText.htmlUrl("x", Fresh.WEEK).endsWith("&filters=ex1%3a%22ez2%22"))
        assertTrue(SearchText.ddgUrl("x", Fresh.DAY).endsWith("&df=d"))
        assertTrue(SearchText.searxApi("https://s.org", "x", Fresh.WEEK)!!.endsWith("&time_range=week"))
        // 不带过滤时与原来逐字相同
        assertEquals("https://www.bing.com/search?q=a+b&setlang=zh-CN", BrowserSearch.bingUrl("a b", "zh-CN"))
        assertEquals("https://lite.duckduckgo.com/lite/?q=x", SearchText.ddgUrl("x"))
        // 后端不认 / 过滤后没结果：「今天」类把日期拼进搜索词
        val d = LocalDate.of(2026, 12, 17)
        assertEquals("今日新闻 2026年12月17日", Fresh.dated("今日新闻", Fresh.DAY, d))
        assertEquals("最新 x", Fresh.dated("最新 x", Fresh.WEEK, d))
    }

    @Test fun hitDatesNormalized() {
        val d = LocalDate.of(2026, 12, 17)
        assertEquals("2026-11-30", SearchText.isoDate(SearchHit("t", "https://finance.sina.com.cn/wm/2026-11-30/doc-inkappwy7905214.shtml", "s"), d))
        assertEquals("2026-10-16", SearchText.isoDate(SearchHit("t", "https://a.com", "s", date = "16 Oct 2026"), d))
        assertEquals("2026-06-04", SearchText.isoDate(SearchHit("t", "https://a.com", "2026年6月4日 — 某某发布会"), d))
        assertEquals("2026-12-17", SearchText.isoDate(SearchHit("t", "https://a.com", "s", date = "3 小时前"), d))
        assertEquals("2026-12-15", SearchText.isoDate(SearchHit("t", "https://a.com", "s", date = "2 days ago"), d))
        assertEquals("2026-12-16", SearchText.isoDate(SearchHit("t", "https://a.com", "s", date = "昨天"), d))
        assertEquals("2025-05-12", SearchText.isoDate(SearchHit("t", "https://n.com/2025/05/12/story", "s"), d))
        assertEquals("2026-01-25", SearchText.isoDate(SearchHit("t", "https://a.com", "s", date = "Jan 25, 2026"), d))
        assertNull(SearchText.isoDate(SearchHit("t", "https://a.com/x", "没有日期"), d))
        val sorted = SearchText.newestFirstIso(listOf(
            SearchHit("old", "https://a.com/2025-05-12/x", ""), SearchHit("none", "https://b.com", ""), SearchHit("new", "https://c.com/2026-12-17/x", "")), d)
        assertEquals(listOf("new", "old", "none"), sorted.map { it.title })
    }

    @Test fun webToolFiltersDatesAndWarns() {
        val ws = Files.createTempDirectory("v3712w").toFile()
        val urls = ArrayList<String>()
        val rss = "<rss><channel><item><title>旧闻一则</title><link>https://finance.sina.com.cn/wm/2026-11-30/doc-inkappwy7905214.shtml</link>" +
            "<description>摘要</description><pubDate>Mon, 30 Nov 2026 08:00:00 GMT</pubDate></item>" +
            "<item><title>今天的事</title><link>https://news.example.com/a</link><description>摘要2</description><pubDate>Thu, 17 Dec 2026 01:00:00 GMT</pubDate></item></channel></rss>"
        val f = object : WebFetcher {
            override fun fetch(url: String): FetchResult { urls += url; return FetchResult(200, "application/rss+xml", rss, url) }
        }
        val env = ToolEnv(WorkspaceSandbox(ws), UndoStore(File(ws, ".u")), fetcher = f, zone = { ZoneId.of("Asia/Hong_Kong") })
        val r = WebSearchTool.run(args("query" to "今日新闻"), env)
        assertTrue(r.output, r.ok)
        assertTrue(urls.toString(), urls.first().contains("&qft=interval%3d%227%22"))
        assertTrue(r.output, r.output.contains("(2026-11-30)") || r.output.contains(", 2026-11-30)"))
        val today = LocalDate.now(ZoneId.of("Asia/Hong_Kong"))
        assertTrue(r.output, r.output.trimEnd().endsWith(SearchText.staleNote(today)))
        assertTrue(r.output.contains("今天是 $today（星期") && r.output.contains("不要当成今日新闻"))
        assertTrue(r.output.contains("never pasting bare URLs") && r.output.contains("不要贴整串网址"))
        // 没有时效词：不加过滤
        urls.clear(); WebSearchTool.run(args("query" to "三体 作者"), env)
        assertTrue(urls.toString(), urls.none { it.contains("qft=") || it.contains("filters=") })
    }

    // ---------------------------------------------------------------- 裸网址显示成短链接

    @Test fun bareUrlsBecomeShortLinks() {
        assertEquals("sina.com.cn", ShortLink.label("https://finance.sina.com.cn/wm/2026-11-30/doc-inkappwy7905214.shtml"))
        assertEquals("bbc.co.uk", ShortLink.label("https://www.bbc.co.uk/news/x"))
        assertEquals("github.com", ShortLink.label("https://github.com/WWRJ3321/IRIDIS"))
        assertEquals("example.com", ShortLink.label("http://user@a.b.example.com:8080/x?y#z"))
        val url = "https://finance.sina.com.cn/wm/2026-11-30/doc-inkappwy7905214.shtml"
        val nodes = InlineParser.parse("来源：$url。另见 [新浪财经]($url) 和 <https://a.com/x>")
        val links = nodes.filterIsInstance<MdInline.Link>()
        assertEquals(listOf("sina.com.cn", "新浪财经", "https://a.com/x"), links.map { it.text })
        assertTrue(links.take(2).all { it.url == url })
        // 句号留在正文里
        assertTrue(nodes.filterIsInstance<MdInline.Text>().any { it.text.startsWith("。") })
        // 代码里的网址不动；角标不受影响
        assertTrue(InlineParser.parse("`curl $url`").single() is MdInline.Code)
        assertEquals(MdInline.Link("1", url), InlineParser.parse("[1]($url)").single())
        // 英文句末标点、下划线网址
        assertEquals("https://a.com/x_y_z", InlineParser.parse("see https://a.com/x_y_z.").filterIsInstance<MdInline.Link>().single().url)
    }
}
