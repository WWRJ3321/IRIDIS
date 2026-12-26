package com.iris.localai.v37

import com.iris.localai.agent.core.AgentCallbacks
import com.iris.localai.agent.core.AgentLoop
import com.iris.localai.agent.core.AgentModel
import com.iris.localai.agent.core.AgentPrompt
import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.core.AgentStep
import com.iris.localai.agent.core.ModelTurn
import com.iris.localai.agent.core.Permission
import com.iris.localai.agent.core.StepStatus
import com.iris.localai.agent.core.ToolCall
import com.iris.localai.agent.core.ToolCallParser
import com.iris.localai.agent.core.ToolImages
import com.iris.localai.agent.core.UserDecision
import com.iris.localai.agent.core.WorkspaceNotes
import com.iris.localai.agent.tools.AgentPaths
import com.iris.localai.agent.tools.AgentTool
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.tools.CalculatorTool
import com.iris.localai.agent.tools.ConfigView
import com.iris.localai.agent.tools.EditTool
import com.iris.localai.agent.tools.LegacyCalls
import com.iris.localai.agent.tools.ListTool
import com.iris.localai.agent.tools.ReadTool
import com.iris.localai.agent.tools.TidyTool
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.tools.WebDownloader
import com.iris.localai.agent.tools.WebTool
import com.iris.localai.agent.tools.WriteTool
import com.iris.localai.agent.workspace.IridisLayout
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import kotlinx.coroutines.runBlocking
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

/**
 * 3.7.1 第一包（3070101）：工具拆开版 11 个（list/read/write/edit/tidy/web…）、旧工具名别名、路径可见性、
 * tidy 撤销、提示词不含占位 + 工作区清单、下载/IRIDIS 第三版布局迁移（重名不覆盖）。
 */
class V3070101Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    private fun tmp(): File = Files.createTempDirectory("v371").toFile()
    private fun args(vararg kv: Pair<String, String>) = JsonObject(kv.associate { it.first to JsonPrimitive(it.second) })

    /** 下载/IRIDIS 模拟：root/workspace 是沙箱，root/config/... 是配置。 */
    private class Fx(val root: File, memoryText: Map<String, String> = mapOf("USER.md" to "关于用户：喜欢猫", "MEMORY.md" to "")) {
        val ws = File(root, "workspace").apply { mkdirs() }
        val sandbox = WorkspaceSandbox(ws)
        val undo = UndoStore(File(root, ".undo-test"))
        val cfg = File(root, "config").apply { mkdirs() }
        val view = ConfigView(root, {
            mapOf("knowledge" to File(cfg, "knowledge"), "characters" to File(cfg, "characters"), "skills" to File(cfg, "skills"), "memory" to File(cfg, "memory"))
        }, { memoryText })
        fun env(vision: Boolean = false, dl: WebDownloader? = null) = ToolEnv(sandbox, undo, config = view, vision = vision, downloader = dl)
    }

    // ---------------------------------------------------------------- 1 数据结构迁移

    @Test fun layoutV3MigrationRenamesConflicts() {
        val root = tmp()
        File(root, "skills/daily").mkdirs(); File(root, "skills/daily/SKILL.md").writeText("new")
        File(root, "knowledge").mkdirs(); File(root, "knowledge/k.md").writeText("退货七天")
        File(root, "characters/c1").mkdirs(); File(root, "characters/c1/card.json").writeText("{}")
        File(root, "config").mkdirs(); File(root, "config/backup-1.zip").writeText("zip"); File(root, "config/log.txt").writeText("log")
        // 新位置已有同名：不覆盖，加「（迁移）」
        File(root, "config/skills/daily").mkdirs(); File(root, "config/skills/daily/SKILL.md").writeText("old")
        File(root, "backup").mkdirs(); File(root, "backup/log.txt").writeText("older log")
        assertFalse(IridisLayout.isV3(root))
        assertEquals(root, IridisLayout.configRoot(root))
        val r = IridisLayout.migrate(root)
        assertTrue(r.failed.toString(), r.ok)
        assertTrue(r.renamed >= 2)
        assertEquals("old", File(root, "config/skills/daily/SKILL.md").readText())
        assertEquals("new", File(root, "config/skills/daily（迁移）/SKILL.md").readText())
        assertEquals("退货七天", File(root, "config/knowledge/k.md").readText())
        assertTrue(File(root, "config/characters/c1/card.json").isFile)
        assertEquals("zip", File(root, "backup/backup-1.zip").readText())
        assertEquals("older log", File(root, "backup/log.txt").readText())
        assertEquals("log", File(root, "backup/log（迁移）.txt").readText())
        assertFalse(File(root, "skills").exists()); assertFalse(File(root, "knowledge").exists())
        // 标记写上前仍按旧路径；写上后 config/
        assertTrue(IridisLayout.writeMarker(root))
        assertEquals(File(root, "config"), IridisLayout.configRoot(root))
        assertEquals(File(root, "backup"), IridisLayout.backupDir(root))
        // 再跑一次什么都不动
        assertEquals(0, IridisLayout.migrate(root).moved)
    }

    @Test fun memoryMovesOnlyWhenSharedAndKeepsBoth() {
        val root = tmp(); val priv = File(tmp(), "memory").apply { mkdirs() }
        File(priv, "memory.json").writeText("{\"items\":[]}")
        // 没迁移 / 不共享：私有
        assertEquals(priv, IridisLayout.memoryDir(root, shared = true, privateDir = priv))
        IridisLayout.writeMarker(root)
        File(root, "config/memory").mkdirs(); File(root, "config/memory/memory.json").writeText("shared")
        assertEquals(priv, IridisLayout.memoryDir(root, shared = false, privateDir = priv))
        assertTrue(IridisLayout.migrateMemory(priv, root))
        assertEquals("shared", File(root, "config/memory/memory.json").readText())
        assertEquals("{\"items\":[]}", File(root, "config/memory/memory（迁移）.json").readText())
        assertTrue(priv.listFiles().isNullOrEmpty())
        assertEquals(IridisLayout.sharedMemoryDir(root), IridisLayout.memoryDir(root, shared = true, privateDir = priv))
    }

    // ---------------------------------------------------------------- 2 路径可见性

    @Test fun pathClassification() {
        val fx = Fx(tmp())
        val c = { p: String -> AgentPaths.classify(p, fx.sandbox, fx.root) { n -> File(fx.ws, n).exists() } }
        assertEquals(AgentPaths.Config("memory", "USER.md"), c("config/memory/USER.md"))
        assertEquals(AgentPaths.Config(null, ""), c("config"))
        assertEquals(AgentPaths.Hidden("chats"), c("chats/a.json"))
        assertEquals(AgentPaths.Hidden("models"), c("models/qwen.gguf"))
        assertEquals(AgentPaths.Hidden("chats"), c("../chats/a.json"))
        assertEquals(AgentPaths.Hidden("backup"), c(File(fx.root, "backup/x.zip").path))
        assertEquals(AgentPaths.Config("knowledge", "k.md"), c(File(fx.root, "config/knowledge/k.md").path))
        assertEquals(AgentPaths.Config("knowledge", "k.md"), c("IRIDIS/config/knowledge/k.md"))
        assertTrue(c("notes/a.md") is AgentPaths.Workspace)
        // 工作区里真有 models/ 文件夹时照常用它
        File(fx.ws, "models").mkdirs()
        assertTrue(c("models/x.txt") is AgentPaths.Workspace)
    }

    @Test fun hiddenRejectedAndConfigReadOnly() {
        val fx = Fx(tmp()); val env = fx.env()
        File(fx.cfg, "knowledge").mkdirs(); File(fx.cfg, "knowledge/k.md").writeText("退货七天内")
        for (p in listOf("chats/c1.json", "models/a.gguf", "../chats/x")) {
            val r = ReadTool.run(args("path" to p), env)
            assertFalse(p, r.ok); assertTrue(p, r.output.contains("not visible"))
        }
        assertFalse(ListTool.run(args("path" to "chats"), env).ok)
        val w = WriteTool.run(args("path" to "config/knowledge/new.md", "content" to "x"), env)
        assertFalse(w.ok); assertEquals(AgentPaths.READ_ONLY, w.output)
        assertFalse(File(fx.cfg, "knowledge/new.md").exists())
        assertFalse(EditTool.run(args("path" to "config/knowledge/k.md", "old" to "七", "new" to "十"), env).ok)
        assertEquals("退货七天内", File(fx.cfg, "knowledge/k.md").readText())
        assertFalse(TidyTool.run(args("action" to "delete", "path" to "config/knowledge/k.md"), env).ok)
        assertTrue(File(fx.cfg, "knowledge/k.md").isFile)
        assertFalse(WriteTool.run(args("path" to "config/memory/USER.md", "content" to "x"), env).ok)
        // 根目录列表：有 config/，没有 chats / models
        File(fx.ws, "a.md").writeText("hi")
        val root = ListTool.run(JsonObject(emptyMap()), env).output
        assertTrue(root, root.contains("a.md") && root.contains("config/"))
        assertFalse(root.contains("chats") || root.contains("models"))
    }

    @Test fun readAndListConfig() {
        val fx = Fx(tmp()); val env = fx.env()
        File(fx.cfg, "knowledge").mkdirs(); File(fx.cfg, "knowledge/return.md").writeText("标题\n退货：七天内无理由")
        val cfgList = ListTool.run(args("path" to "config"), env).output
        for (s in listOf("memory/", "knowledge/", "characters/", "skills/")) assertTrue(cfgList, cfgList.contains(s))
        assertTrue(ListTool.run(args("path" to "config/memory"), env).output.contains("USER.md"))
        val mem = ReadTool.run(args("path" to "config/memory/USER.md"), env)
        assertTrue(mem.ok); assertTrue(mem.output.contains("喜欢猫"))
        assertTrue(ReadTool.run(args("path" to "config/knowledge/return.md"), env).output.contains("七天内"))
        // 从根按内容找也会找进 config/knowledge
        val hit = ListTool.run(args("contains" to "退货"), env)
        assertTrue(hit.output, hit.output.contains("config/knowledge/return.md:2"))
    }

    @Test fun listNameAndContains() {
        val fx = Fx(tmp()); val env = fx.env()
        File(fx.ws, "a.md").writeText("x"); File(fx.ws, "notes").mkdirs(); File(fx.ws, "notes/b.md").writeText("y")
        File(fx.ws, "c.txt").writeText("第一行\n本月发票三张"); File(fx.ws, ".hidden.md").writeText("z")
        val md = ListTool.run(args("name" to "*.md"), env).output
        assertTrue(md, md.contains("a.md") && md.contains("notes/b.md")); assertFalse(md.contains(".hidden"))
        // 通配符塞进 contains 也按名字找（实测 4B 的错误写法）
        assertTrue(ListTool.run(args("contains" to "*.md"), env).output.contains("notes/b.md"))
        val inv = ListTool.run(args("contains" to "发票"), env)
        assertTrue(inv.output, inv.output.contains("c.txt:2"))
        assertTrue(ListTool.run(args("contains" to "不存在的词"), env).output.startsWith("No matches"))
        // 结果有上限
        repeat(60) { File(fx.ws, "f$it.log").writeText("hit") }
        val many = ListTool.run(args("contains" to "hit"), env).output
        assertTrue(many.contains("more matches"))
    }

    // ---------------------------------------------------------------- 3 旧工具名

    @Test fun legacyNamesTranslate() {
        assertEquals("list", LegacyCalls.translate("list_dir", args("path" to "."))!!.first)
        assertEquals("read", LegacyCalls.translate("read_file", args("path" to "a.md"))!!.first)
        val sl = LegacyCalls.translate("search_local", args("query" to "发票"))!!
        assertEquals("list", sl.first); assertEquals("发票", (sl.second["contains"] as JsonPrimitive).content)
        // 4.0.0 Beta4：kb_search 优先换成 search_knowledge；这一轮没有它时才退回 list(config/knowledge)
        assertEquals("search_knowledge", LegacyCalls.translate("kb_search", args("query" to "退货"))!!.first)
        val kb = LegacyCalls.translate("kb_search", args("query" to "退货"), setOf("list"))!!
        assertEquals("config/knowledge", (kb.second["path"] as JsonPrimitive).content)
        assertEquals("web", LegacyCalls.translate("web_search", args("query" to "天气"))!!.first)
        val del = LegacyCalls.translate("delete_file", args("path" to "old.log"))!!
        assertEquals("tidy", del.first); assertEquals("delete", TidyTool.action(del.second))
        assertNull(LegacyCalls.translate("no_such_tool", args()))
        val names = AgentTools.all.map { it.name }.toSet()
        assertEquals("list", ToolCallParser.canonicalizeName("ls", names))
        assertEquals("read", ToolCallParser.canonicalizeName("cat", names))
        assertEquals("tidy", ToolCallParser.canonicalizeName("rm", names))
        assertEquals("web", ToolCallParser.canonicalizeName("web_fetch", names))
        // 旧名字在设置里还认得（老设置的开关 / 权限）
        assertNotNull(AgentTools.byName("read_file")); assertNotNull(AgentTools.byName("kb_search"))
    }

    private object Cb : AgentCallbacks {
        override suspend fun confirm(tool: AgentTool, call: ToolCall) = UserDecision.ALLOW_ONCE
        override fun onSteps(steps: List<AgentStep>) {}
    }

    @Test fun legacyCallRunsInLoop() = runBlocking {
        val fx = Fx(tmp()); File(fx.ws, "todo.md").writeText("周五交报告")
        val replies = ArrayDeque(listOf(
            "<tool_call>\n{\"name\": \"list_dir\", \"arguments\": {\"path\": \".\"}}\n</tool_call>",
            "<tool_call>\n{\"name\": \"read_file\", \"arguments\": {\"path\": \"todo.md\"}}\n</tool_call>",
            "工作区里有 todo.md，写着周五交报告。",
        ))
        val model = object : AgentModel {
            override suspend fun complete(messages: List<PromptMessage>, onText: (String) -> Unit) = ModelTurn(replies.removeFirst())
        }
        val s = AgentSettings()
        val o = AgentLoop(model, AgentTools.all.filter { s.isEnabled(it) }, { s.permission(it) }, fx.env(), Cb).run(listOf(PromptMessage(PromptMessage.USER, "工作区有什么")))
        assertEquals(listOf("list", "read"), o.steps.map { it.tool })
        assertTrue(o.steps.all { it.status == StepStatus.OK })
        assertTrue(o.steps[1].detail.contains("周五交报告"))
    }

    @Test fun oldSettingsKeysCarryOver() {
        val s = AgentSettings(enabled = mapOf("read_file" to false, "web_search" to false), permissions = mapOf("write_file" to "ALLOW")).migrated()
        assertEquals(false, s.enabled["read"]); assertEquals(false, s.enabled["list"]); assertEquals(false, s.enabled["web"])
        assertEquals("ALLOW", s.permissions["write"])
        assertEquals("read_file 旧键保留（降级回 3.7.0 还认）", false, s.enabled["read_file"])
        // 新键已设过就不覆盖
        assertEquals(true, AgentSettings(enabled = mapOf("read" to true, "read_file" to false)).migrated().enabled["read"])
    }

    // ---------------------------------------------------------------- tidy 撤销

    @Test fun tidyAlwaysAsksAndUndoes() {
        val fx = Fx(tmp()); val env = fx.env()
        assertEquals(Permission.ASK, TidyTool.permissionFor(JsonObject(emptyMap()), Permission.ALLOW, env))
        assertEquals(Permission.DENY, TidyTool.permissionFor(JsonObject(emptyMap()), Permission.DENY, env))
        // 删文件 → 撤销
        File(fx.ws, "old.log").writeText("log")
        assertTrue(TidyTool.run(args("action" to "delete", "path" to "old.log"), env).ok)
        assertFalse(File(fx.ws, "old.log").exists())
        assertNotNull(fx.undo.undoLast(fx.sandbox))
        assertEquals("log", File(fx.ws, "old.log").readText())
        // 删文件夹 → 一步撤销全部
        File(fx.ws, "draft/sub").mkdirs(); File(fx.ws, "draft/x.md").writeText("x"); File(fx.ws, "draft/sub/y.md").writeText("y")
        assertTrue(TidyTool.run(args("action" to "delete", "path" to "draft"), env).ok)
        assertFalse(File(fx.ws, "draft").exists())
        fx.undo.undoLast(fx.sandbox)
        assertEquals("x", File(fx.ws, "draft/x.md").readText()); assertEquals("y", File(fx.ws, "draft/sub/y.md").readText())
        // 移动 / 改名 → 撤销移回；目标存在不覆盖
        File(fx.ws, "done").mkdirs()
        assertTrue(TidyTool.run(args("action" to "move", "path" to "draft/x.md", "to" to "done"), env).ok)
        assertEquals("x", File(fx.ws, "done/x.md").readText())
        File(fx.ws, "a.txt").writeText("a")
        val mv = TidyTool.run(args("action" to "rename", "path" to "a.txt", "to" to "b.txt"), env)
        assertTrue(mv.output, mv.ok); assertEquals("a", File(fx.ws, "b.txt").readText()); assertFalse(File(fx.ws, "a.txt").exists())
        assertTrue(fx.undo.undoLast(fx.sandbox)!!.contains("移回"))
        assertEquals("a", File(fx.ws, "a.txt").readText()); assertFalse(File(fx.ws, "b.txt").exists())
        File(fx.ws, "b.txt").writeText("keep")
        assertFalse(TidyTool.run(args("action" to "move", "path" to "a.txt", "to" to "b.txt"), env).ok)
        assertEquals("keep", File(fx.ws, "b.txt").readText())
        // 没写 action 不猜删除
        assertTrue(runCatching { TidyTool.run(args("path" to "a.txt"), env) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(File(fx.ws, "a.txt").exists())
    }

    // ---------------------------------------------------------------- web 下载 / read 图片

    @Test fun webSaveDownloadsWithoutOverwriting() {
        val fx = Fx(tmp())
        val dl = WebDownloader { url, target, _, onBytes ->
            target.writeText("data of $url"); onBytes(target.length(), target.length())
            WebDownloader.Result(url, target.length(), "text/plain", null)
        }
        val env = fx.env(dl = dl)
        val progress = ArrayList<String>()
        val r1 = WebTool.download("https://example.com/files/report.txt", "downloads/", env) { progress += it }
        assertTrue(r1.output, r1.ok)
        assertEquals("data of https://example.com/files/report.txt", File(fx.ws, "downloads/report.txt").readText())
        assertTrue(progress.isNotEmpty())
        assertTrue(WebTool.download("https://example.com/files/report.txt", "downloads/", env) {}.ok)
        assertTrue(File(fx.ws, "downloads/report(1).txt").isFile)
        fx.undo.undoLast(fx.sandbox)
        assertFalse(File(fx.ws, "downloads/report(1).txt").exists())
        assertFalse(WebTool.download("https://example.com/a.txt", "config/knowledge/", env) {}.ok)
        assertEquals("downloads/", WebTool.saveArg(args("save" to "true")))
        assertEquals("a b.pdf", WebTool.fileName("https://x.com/dl/a%20b.pdf?x=1", null))
    }

    @Test fun readImageNeedsVision() {
        val fx = Fx(tmp())
        File(fx.ws, "photos").mkdirs(); File(fx.ws, "photos/a.jpg").writeBytes(byteArrayOf(-1, -40, -1, 0, 1, 2))
        val no = ReadTool.run(args("path" to "photos/a.jpg"), fx.env(vision = false))
        assertFalse(no.ok); assertTrue(no.seeImages.isEmpty())
        val yes = ReadTool.run(args("path" to "photos/a.jpg"), fx.env(vision = true))
        assertTrue(yes.ok); assertEquals(listOf(File(fx.ws, "photos/a.jpg").canonicalPath), yes.seeImages.map { File(it).canonicalPath })
        assertEquals(listOf("photos/a.jpg"), yes.images)
        // 只留最新一张工具图；不能看图时去掉
        val msgs = listOf(
            PromptMessage(PromptMessage.USER, "<tool_response>\nold\n</tool_response>", images = listOf(File(fx.ws, "photos/a.jpg").path)),
            PromptMessage(PromptMessage.USER, "<tool_response>\nnew\n</tool_response>", images = listOf(File(fx.ws, "photos/a.jpg").path)),
        )
        val kept = ToolImages.prepare(msgs, vision = true) { "$it#small" }
        assertTrue(kept[0].images.isEmpty()); assertTrue(kept[1].images.single().endsWith("#small"))
        assertTrue(ToolImages.prepare(msgs, vision = false) { it }.all { it.images.isEmpty() })
    }

    // ---------------------------------------------------------------- 4 提示词

    @Test fun promptHasRealExampleNoPlaceholder() {
        val s = AgentSettings()
        val tools = AgentTools.all.filter { s.isEnabled(it) }
        for (style in AgentPrompt.CallStyle.entries) {
            val p = AgentPrompt.build(tools, style = style)
            for (bad in listOf("工具名", "参数", "\"值\"", "tool_name", "parameter_name", "不要照抄", "Use tools only if needed", "only if needed", "list_dir(", "read_file(", "activate(", "search_local(", "web_search("))
                assertFalse("$style: $bad", p.contains(bad))
            assertTrue(p, p.contains(AgentPrompt.callBlock("list", "{\"path\": \".\"}", style)))
            assertTrue(p.contains("config/ 只读（记忆") && p.contains("知识库"))  // 3070102：并进 Files 组说明
            assertTrue(p.contains("文件先 list / read") && p.contains("不要编造内容"))
            for (t in listOf("list(", "read(", "write(", "edit(", "tidy(", "web(")) assertTrue(t, p.contains(t))
        }
        // 文件工具关掉时示例换成别的真实工具
        val noFiles = AgentPrompt.build(tools.filter { it.group != com.iris.localai.agent.tools.ToolGroup.FILES }, style = AgentPrompt.CallStyle.QWEN)
        assertTrue(noFiles, noFiles.contains("\"name\": \"web\""))
        assertFalse(noFiles.contains("# Workspace"))
    }

    @Test fun toolSetIsTheSplitEleven() {
        assertEquals(listOf("list", "read", "write", "edit", "tidy", "memory", "plan", "web", "screen", "skill", "generate_image", "calculator", "send_file"), AgentTools.all.map { it.name })
        assertFalse(CalculatorTool.defaultEnabled)
        assertFalse(AgentSettings().isEnabled(CalculatorTool))
        assertTrue(AgentTools.all.none { it.name == "activate" })
    }

    @Test fun workspaceNotesListThenDiff() {
        val names = (1..45).map { "f%02d.md".format(it) } + "notes/a.md"
        val full = WorkspaceNotes.full(WorkspaceNotes.sort(names))
        assertEquals(WorkspaceNotes.MAX_LINES + 2, full.lines().size)
        assertTrue(full, full.endsWith("…还有 ${names.size - WorkspaceNotes.MAX_LINES} 个"))
        assertEquals("${WorkspaceNotes.HEAD}（空）", WorkspaceNotes.full(emptyList()))
        assertEquals("${WorkspaceNotes.CHANGED}新增：c.md；删除：a.md", WorkspaceNotes.diff(listOf("a.md", "b.md"), listOf("b.md", "c.md")))
        assertNull(WorkspaceNotes.diff(listOf("a.md"), listOf("a.md")))
        val conv = "conv-" + System.nanoTime()
        assertTrue(WorkspaceNotes.noteFor(conv, listOf("a.md"), continued = true)!!.startsWith(WorkspaceNotes.HEAD))
        assertNull(WorkspaceNotes.noteFor(conv, listOf("a.md"), continued = true))
        assertTrue(WorkspaceNotes.noteFor(conv, listOf("a.md", "b.md"), continued = true)!!.contains("新增：b.md"))
        // 重建提示（不接着上一轮）= 完整清单
        assertTrue(WorkspaceNotes.noteFor(conv, listOf("a.md", "b.md"), continued = false)!!.startsWith(WorkspaceNotes.HEAD))
        val fx = Fx(tmp()); File(fx.ws, "sub").mkdirs(); File(fx.ws, "sub/z.md").writeText("z"); File(fx.ws, "y.md").writeText("y"); File(fx.ws, ".x").writeText("")
        assertEquals(listOf("y.md", "sub/z.md"), WorkspaceNotes.snapshot(fx.sandbox))
        // 3070102：完整清单进系统提示末尾，用户消息不动（V3070102Test 细查）
        val withNote = WorkspaceNotes.apply(listOf(PromptMessage(PromptMessage.SYSTEM, "s"), PromptMessage(PromptMessage.USER, "问")), WorkspaceNotes.full(listOf("a.md")))
        assertEquals("问", withNote[1].content); assertTrue(withNote[0].content.startsWith("s\n\n" + WorkspaceNotes.HEAD))
    }

    // ---------------------------------------------------------------- 5 文案 / 版本

    @Test fun stringsAndRelease() {
        for (l in LANGS) {
            val x = res("$l/strings.xml")
            for (k in listOf("b371_n1", "b371_n2", "b371_n3", "b371_tool_files", "b371_tool_files_sub", "b371_tool_web_sub", "b371_tool_calc_sub",
                    "b371_step_download", "b371_preview_move", "b371_preview_undo", "b371_folder_backup"))
                assertTrue("$l $k", x.contains("name=\"$k\""))
        }
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070101)
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.1" } // 3.7.2 起不再是第一条
        assertTrue(r.items.size >= 3)
        for (it in r.items) for (bad in listOf("list_dir", "LegacyCalls", "JSON", "SAF", "Kotlin", "versionCode")) assertFalse(bad, it.text.contains(bad))
        assertTrue(File("CHANGELOG.md").let { if (it.exists()) it else File("../CHANGELOG.md") }.readText().contains("## 3.7.1"))
    }
}
