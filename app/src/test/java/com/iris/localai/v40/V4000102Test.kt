package com.iris.localai.v40

import com.iris.localai.agent.core.AgentCallbacks
import com.iris.localai.agent.core.AgentLoop
import com.iris.localai.agent.core.AgentModel
import com.iris.localai.agent.core.AgentStep
import com.iris.localai.agent.core.ModelTurn
import com.iris.localai.agent.core.Permission
import com.iris.localai.agent.core.StepStatus
import com.iris.localai.agent.core.ToolCall
import com.iris.localai.agent.core.UserDecision
import com.iris.localai.agent.tools.AgentTool
import com.iris.localai.agent.tools.EditTool
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.tools.WriteTool
import com.iris.localai.agent.web.PagePreview
import com.iris.localai.agent.web.PreviewReport
import com.iris.localai.agent.web.WebVerify
import com.iris.localai.agent.web.WriteProgress
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.engine.PromptMessage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.1 第2包：写完网页自动试运行、报错交回模型修；写文件时显示进度。 */
class V4000102Test {
    private lateinit var tmp: File

    @Before fun setUp() { tmp = Files.createTempDirectory("iris4000102").toFile() }
    @After fun tearDown() { tmp.deleteRecursively() }

    private class Model(private val turns: List<String>) : AgentModel {
        private var i = 0
        val seen = ArrayList<List<PromptMessage>>()
        override suspend fun complete(messages: List<PromptMessage>, onText: (String) -> Unit): ModelTurn {
            seen += messages
            return ModelTurn(turns.getOrElse(i++) { "完成。" })
        }
    }

    private class Cb : AgentCallbacks {
        var steps: List<AgentStep> = emptyList()
        override suspend fun confirm(tool: AgentTool, call: ToolCall): UserDecision = UserDecision.ALLOW_ONCE
        override fun onSteps(steps: List<AgentStep>) { this.steps = steps }
    }

    /** 按文件内容决定报错：含 BUG 就报一条。 */
    private class FakePreview : PagePreview {
        val checked = ArrayList<String>()
        override fun check(entry: File, root: File): PreviewReport {
            checked += entry.relativeTo(root).invariantSeparatorsPath
            val all = root.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
            return PreviewReport(true, if ("BUG" in all) listOf("index.html:3 Uncaught ReferenceError: BUG is not defined") else emptyList())
        }
    }

    private fun env(p: PagePreview?) = ToolEnv(WorkspaceSandbox(File(tmp, "ws")), UndoStore(File(tmp, "undo")), preview = p)
    private fun write(path: String, content: String) =
        "```tool\n{\"tool\": \"write\", \"args\": {\"path\": \"$path\", \"content\": \"$content\"}}\n```"
    private fun edit(path: String, old: String, new: String) =
        "```tool\n{\"tool\": \"edit\", \"args\": {\"path\": \"$path\", \"old\": \"$old\", \"new\": \"$new\"}}\n```"

    @Test fun errorsGoBackToTheModelThenItFinishes() = runBlocking {
        val pv = FakePreview()
        val m = Model(listOf(write("game/index.html", "<script>\\nBUG()\\n</script>"), "写好了。", edit("game/index.html", "BUG()", "ok()"), "修好了：改了函数名。"))
        val cb = Cb()
        val out = AgentLoop(m, listOf(WriteTool, EditTool), { Permission.ALLOW }, env(pv), cb).run(listOf(PromptMessage(PromptMessage.USER, "写个小游戏")))
        assertEquals(listOf("game/index.html", "game/index.html"), pv.checked)
        // 第一次试运行的报错交给了模型
        val fix = m.seen[2].last().content
        assertTrue(fix, "BUG is not defined" in fix && "game/index.html" in fix)
        val previews = cb.steps.filter { it.tool == WebVerify.STEP_TOOL }
        assertEquals(2, previews.size)
        assertEquals(StepStatus.ERROR, previews[0].status)
        assertTrue(previews[0].result, "修复中" in previews[0].result)
        assertTrue(previews[0].files.isEmpty())
        assertEquals(StepStatus.OK, previews[1].status)
        assertEquals(listOf("game/index.html"), previews[1].files)
        assertTrue(out.finalText, out.finalText.startsWith("修好了"))
    }

    @Test fun givesUpAfterThreeRoundsAndSaysSo() = runBlocking {
        val pv = FakePreview()
        val turns = mutableListOf(write("index.html", "BUG"), "好了。")
        repeat(WebVerify.MAX_FIXES) { turns += write("index.html", "BUG again $it"); turns += "再试。" }
        val cb = Cb()
        val out = AgentLoop(Model(turns), listOf(WriteTool), { Permission.ALLOW }, env(pv), cb).run(listOf(PromptMessage(PromptMessage.USER, "写")))
        assertEquals(WebVerify.MAX_FIXES + 1, pv.checked.size)
        assertTrue(out.finalText, "还有 1 个报错没修好" in out.finalText)
        val last = cb.steps.last { it.tool == WebVerify.STEP_TOOL }
        assertTrue(last.result, last.result.startsWith("还有"))
        assertEquals(listOf("index.html"), last.files)
    }

    @Test fun noPreviewWithoutWebFilesOrWithoutBacking() = runBlocking {
        val pv = FakePreview()
        AgentLoop(Model(listOf(write("notes.txt", "x"), "好。")), listOf(WriteTool), { Permission.ALLOW }, env(pv), Cb())
            .run(listOf(PromptMessage(PromptMessage.USER, "记")))
        assertTrue(pv.checked.isEmpty())
        val cb = Cb()
        AgentLoop(Model(listOf(write("index.html", "BUG"), "好。")), listOf(WriteTool), { Permission.ALLOW }, env(null), cb)
            .run(listOf(PromptMessage(PromptMessage.USER, "写")))
        assertTrue(cb.steps.none { it.tool == WebVerify.STEP_TOOL })
    }

    @Test fun entryPage() {
        val files = setOf("index.html", "game/index.html", "game/js/app.js", "a.html")
        val ex: (String) -> Boolean = { it in files }
        assertEquals("a.html", WebVerify.entryFor(listOf("game/js/app.js", "a.html"), ex))
        assertEquals("game/index.html", WebVerify.entryFor(listOf("game/js/app.js"), ex))
        assertEquals("index.html", WebVerify.entryFor(listOf("style.css"), ex))
        assertNull(WebVerify.entryFor(listOf("x/y.js"), { false }))
        assertTrue(WebVerify.isWebFile("a/B.HTML") && WebVerify.isWebFile("m.mjs"))
        assertFalse(WebVerify.isWebFile("notes.txt") || WebVerify.isWebFile("html"))
    }

    @Test fun errorLinesAndCap() {
        assertEquals("js/app.js:42 Uncaught ReferenceError: x is not defined",
            WebVerify.errorLine("Uncaught ReferenceError: x is not defined", 42, "https://${WebVerify.HOST}/js/app.js?v=1"))
        assertEquals("第 3 行 boom", WebVerify.errorLine("boom", 3, ""))
        val many = (1..8).map { "e$it" } + "e1" + " "
        val c = WebVerify.clean(many)
        assertEquals(WebVerify.MAX_ERRORS + 1, c.size)
        assertEquals("另有 3 条报错", c.last())
    }

    @Test fun writeProgressFromHiddenCall() {
        assertEquals("正在写 index.html · 第 3 行…",
            WriteProgress.of("```tool\n{\"tool\": \"write\", \"args\": {\"path\": \"game/index.html\", \"content\": \"<html>\\n<body>\\n<p>"))
        assertEquals("正在写 a.js…", WriteProgress.of("{\"name\": \"write_file\", \"arguments\": {\"path\": \"a.js\""))
        assertEquals("正在改 b.css · 第 2 行…", WriteProgress.of("<function=edit>\n<parameter=path>\nb.css\n</parameter>\n<parameter=new>\na{}\nb{}"))
        assertNull(WriteProgress.of("```tool\n{\"tool\": \"web\", \"args\": {\"q\": \"x\""))
    }
}
