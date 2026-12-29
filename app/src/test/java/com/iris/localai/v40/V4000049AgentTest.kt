package com.iris.localai.v40

import com.iris.localai.agent.core.AgentCallbacks
import com.iris.localai.agent.core.AgentLoop
import com.iris.localai.agent.core.AgentModel
import com.iris.localai.agent.core.AgentStep
import com.iris.localai.agent.core.AgentStop
import com.iris.localai.agent.core.Args
import com.iris.localai.agent.core.ModelTurn
import com.iris.localai.agent.core.ParsedReply
import com.iris.localai.agent.core.Permission
import com.iris.localai.agent.core.ToolCall
import com.iris.localai.agent.core.ToolCallParser
import com.iris.localai.agent.core.UserDecision
import com.iris.localai.agent.tools.AgentTool
import com.iris.localai.agent.tools.GuiIntent
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.tools.ToolResult
import com.iris.localai.agent.tools.ToolRisk
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.engine.PromptMessage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.0 Beta7 第10包（4000049）：智能体修复 P0-1 / P0-2 / P1-1 / P1-2。 */
class V4000049AgentTest {
    private fun call(r: ParsedReply) = (r as ParsedReply.Call).call

    // ---- P0-1 web(url) 不再被补成搜索整句 ----

    @Test fun p01WebUrlKeepsUrl() {
        val user = "帮我总结 https://xx.com/a 这篇"
        for (name in listOf("web", "web_search")) for (k in listOf("url", "link", "href", "save")) {
            val c = call(ToolCallParser.fillMainArg(ToolCallParser.parse("<tool_call>$name($k=\"https://xx.com/a\")</tool_call>"), user))
            assertNull("$name/$k", Args.str(c.args, "query"))
            assertEquals("https://xx.com/a", Args.str(c.args, k))
        }
        // 没有 url 时照旧补 query
        val q = call(ToolCallParser.fillMainArg(ToolCallParser.parse("<tool_call>web(query)</tool_call>"), "今天的新闻"))
        assertEquals("今天的新闻", Args.str(q.args, "query"))
    }

    private object Cb : AgentCallbacks {
        override suspend fun confirm(tool: AgentTool, call: ToolCall) = UserDecision.ALLOW_ONCE
        override fun onSteps(steps: List<AgentStep>) {}
    }

    /** 记下收到的参数的假 web 工具（不联网）。 */
    private class FakeWeb : AgentTool {
        var got: JsonObject? = null
        override val name = "web"
        override val label = "联网"
        override val description = "联网"
        override val promptLine = "web(query?, url?): search or read page"
        override val risk = ToolRisk.NETWORK
        override fun run(args: JsonObject, env: ToolEnv): ToolResult { got = args; return ToolResult(true, "页面正文", "已读") }
    }

    @Test fun p01AgentLoopWithUserTaskReadsPage() = runBlocking {
        val ws = Files.createTempDirectory("v49web").toFile()
        val web = FakeWeb()
        var n = 0
        val model = object : AgentModel {
            override suspend fun complete(messages: List<PromptMessage>, onText: (String) -> Unit): ModelTurn =
                if (n++ == 0) ModelTurn("<tool_call>web(url=\"https://xx.com/a\")</tool_call>") else ModelTurn("总结好了")
        }
        val user = "帮我总结 https://xx.com/a 这篇"
        val o = AgentLoop(
            model, listOf(web), { Permission.ALLOW }, ToolEnv(WorkspaceSandbox(ws), UndoStore(File(ws, ".u"))), Cb,
            userTask = user,
        ).run(listOf(PromptMessage(PromptMessage.SYSTEM, "sys"), PromptMessage(PromptMessage.USER, user)))
        assertEquals(AgentStop.DONE, o.stop)
        val got = web.got ?: throw AssertionError("web 没被调用")
        assertEquals("https://xx.com/a", Args.str(got, "url"))
        assertNull(Args.str(got, "query"))
    }

    // ---- P0-2 普通问题不再当成操控手机 ----

    @Test fun p02PhoneIntentNegatives() {
        for (t in listOf(
            "写个小游戏，要能在手机上打开",
            "这个网页能在手机上打开吗？",
            "为什么在手机上找不到这个文件",
            "在手机上发热严重怎么办",
            "用手机上发的验证码登录不了",
            "我过去设置的闹钟怎么关闭",
            "微信群里有人发了个链接，是诈骗吗",
            "在淘宝上买东西安全吗",
            "你会编程写个2048小游戏吗，在要求能在手机上运行",
            "这个模型能在手机上跑吗",
        )) assertFalse(t, GuiIntent.looksLikePhoneTask(t))
    }

    @Test fun p02PhoneIntentPositivesStay() {
        for (t in listOf(
            "帮我打开设置把亮度调最高", "在手机上给妈妈发微信说我晚点到", "用微信给张三发消息说明天见", "给老王发条微信",
            "打开微信搜一下张三", "在微信无人群里发一句你好", "在淘宝里搜一下充电宝",
            "帮我在微信给张三发消息好吗？", "请在手机上打开微信",
        )) assertTrue(t, GuiIntent.looksLikePhoneTask(t))
    }

    // ---- P1-1 list_tags=true 不补 prompt ----

    @Test fun p11ListTagsNotFilled() {
        val c = call(ToolCallParser.fillMainArg(ToolCallParser.parse("<tool_call>generate_image(list_tags=true)</tool_call>"), "画一只猫"))
        assertNull(Args.str(c.args, "prompt"))
        assertEquals(true, Args.bool(c.args, "list_tags"))
        // 普通生图照旧补
        val d = call(ToolCallParser.fillMainArg(ToolCallParser.parse("<tool_call>generate_image(prompt, image?)</tool_call>"), "画一只猫"))
        assertEquals("画一只猫", Args.str(d.args, "prompt"))
    }

    // ---- P1-2 send_file 位置参数 → path ----

    @Test fun p12SendFilePositional() {
        val a = call(ToolCallParser.parse("<tool_call>send_file(\"a.html\")</tool_call>"))
        assertEquals("send_file", a.name)
        assertEquals("a.html", Args.str(a.args, "path"))
        assertNull(Args.str(a.args, "arg0"))
    }
}
