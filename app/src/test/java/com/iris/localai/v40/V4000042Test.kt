package com.iris.localai.v40

import com.iris.localai.agent.tools.GuiIntent
import com.iris.localai.engine.litert.LiteRtCtxGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.iris.localai.voice.DictationText
import com.iris.localai.agent.tools.AgentTools

/** 4.0.0 Beta7 第3包（4000042）：LiteRT 上下文写满前停、「在手机上运行」不误判。 */
class V4000042Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }

    @Test fun ctxBudget() {
        assertEquals(8192 - 3100 - 512, LiteRtCtxGuard.budget(8192, 3100))
        assertEquals(4096 - 1000 - 256, LiteRtCtxGuard.budget(4096, 1000))
        assertEquals(64, LiteRtCtxGuard.budget(4096, 9000))
        val src = File(root, "app/src/full/java/com/iris/localai/engine/litert/LiteRtEngine.kt").readText()
        assertTrue(src.contains("outTokens >= ctxBudget") && src.contains("ctxFull ->"))
    }

    @Test fun phoneIntent() {
        assertFalse(GuiIntent.looksLikePhoneTask("你会编程写个2048小游戏吗，在要求能在手机上运行"))
        assertTrue(GuiIntent.looksLikePhoneTask("在手机上给妈妈发微信说我晚点到"))
    }

    @Test fun dictationAtCursor() {
        assertEquals("你好" to "世界", DictationText.splitAt("你好世界", 2, 2))
        assertEquals("你" to "界", DictationText.splitAt("你好世界", 1, 3))
        assertEquals("abc" to "", DictationText.splitAt("abc", -1, -1))
        assertEquals("abc" to "", DictationText.splitAt("abc", 5, 5))
        assertEquals("你好啊", DictationText.head("你好", "啊", "世界"))
        assertEquals("hello big", DictationText.head("hello", "big", " world"))
        assertEquals("abc def", DictationText.head("abc", "def", ""))
    }

    @Test fun sendFile() {
        assertTrue(AgentTools.all.any { it.name == "send_file" })
        val ws = java.nio.file.Files.createTempDirectory("sf").toFile()
        java.io.File(ws, "2048.html").writeText("<html></html>")
        val env = com.iris.localai.agent.tools.ToolEnv(com.iris.localai.agent.workspace.WorkspaceSandbox(ws), com.iris.localai.agent.workspace.UndoStore(java.io.File(ws, ".undo")))
        val args = kotlinx.serialization.json.buildJsonObject { put("path", kotlinx.serialization.json.JsonPrimitive("2048.html")) }
        val r = com.iris.localai.agent.tools.SendFileTool.run(args, env)
        assertTrue(r.output, r.ok); assertEquals(listOf("2048.html"), r.files)
        val miss = com.iris.localai.agent.tools.SendFileTool.run(kotlinx.serialization.json.buildJsonObject { put("path", kotlinx.serialization.json.JsonPrimitive("nope.txt")) }, env)
        assertFalse(miss.ok)
    }
}
