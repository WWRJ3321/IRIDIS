package com.iris.localai.v32

import com.iris.localai.agent.core.Args
import com.iris.localai.agent.core.ParsedReply
import com.iris.localai.agent.core.ToolCallParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc337：MiniCPM5 的 `<function` / `</function>` / `<param` / `</param>` 是特殊 token，原生解码吞掉后
 * 回复里露出 `name="web_search">{"query": …}`。原生改为输出这些标签；解析器支持 JSON 参数体，并兼容被吞后的形式。
 */
class V337McpmLeakTest {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun call(r: ParsedReply) = (r as ParsedReply.Call).call
    // 3.5.6：AgentLoop 会改全局 ToolCallParser.knownTools；Gradle 跑全量单测时别的用例留下的工具表里没有 web_search，
    // 这里固定用默认工具表（含 web_search），结束后还原。
    private var savedKnown: Set<String> = emptySet()
    @Before fun pinKnownTools() { savedKnown = ToolCallParser.knownTools; ToolCallParser.knownTools = emptySet() }
    @After fun restoreKnownTools() { ToolCallParser.knownTools = savedKnown }

    private val think = "<think>\n用户想看新闻，搜一下。\n</think>\n\n"

    @Test fun jsonBodyInFunctionTag() {
        val c = call(ToolCallParser.parse(think + "<function name=\"web_search\">{\"query\": \"今日新闻 综合\"}</function>"))
        assertEquals("web_search", c.name)
        assertEquals("今日新闻 综合", Args.str(c.args, "query"))
        // <param> 形式不变
        val p = call(ToolCallParser.parse("<function name=\"web_search\"><param name=\"query\">香港 天气</param></function>"))
        assertEquals("香港 天气", Args.str(p.args, "query"))
        assertEquals("", ToolCallParser.stripCalls("<function name=\"web_search\">{\"query\": \"x\"}</function>"))
    }

    @Test fun screenshotLeakIsReadAndHidden() {
        val raw = think + "name=\"web_search\">{\"query\": \"今日新闻 综合\"}"
        val c = call(ToolCallParser.parse(raw))
        assertEquals("web_search", c.name)
        assertEquals("今日新闻 综合", Args.str(c.args, "query"))
        assertFalse(ToolCallParser.visibleText(raw).contains("name="))
        assertFalse(ToolCallParser.stripCalls(raw).contains("web_search"))
        assertEquals(raw.length, ToolCallParser.callEnd(raw))
        assertNull(ToolCallParser.callEnd(think + "name=\"web_search\">{\"query\": \"今日"))
        // 前面有说明文字：说明保留
        val r = ToolCallParser.parse("我搜一下。\n name=\"web_search\">{\"query\": \"x\"}")
        assertEquals("我搜一下。", (r as ParsedReply.Call).before)
        assertEquals("我搜一下。", ToolCallParser.visibleText("我搜一下。\n name=\"web_search\">{\"query\": \"x"))
    }

    @Test fun droppedParamTags() {
        val c = call(ToolCallParser.parse(" name=\"web_search\"> name=\"query\">香港 天气"))
        assertEquals("web_search", c.name)
        assertEquals("香港 天气", Args.str(c.args, "query"))
        assertEquals("", ToolCallParser.visibleText(" name=\"web_search\"> name=\"query\">香港"))
    }

    @Test fun streamingNeverFlashesMarkup() {
        for (full in listOf(
            "好的。\n<function name=\"web_search\">{\"query\": \"今日新闻\"}</function>",
            "好的。\n<function name=\"web_search\"><param name=\"query\">今日新闻</param></function>",
        )) {
            for (i in 1..full.length) {
                val v = ToolCallParser.visibleText(full.substring(0, i))
                assertFalse("$i: $v", v.contains('<') || v.contains("name") || v.contains('{'))
            }
            val s = full + "\n<tool_response>"
            assertEquals(full.length, ToolCallParser.callEnd(s))
        }
    }

    @Test fun noFalsePositives() {
        // 不是已注册工具名、或只是 HTML / 普通文字：原样
        for (t in listOf(
            "表单里写 <input name=\"query\">{x} 就行。",
            "name=\"query\">{\"a\": 1}",
            "<a name=\"top\">{锚点}</a>",
            "变量 name=\"web_search\" 是字符串。",
        )) {
            assertEquals(t, ToolCallParser.stripCalls(t))
            assertTrue(t, ToolCallParser.parse(t) !is ParsedReply.Call)
        }
        // 思考里提到的调用不执行
        val r = ToolCallParser.parse("<think>\n可以 name=\"web_search\">{\"query\": \"x\"}\n</think>\n\n今天晴。")
        assertTrue(r is ParsedReply.Final)
        // 其他模型格式不受影响
        assertEquals("web_search", call(ToolCallParser.parse("<tool_call>\n{\"name\": \"web_search\", \"arguments\": {\"query\": \"x\"}}\n</tool_call>")).name)
        assertEquals("web_search", call(ToolCallParser.parse("<tool_call>\n<function=web_search>\n<parameter=query>x</parameter>\n</function>\n</tool_call>")).name)
        assertEquals("function name(x) {}", ToolCallParser.stripCalls("function name(x) {}"))
    }

    @Test fun nativeRendersCallMarkupTokens() {
        val eng = root("app/src/main/cpp/iris_engine.cpp")
        val fn = eng.substringAfter("void Engine::init_show_special()").substringBefore("\nvoid Engine::")
        for (t in listOf("\"<function\"", "\"</function>\"", "\"<param\"", "\"</param>\"", "\"<tool_call>\"", "LLAMA_TOKEN_ATTR_CONTROL", "llama_vocab_is_eog"))
            assertTrue(t, fn.contains(t))
        assertTrue(eng.contains("init_show_special();"))
        // 解码时按标记决定 special
        assertTrue(eng.contains("llama_token_to_piece(vocab_, tok, piece.data(), (int32_t) piece.size(), 0, show)"))
        assertFalse(eng.contains("llama_token_to_piece(vocab_, tok, piece.data(), (int32_t) piece.size(), 0, false)"))
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 337)
        assertTrue(Regex("versionName = \"(?:3\\.[34567]|4\\.0)\\.\\d+( Beta\\d+)?\"").containsMatchIn(g)) // 3.3.x
        assertTrue(root("CHANGELOG.md").contains("vc337"))
    }
}
