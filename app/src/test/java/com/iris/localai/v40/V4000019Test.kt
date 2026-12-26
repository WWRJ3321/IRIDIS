package com.iris.localai.v40

import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.tools.ConfigView
import com.iris.localai.agent.tools.KbExtra
import com.iris.localai.agent.tools.KnowledgeSearch
import com.iris.localai.agent.tools.LegacyCalls
import com.iris.localai.agent.tools.ListTool
import com.iris.localai.agent.tools.SearchKnowledgeTool
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.RecommendedCatalog.Section
import com.iris.localai.data.UpdateNotes
import com.iris.localai.knowledge.KbBudget
import com.iris.localai.knowledge.KbChat
import com.iris.localai.knowledge.KbHit
import com.iris.localai.knowledge.KbPrompt
import com.iris.localai.knowledge.KnowledgeBase
import com.iris.localai.ui.v4.MiniGameStore
import com.iris.localai.ui.v4.MiniGames
import com.iris.localai.util.CtxMessage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.0 Beta4 第 1 包（4000019）：工坊小游戏、下载页只放对话模型、提示精简、知识库检索回到智能体。 */
class V4000019Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun tmp(): File = Files.createTempDirectory("v4019").toFile()
    private fun zh(key: String): String? = Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/values/strings.xml"))?.groupValues?.get(1)

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertEquals("4.0.0 Beta3", UpdateNotes.RELEASES[UpdateNotes.RELEASES.indexOfFirst { it.version == "4.0.0 Beta4" } + 1].version)
        assertTrue(Regex("versionCode = 40000(19|[2-9]\\d)").containsMatchIn(src("app/build.gradle.kts"))) // 第 2 包起 4000020+
        assertTrue(Regex("versionName = \"4\\.0\\.0 Beta[4-9]\"").containsMatchIn(src("app/build.gradle.kts")))
        assertFalse(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.any { it.text.contains("未测试") })
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            listOf("b404_n1", "b404_n4", "b404_mg", "b404_mg_small", "b404_dl_more", "b404_tool_kb", "b404_tool_kb_sub", "v4i_h7").forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) }
        }
        // 开屏要点最多 6 行，含小游戏
        val block = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt").substringAfter("val HIGHLIGHTS").substringBefore("\n    )")
        assertEquals(6, Regex("R\\.string\\.v4i_h\\d").findAll(block).count())
        assertTrue(block.contains("R.string.v4i_h9") && !block.contains("R.string.v4i_h7")) // Beta7：小游戏并进工坊那一行
    }

    // ---------------- 1. 小游戏 ----------------

    @Test fun systemPromptRules() {
        val s = MiniGames.SYSTEM
        assertTrue(s.startsWith("你是"))
        assertTrue(s.contains("# 规则"))
        listOf("一个完整的 HTML 文件", "不联网", "触屏", "竖屏", "只输出 HTML").forEach { assertTrue(it, s.contains(it)) }
        assertTrue(MiniGames.userPrompt(" 打地鼠 ").endsWith("打地鼠"))
        val r = MiniGames.revisePrompt("<html>x</html>", "慢一点")
        assertTrue(r.contains("<html>x</html>") && r.contains("慢一点"))
        assertTrue(MiniGames.revisePrompt("a".repeat(100_000), "x").length < 30_000)
    }

    @Test fun extractHtml() {
        val doc = "<!DOCTYPE html><html><head><title>打砖块</title></head><body><script>1</script></body></html>"
        assertEquals(doc, MiniGames.extractHtml("好的，下面是游戏：\n```html\n$doc\n```\n玩得开心"))
        assertEquals(doc, MiniGames.extractHtml("<think>想一想</think>$doc 说明文字"))
        assertEquals(doc, MiniGames.extractHtml("前言 $doc"))
        // 没闭合的代码块：取到末尾
        val cut = MiniGames.extractHtml("```html\n<!DOCTYPE html><html><body><script>var a=1")
        assertTrue(cut.startsWith("<!DOCTYPE html>") && !MiniGames.isComplete(cut))
        assertTrue(MiniGames.looksPlayable(cut))
        assertFalse(MiniGames.looksPlayable("抱歉，我不会写游戏"))
        assertTrue(MiniGames.isComplete(doc))
        assertFalse(MiniGames.isComplete("<html><body>"))
        assertEquals("", MiniGames.stripThink("<think>没想完"))
    }

    @Test fun mergeContinuation() {
        val first = "<!DOCTYPE html><html><body><script>var a=1;"
        val merged = MiniGames.merge(first, "```html\nvar b=2;</script></body></html>\n```")
        assertTrue(MiniGames.isComplete(merged))
        assertTrue(merged.contains("var a=1;") && merged.contains("var b=2;"))
        // 续写时整份重写：用重写的
        val whole = "<!DOCTYPE html><html><body>new</body></html>"
        assertEquals(whole, MiniGames.merge(first, "```html\n$whole\n```"))
    }

    @Test fun smallModelHint() {
        assertEquals(4.0, MiniGames.paramsB("Qwen3.5-4B-Q4_K_M")!!, 1e-9)
        assertEquals(1.7, MiniGames.paramsB("Spark-X2.6-1.7B-Q4_0.gguf")!!, 1e-9)
        assertEquals(2.0, MiniGames.paramsB("Gemma 4 E2B")!!, 1e-9)
        assertNull(MiniGames.paramsB("model-8bit"))
        assertTrue(MiniGames.isSmall("Spark X2.6 1.7B", 1_000_000_000L))
        assertFalse(MiniGames.isSmall("Qwen3.5-4B", 2_000_000_000L))
        assertTrue(MiniGames.isSmall("mystery", 2_000_000_000L))     // 看不出参数量：按 < 2.5 GB
        assertFalse(MiniGames.isSmall("mystery", 5_000_000_000L))
        assertFalse(MiniGames.isSmall("gpt 1B", 0L, remote = true))  // 外部模型不提示
    }

    @Test fun storage() {
        val dir = tmp()
        val st = MiniGameStore(dir)
        assertTrue(st.list().isEmpty())
        val a = st.save("<html>a</html>", "打砖块", "打砖块游戏", 1000L)
        assertEquals("g1000", a.id)
        val b = st.save("<html>b</html>", "贪吃蛇", "蛇", 1000L) // 同一毫秒：不覆盖
        assertEquals("g1001", b.id)
        assertEquals(listOf("g1001", "g1000"), st.list().map { it.id })
        assertTrue(st.rename("g1000", "新名字"))
        assertEquals("新名字", st.list().first { it.id == "g1000" }.title)
        // 让它改一下：覆盖同一个，保留创建时间
        val c = st.save("<html>a2</html>", "新名字", "打砖块游戏", 9999L, replaceId = "g1000")
        assertEquals("g1000", c.id); assertEquals(1000L, c.createdAt)
        assertEquals("<html>a2</html>", st.read("g1000"))
        assertTrue(st.delete("g1001"))
        assertEquals(listOf("g1000"), st.list().map { it.id })
        assertNull(st.read("../x")); assertFalse(st.delete("../x")); assertFalse(MiniGames.validId("g1/../x"))
        val m = MiniGames.Meta("g5", "名\"字", "描述\n两行", 5L)
        assertEquals(m, MiniGames.decode("g5", MiniGames.encode(m)))
        assertEquals("打砖块", MiniGames.titleFor("<title>打砖块</title>", "随便", "小游戏"))
        assertEquals("点星星得分的小游戏", MiniGames.titleFor("<html></html>", "点星星得分的小游戏。", "小游戏"))
        assertEquals("小游戏", MiniGames.titleFor("", "  ", "小游戏"))
        dir.deleteRecursively()
    }

    @Test fun bundledSamples() {
        MiniGames.SAMPLES.forEach { f ->
            val s = src("app/src/main/assets/games/$f")
            assertTrue(f, MiniGames.isComplete(s))
            assertTrue(f, s.contains("touch") || s.contains("pointer"))
            assertTrue(f, s.contains("viewport"))
            listOf("http://", "https://", "fetch(", "XMLHttpRequest", "localStorage").forEach { bad -> assertFalse("$f $bad", s.contains(bad)) }
            assertTrue(f, s.length < 8000)
        }
        // 全屏玩复用对话网页预览的沙箱（CSP 禁网络、无文件访问）
        val rv = src("app/src/main/java/com/iris/localai/ui/markdown/RichViews.kt")
        assertTrue(rv.contains("fun SandboxGameView") && rv.contains("HtmlSandbox.document(GameLoad.normalize(source), HtmlBlocks.Kind.HTML, allowImages = false)"))
        val scr = src("app/src/main/java/com/iris/localai/ui/v4/MiniGamesScreen.kt")
        assertTrue(scr.contains("BackHandler") && scr.contains("MiniGames.CONTINUE") && scr.contains("R.string.b404_mg_no_model"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/v4/Workshop.kt").contains("onOpenGames"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("Route.MINI_GAMES -> com.iris.localai.ui.v4.MiniGamesScreen"))
    }

    // ---------------- 2. 下载页只放对话模型 ----------------

    @Test fun downloadPageChatOnly() {
        assertEquals(listOf(Section.CHAT), RecommendedCatalog.SHOWN)
        assertEquals(listOf(Section.SPEECH, Section.TRANSLATE, Section.IMAGE, Section.EMBED), RecommendedCatalog.SHORTCUTS)
        // 其它分区的条目还在目录里（快捷入口的页面、知识库「嵌入模型」按 id 打开详情仍能下载）
        assertTrue(RecommendedCatalog.section(Section.EMBED).isNotEmpty())
        val main = src("app/src/main/java/com/iris/localai/ui/MainActivity.kt")
        listOf("Section.SPEECH -> Route.VOICE", "Section.TRANSLATE -> Route.TRANSLATE", "Section.IMAGE -> Route.IMAGEGEN", "Section.EMBED -> Route.KNOWLEDGE")
            .forEach { assertTrue(it, main.contains(it)) }
        val dl = src("app/src/main/java/com/iris/localai/ui/models/DownloadModelsScreen.kt")
        assertTrue(dl.contains("RecommendedCatalog.SHORTCUTS.forEachIndexed") && dl.contains("onOpenSection(sec)"))
    }

    // ---------------- 3. 提示精简 ----------------

    @Test fun shortNotices() {
        assertEquals("这个模型不支持思考", zh("chat_e3d835"))
        assertEquals("已切到智能体模式", zh("chat_338074"))
        listOf("chat_5e0b54", "chat_a29a4d", "chat_d4d648", "engine_e222fc", "engine_b8f9e9", "chat_24e46f", "cap352_incog_started").forEach { k ->
            val v = zh(k)!!.replace(Regex("%\\d\\$[sd]"), "")
            assertTrue("$k $v", v.length <= 18)
        }
        val consts = listOf(
            "app/src/main/java/com/iris/localai/util/io/BackgroundGuard.kt" to "STALL_NOTICE",
            "app/src/main/java/com/iris/localai/agent/tools/ScreenTool.kt" to "CHAT_NOTICE",
            "app/src/main/java/com/iris/localai/ui/chat/SendWhileBusy.kt" to "QUEUED_HINT",
            "app/src/main/java/com/iris/localai/components/Components.kt" to "MISSING_VOICE",
            "app/src/main/java/com/iris/localai/agent/web/WebSearch.kt" to "CHAT_MODE",
        )
        consts.forEach { (f, name) ->
            val v = Regex("const val $name = \"(.*?)\"").find(src(f))!!.groupValues[1]
            assertTrue("$name $v", v.length <= 18)
        }
        val banners = src("app/src/main/java/com/iris/localai/ui/chat/ChatBanners.kt")
        assertFalse(banners.contains("maxLines = 3") || banners.contains("maxLines = 4"))
    }

    // ---------------- 4. 知识库检索 ----------------

    @Test fun searchKnowledgeOfferedOnlyWhenKnowledgeOn() {
        val s = AgentSettings()
        assertTrue(AgentTools.enabled(s, false, false, knowledgeOn = true).any { it.name == "search_knowledge" })
        assertFalse(AgentTools.enabled(s, false, false, knowledgeOn = false).any { it.name == "search_knowledge" })
        // 设置里关掉也不给
        val off = s.copy(enabled = s.enabled + ("search_knowledge" to false))
        assertFalse(AgentTools.enabled(off, false, false, knowledgeOn = true).any { it.name == "search_knowledge" })
        assertEquals(SearchKnowledgeTool, AgentTools.byName("search_knowledge"))
        // 调用方把「应用知识库」开关一起算进 knowledgeOn
        listOf("ChatViewModel.kt", "ChatViewModelAgent.kt", "ChatViewModelMemory.kt").forEach { f ->
            val c = src("app/src/main/java/com/iris/localai/ui/chat/$f")
            assertTrue(f, c.contains("c.agent.knowledge.nonEmptyCached() && c.settings.current.knowledgeInChat"))
        }
        assertTrue(SearchKnowledgeTool.promptLine.contains("search_knowledge") && SearchKnowledgeTool.promptLine.contains("read"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/agent/AgentSettingsPage.kt").contains("+ AgentTools.onDemand"))
    }

    @Test fun legacyNamesMapToSearchKnowledge() {
        val args = JsonObject(mapOf("query" to JsonPrimitive("押金")))
        val (n, a) = LegacyCalls.translate("kb_search", args)!!
        assertEquals("search_knowledge", n); assertEquals("押金", (a["query"] as JsonPrimitive).content)
        assertEquals("search_knowledge", LegacyCalls.translate("kb_search", args, setOf("list", "search_knowledge"))!!.first)
        // 这一轮没有 search_knowledge（知识库空 / 开关关）：退回 list(config/knowledge)
        val (n2, a2) = LegacyCalls.translate("kb_search", args, setOf("list", "read"))!!
        assertEquals("list", n2); assertEquals("config/knowledge", (a2["path"] as JsonPrimitive).content)
        assertTrue(src("app/src/main/java/com/iris/localai/agent/core/AgentLoop.kt").contains("LegacyCalls.translate(call.name.trim().lowercase(), call.args, avail)"))
    }

    @Test fun listWithLiteralHitsAlsoAddsKnowledgePassages() {
        val r = tmp()
        val ws = File(r, "workspace").apply { mkdirs() }
        val kdir = File(r, "config/knowledge").apply { mkdirs() }
        File(kdir, "合同.md").writeText("第一条\n押金 3000 元，退房后七天内退还\n")
        val view = ConfigView(r, { mapOf("knowledge" to kdir) })
        val hits = (1..5).map { KbHit("合同.md", "押金相关段落$it", 5.0 - it, it) }
        val env = ToolEnv(WorkspaceSandbox(ws), UndoStore(File(r, ".undo")), config = view, knowledge = KnowledgeSearch { _, n -> hits.take(n) })
        val out = ListTool.run(JsonObject(mapOf("path" to JsonPrimitive("config/knowledge"), "contains" to JsonPrimitive("押金"))), env)
        assertTrue(out.ok)
        assertTrue(out.output, out.output.contains("押金 3000 元"))           // 逐字命中
        assertTrue(out.output, out.output.contains("Related passages from config/knowledge"))
        assertTrue(out.output.contains("押金相关段落1") && !out.output.contains("押金相关段落4")) // 最多 3 段
        // 工具本身：search_knowledge 带出处
        val sk = SearchKnowledgeTool.run(JsonObject(mapOf("query" to JsonPrimitive("押金"))), env)
        assertTrue(sk.ok && sk.output.contains("合同"))
        assertEquals("1. a\n2. b", KbExtra.passages("1. a\n2. b\n3. c", 2))
        r.deleteRecursively()
    }

    @Test fun chatModeInjectionStillReachesThePrompt() {
        // 普通对话：prepareKnowledge 的同一条路径（KbBudget → KbChat.hits → KbPrompt.injected/inject → KbChat.attachAll）
        val r = tmp()
        val kb = KnowledgeBase({ r }, File(r, "idx/kb.json"))
        assertNotNull(kb.add("租房合同.md", "租房合同：月租金 3500 元，押一付三。押金在退房验收后七天内退还到原账户。".toByteArray()))
        kb.add("菜谱.md", "番茄炒蛋：鸡蛋三个，番茄两个，盐少许。".toByteArray())
        kb.refresh()
        for (nCtx in listOf(2048, 4096, 8192)) {
            val (room, exclude) = KbBudget.plan(listOf("u1"), emptyMap(), "u1", nCtx)
            val maxChars = minOf(KbPrompt.INJECT_CHARS, KbBudget.charsFor(room))
            val hits = KbPrompt.injected(KbChat.hits(kb, "押金什么时候退还", null, emptyList(), maxChars, exclude), maxChars)
            assertTrue("nCtx=$nCtx", hits.isNotEmpty())
            assertEquals("租房合同.md", hits.first().file)
            val block = KbPrompt.inject(hits, maxChars)
            val msgs = KbChat.attachAll(listOf(CtxMessage("u1", "user", "押金什么时候退还")), mapOf("u1" to block))
            assertTrue(msgs.single().content.startsWith("<knowledge>") && msgs.single().content.contains("七天"))
        }
        r.deleteRecursively()
    }
}
