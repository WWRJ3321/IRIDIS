package com.iris.localai.v36

import com.iris.localai.agent.core.AgentOutput
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.tools.EditFileTool
import com.iris.localai.agent.tools.ListDirTool
import com.iris.localai.agent.tools.ReadFileTool
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.tools.defaultLines
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.data.AppSettings
import com.iris.localai.data.EffectiveModelConfig
import com.iris.localai.data.ModelFormat
import com.iris.localai.data.ModelOverrides
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 3.6.6：edit_file / list_dir 回归、工具结果额度随窗口、外部模型上下文。 */
class V3060601Test {
    private fun env(out: Int = 900): Pair<File, ToolEnv> {
        val dir = Files.createTempDirectory("v366").toFile()
        val ws = File(dir, "ws").apply { mkdirs() }
        return ws to ToolEnv(WorkspaceSandbox(ws), UndoStore(File(dir, "undo")), outputTokens = out)
    }
    private fun args(vararg kv: Pair<String, Any>) = buildJsonObject { kv.forEach { (k, v) -> put(k, if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString())) } }

    @Test fun offered() {
        val names = AgentTools.all.map { it.name }
        // 3.7.1：改名 list / edit（旧名经 LegacyCalls 照样能跑）
        assertTrue("edit" in names && "list" in names)
        assertTrue(names.indexOf("list") < names.indexOf("read"))
    }

    @Test fun editReplacesOnlyThePart() {
        val (ws, e) = env()
        File(ws, "a.txt").writeText((1..500).joinToString("\n") { "line $it" } + "\n")
        val r = EditFileTool.run(args("path" to "a.txt", "old" to "line 250", "new" to "改过的 250"), e)
        assertTrue(r.output, r.ok)
        val t = File(ws, "a.txt").readText()
        assertTrue(t.contains("改过的 250\nline 251") && t.endsWith("line 500\n"))
        assertEquals(501, t.split("\n").size)
        // 不唯一：报错，不改
        val bad = EditFileTool.run(args("path" to "a.txt", "old" to "line 1", "new" to "x"), e)
        assertFalse(bad.ok)
    }

    @Test fun insertBeforeLine() {
        assertEquals("a\nX\nb\n", EditFileTool.insert("a\nb\n", "X", 2))
        assertEquals("X\nY\na", EditFileTool.insert("a", "X\nY\n", 1))
        assertEquals("a\nb\nZ\n", EditFileTool.insert("a\nb\n", "Z", 99))
        assertEquals("Z", EditFileTool.insert("", "Z", 1))
        val (ws, e) = env()
        File(ws, "b.md").writeText("一\n二\n")
        assertTrue(EditFileTool.run(args("path" to "b.md", "new" to "插", "line" to 2), e).ok)
        assertEquals("一\n插\n二\n", File(ws, "b.md").readText())
    }

    @Test fun listDir() {
        val (ws, e) = env()
        File(ws, "notes").mkdirs(); File(ws, "z.txt").writeText("hi"); File(ws, ".hidden").writeText("x")
        val r = ListDirTool.run(args(), e)
        assertTrue(r.ok); assertTrue(r.output.startsWith("notes/")); assertTrue(r.output.contains("z.txt")); assertFalse(r.output.contains(".hidden"))
        assertFalse(ListDirTool.run(args("path" to "z.txt"), e).ok)
    }

    @Test fun toolBudgetFollowsWindow() {
        assertEquals(900, AgentOutput.toolTokens(4096))
        assertEquals(900, AgentOutput.toolTokens(8192))
        assertEquals(4096, AgentOutput.toolTokens(65536))
        assertEquals(8000, AgentOutput.toolTokens(524288))
        // 默认行数 = 200 × 额度 / 900：本地 900 → 200 行；额度封顶 8000 → 1777 行（到不了 2000 的上限，真正限住的是 token 额度）
        assertEquals(200, defaultLines(env(900).second))
        assertEquals(910, defaultLines(env(4096).second))
        assertEquals(1777, defaultLines(env(8000).second))
        val (ws, e) = env(4096)
        File(ws, "big.txt").writeText((1..600).joinToString("\n") { "x$it" })
        val r = ReadFileTool.run(args("path" to "big.txt"), e)
        // 3.6.7 复看：600 行短行在 4096 额度里一次读完（原断言「或 summary 含 -6」太宽，读到第 6x 行也算过）
        assertTrue(r.summary, r.output.contains("x600") && !r.output.contains("END OF PART"))
        // 本地 900 额度：只读前 200 行，并提示从 201 行接着读
        val (ws2, e2) = env(900)
        File(ws2, "big.txt").writeText((1..600).joinToString("\n") { "x$it" })
        val r2 = ReadFileTool.run(args("path" to "big.txt"), e2)
        assertTrue(r2.summary, r2.output.contains("offset=201") && r2.summary.startsWith("第 1-200 行"))
    }

    @Test fun remoteContext() {
        val s = AppSettings()
        assertEquals(65536, EffectiveModelConfig.resolve(s, ModelFormat.REMOTE, null).contextLength)
        assertEquals(262144, EffectiveModelConfig.resolve(s, ModelFormat.REMOTE, ModelOverrides(contextLength = 262144)).contextLength)
        assertEquals(s.contextLength, EffectiveModelConfig.resolve(s, ModelFormat.GGUF, null).contextLength)
    }
}
