package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import com.iris.localai.server.ApiChatResponse
import com.iris.localai.server.ApiTools
import com.iris.localai.server.ChatRequest
import com.iris.localai.server.ChatRequestParser
import com.iris.localai.server.HttpError
import com.iris.localai.util.thinking.StreamingThinkSplitter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** 4.0.0 Beta4 第 4 包（4000022）：本地 API 的 OpenAI 工具调用（GitHub #23）。 */
class V4000022Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val json = Json { ignoreUnknownKeys = true }
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)

    private fun parse(body: String, ollama: Boolean = false) = ChatRequestParser.parse(body, ollama, json)

    private val WEATHER = """{"type":"function","function":{"name":"get_weather","description":"查天气","parameters":{"type":"object","properties":{"city":{"type":"string"}},"required":["city"]}}}"""
    private val TIME = """{"type":"function","function":{"name":"get_time","parameters":{"type":"object","properties":{}}}}"""
    private fun spec(vararg names: String) = ApiTools.Spec(names.map { ApiTools.Fn(it, null, null) }, ApiTools.Choice.Auto)

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000022) // 第5包：放宽
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        LANGS.forEach { l -> assertTrue(l, value(l, "b406_n4")?.contains("tool") == true) }
        assertTrue(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.any { it.text == value("values", "b406_n4") })
        val doc = src("docs/API.md")
        assertTrue(doc.contains("### 工具调用") && doc.contains("tool_calls") && doc.contains("\"tool_calls\""))
        assertFalse(doc.contains("`tools` / `tool_choice`（`tool` 角色消息会被丢弃）"))
    }

    // ---------------- 不带 tools：解析与以前完全一致

    /** The pre-#23 mapping, copied verbatim from 4000021's ChatRequestParser (text-only messages). */
    private fun oldMessages(body: String): List<PromptMessage> {
        val msgs = (json.parseToJsonElement(body) as JsonObject)["messages"]!!.jsonArray
        return msgs.mapNotNull { el ->
            val o = el.jsonObject
            val role = when (o["role"]?.jsonPrimitive?.content) {
                "system", "developer" -> PromptMessage.SYSTEM
                "user" -> PromptMessage.USER
                "assistant" -> PromptMessage.ASSISTANT
                else -> return@mapNotNull null
            }
            PromptMessage(role, ChatRequestParser.contentText(o["content"]))
        }
    }

    @Test fun noToolsRequestUnchanged() {
        val bodies = listOf(
            """{"messages":[{"role":"user","content":"hi"}]}""",
            """{"model":"m","stream":true,"temperature":0.3,"stop":["x"],"messages":[{"role":"system","content":"s"},{"role":"user","content":"a"},{"role":"assistant","content":"b"},{"role":"tool","tool_call_id":"c1","content":"r"},{"role":"function","name":"f","content":"r"},{"role":"user","content":[{"type":"text","text":"q"}]}]}""",
            // tools present but nothing valid, or tool_choice none → old path
            """{"tools":[],"messages":[{"role":"user","content":"hi"},{"role":"tool","content":"r"}]}""",
            """{"tools":"x","messages":[{"role":"user","content":"hi"}]}""",
            """{"tools":[{"type":"function","function":{"name":"bad name!"}},{"type":"retrieval"}],"messages":[{"role":"user","content":"hi"}]}""",
            """{"tools":[$WEATHER],"tool_choice":"none","messages":[{"role":"user","content":"hi"},{"role":"assistant","content":null,"tool_calls":[{"id":"c","type":"function","function":{"name":"get_weather","arguments":"{}"}}]},{"role":"tool","tool_call_id":"c","content":"晴"}]}""",
        )
        for (b in bodies) {
            val cr = parse(b)
            assertNull(b, cr.tools)
            assertEquals(b, oldMessages(b), cr.messages)
        }
        // the whole parsed request equals the pre-#23 value (tools defaults to null)
        val cr = parse(bodies[1])
        assertEquals(ChatRequest(model = "m", messages = oldMessages(bodies[1]), stream = true, includeUsage = false, temperature = 0.3f,
            topP = null, topK = null, minP = null, repeatPenalty = null, maxTokens = null, thinking = null, stop = listOf("x")), cr)
        // Ollama never enters tool mode
        assertNull(parse("""{"tools":[$WEATHER],"messages":[{"role":"user","content":"hi"}]}""", ollama = true).tools)
        // and a no-tools request still needs a user message (tool results are not users there)
        try { parse("""{"messages":[{"role":"tool","content":"r"}]}"""); fail() } catch (e: HttpError) { assertEquals(400, e.status) }
    }

    // ---------------- 不带 tools：响应逐字节与以前一致（golden 为 4000021 的输出）

    @Test fun noToolsResponseBytesUnchanged() {
        val u = ApiChatResponse.usage(5, 7)
        assertEquals(
            """{"id":"chatcmpl-x","object":"chat.completion","created":123,"model":"m.gguf","choices":[{"index":0,"message":{"role":"assistant","content":"你好"},"finish_reason":"stop"}],"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12}}""",
            ApiChatResponse.completionBody("chatcmpl-x", 123, "m.gguf", "你好", "", "stop", u),
        )
        assertEquals(
            """{"id":"chatcmpl-x","object":"chat.completion","created":123,"model":"m.gguf","choices":[{"index":0,"message":{"role":"assistant","content":"a","reasoning_content":"t"},"finish_reason":"length"}],"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12}}""",
            ApiChatResponse.completionBody("chatcmpl-x", 123, "m.gguf", "a", "t", "length", u),
        )
        val prefix = ApiChatResponse.deltaPrefix("chatcmpl-x", 123, "m.gguf")
        assertEquals(
            "data: {\"id\":\"chatcmpl-x\",\"object\":\"chat.completion.chunk\",\"created\":123,\"model\":\"m.gguf\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"<tool_call>\\n\"},\"finish_reason\":null}]}\n\n",
            ApiChatResponse.deltaEvent(prefix, StreamingThinkSplitter.Piece(false, "<tool_call>\n")),
        )
        // hot-path prefix stays byte-identical to the built chunk
        val built = ApiChatResponse.event(ApiChatResponse.chunk("chatcmpl-x", 123, "m.gguf", Json.parseToJsonElement("""{"reasoning_content":"r"}""") as JsonObject))
        assertEquals(built, ApiChatResponse.deltaEvent(prefix, StreamingThinkSplitter.Piece(true, "r")))
        // stream end without tools: exactly the old finish chunk
        assertEquals(
            listOf("data: {\"id\":\"chatcmpl-x\",\"object\":\"chat.completion.chunk\",\"created\":123,\"model\":\"m.gguf\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"),
            ApiChatResponse.streamEnd("chatcmpl-x", 123, "m.gguf", "stop", null, null),
        )
        assertEquals(
            "data: {\"id\":\"chatcmpl-x\",\"object\":\"chat.completion.chunk\",\"created\":123,\"model\":\"m.gguf\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"\"},\"finish_reason\":null}]}\n\n",
            ApiChatResponse.event(ApiChatResponse.chunk("chatcmpl-x", 123, "m.gguf", Json.parseToJsonElement("""{"role":"assistant","content":""}""") as JsonObject)),
        )
        // every streamed piece passes through untouched (same object) without tools, even call-looking text
        listOf(StreamingThinkSplitter.Piece(false, "<tool_call>{\"name\":\"x\"}"), StreamingThinkSplitter.Piece(true, "t"), StreamingThinkSplitter.Piece(false, "{"))
            .forEach { p -> assertSame(p, ApiChatResponse.routePiece(null, p)) }
        assertNull(ApiChatResponse.heldOnError(null))
    }

    @Test fun routesKeepOldPathWithoutTools() {
        val r = src("app/src/main/java/com/iris/localai/server/ApiRoutes.kt")
        assertTrue(r.contains("cr.tools?.let { ApiTools.withToolBlock(base, it) } ?: base"))
        assertTrue(r.contains("cr.tools?.let { cr.stop + ApiTools.HALLUCINATED_RESULT } ?: cr.stop"))
        assertTrue(r.contains("val gate = cr.tools?.let { ApiTools.StreamGate() }"))
        assertTrue(r.contains("cr.tools?.let { ApiTools.parseOutput(c.answer, it) }?.takeIf { it.calls.isNotEmpty() }"))
        assertFalse(r.contains("StopSequenceFilter(cr.stop)"))
        // the in-app agent is untouched: the API never sets the parser's app tool list
        assertFalse(src("app/src/main/java/com/iris/localai/server/ApiTools.kt").contains("knownTools ="))
        assertFalse(src("app/src/main/java/com/iris/localai/server/ApiTools.kt").contains("canonicalizeName("))
    }

    // ---------------- tools 解析

    @Test fun toolsParsed() {
        val cr = parse("""{"tools":[$WEATHER,$TIME,{"type":"function","function":{"name":"get_weather"}},{"bogus":1}],"messages":[{"role":"user","content":"北京天气"}],"parallel_tool_calls":true,"x_unknown":1}""")
        val s = cr.tools!!
        assertEquals(listOf("get_weather", "get_time"), s.names)
        assertEquals("查天气", s.functions[0].description)
        assertEquals("object", s.functions[0].parameters!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(ApiTools.Choice.Auto, s.choice)
        assertEquals(ApiTools.Choice.Required, parse("""{"tools":[$WEATHER],"tool_choice":"required","messages":[{"role":"user","content":"x"}]}""").tools!!.choice)
        assertEquals(ApiTools.Choice.Auto, parse("""{"tools":[$WEATHER],"tool_choice":"auto","messages":[{"role":"user","content":"x"}]}""").tools!!.choice)
        assertEquals(ApiTools.Choice.Named("get_weather"),
            parse("""{"tools":[$WEATHER],"tool_choice":{"type":"function","function":{"name":"get_weather"}},"messages":[{"role":"user","content":"x"}]}""").tools!!.choice)
        try {
            parse("""{"tools":[$WEATHER],"tool_choice":{"type":"function","function":{"name":"nope"}},"messages":[{"role":"user","content":"x"}]}""")
            fail()
        } catch (e: HttpError) { assertEquals(400, e.status) }
    }

    @Test fun toolMessagesRendered() {
        val cr = parse("""{"tools":[$WEATHER],"messages":[
            {"role":"system","content":"你是助手"},
            {"role":"user","content":"北京和上海天气"},
            {"role":"assistant","content":null,"tool_calls":[
                {"id":"call_1","type":"function","function":{"name":"get_weather","arguments":"{\"city\":\"北京\"}"}},
                {"id":"call_2","type":"function","function":{"name":"get_weather","arguments":"{\"city\":\"上海\"}"}}]},
            {"role":"tool","tool_call_id":"call_1","content":"晴"},
            {"role":"tool","tool_call_id":"call_2","content":[{"type":"text","text":"雨"}]},
            {"role":"assistant","content":"查一下时间","function_call":{"name":"get_time","arguments":""}},
            {"role":"function","name":"get_time","content":"10:00"},
            {"role":"weird","content":"dropped"}]}""")
        val m = cr.messages
        assertEquals(listOf("system", "user", "assistant", "user", "assistant", "user"), m.map { it.role })
        assertEquals("你是助手", m[0].content)
        assertEquals("<tool_call>\n{\"name\":\"get_weather\",\"arguments\":{\"city\":\"北京\"}}\n</tool_call>\n<tool_call>\n{\"name\":\"get_weather\",\"arguments\":{\"city\":\"上海\"}}\n</tool_call>", m[2].content)
        assertEquals("<tool_response>\n晴\n</tool_response>\n<tool_response>\n雨\n</tool_response>", m[3].content)
        assertEquals("查一下时间\n<tool_call>\n{\"name\":\"get_time\",\"arguments\":{}}\n</tool_call>", m[4].content)
        assertEquals("<tool_response>\n10:00\n</tool_response>", m[5].content)
        // plain assistant text is unchanged in tool mode
        assertEquals("ok", parse("""{"tools":[$WEATHER],"messages":[{"role":"user","content":"x"},{"role":"assistant","content":"ok"}]}""").messages[1].content)
        // non-JSON string arguments survive as a string
        assertTrue(ApiTools.callBlock("f", kotlinx.serialization.json.JsonPrimitive("not json")).contains("\"arguments\":\"not json\""))
    }

    @Test fun promptBlock() {
        val s = parse("""{"tools":[$WEATHER],"messages":[{"role":"user","content":"x"}]}""").tools!!
        val b = ApiTools.systemBlock(s)
        assertTrue(b.contains("<tools>\n{\"type\":\"function\",\"function\":{\"name\":\"get_weather\",\"description\":\"查天气\",\"parameters\":{"))
        assertTrue(b.contains("<tool_call>\n{\"name\": <function-name>, \"arguments\": <args-json-object>}\n</tool_call>"))
        assertTrue(b.contains("If no function is needed"))
        assertTrue(ApiTools.systemBlock(s.copy(choice = ApiTools.Choice.Required)).contains("You must call at least one"))
        assertTrue(ApiTools.systemBlock(s.copy(choice = ApiTools.Choice.Named("get_weather"))).contains("You must call the function \"get_weather\""))
        // appended to the first system message, or a new one in front
        val h1 = ApiTools.withToolBlock(listOf(PromptMessage("system", "S"), PromptMessage("user", "u")), s)
        assertEquals(2, h1.size); assertTrue(h1[0].content.startsWith("S\n\n# Tools")); assertEquals("u", h1[1].content)
        val h2 = ApiTools.withToolBlock(listOf(PromptMessage("user", "u")), s)
        assertEquals(listOf("system", "user"), h2.map { it.role }); assertEquals(b, h2[0].content)
    }

    // ---------------- 输出解析

    @Test fun callsParsedIntoOpenAiJson() {
        val sp = spec("get_weather", "get_time")
        val o = ApiTools.parseOutput("我来查一下。\n<tool_call>\n{\"name\": \"get_weather\", \"arguments\": {\"city\": \"北京\"}}\n</tool_call>", sp, Random(1))
        assertEquals(1, o.calls.size)
        assertEquals("get_weather", o.calls[0].name)
        assertEquals("{\"city\":\"北京\"}", o.calls[0].arguments)
        assertTrue(Regex("^call_[A-Za-z0-9]{24}$").matches(o.calls[0].id))
        assertEquals("我来查一下。", o.content)
        // two calls, no prose → content null; ids differ
        val two = ApiTools.parseOutput("<tool_call>{\"name\":\"get_weather\",\"arguments\":{\"city\":\"A\"}}</tool_call>\n<tool_call>{\"name\":\"get_time\",\"arguments\":{}}</tool_call>", sp)
        assertEquals(listOf("get_weather", "get_time"), two.calls.map { it.name })
        assertNull(two.content)
        assertTrue(two.calls[0].id != two.calls[1].id)
        // OpenAI-style string arguments and other formats the agent parser reads
        assertEquals("{\"city\":\"B\"}", ApiTools.parseOutput("<tool_call>{\"name\":\"get_weather\",\"arguments\":\"{\\\"city\\\":\\\"B\\\"}\"}</tool_call>", sp).calls.single().arguments)
        assertEquals("get_weather", ApiTools.parseOutput("```tool\n{\"tool\":\"get_weather\",\"args\":{\"city\":\"C\"}}\n```", sp).calls.single().name)
        // case-insensitive exact name → the request's spelling
        assertEquals("get_weather", ApiTools.parseOutput("<tool_call>{\"name\":\"Get_Weather\",\"arguments\":{}}</tool_call>", sp).calls.single().name)
        // hallucinated result after the call is not content
        val h = ApiTools.parseOutput("<tool_call>{\"name\":\"get_time\",\"arguments\":{}}</tool_call>\n<tool_response>10:00</tool_response>\n现在 10 点", sp)
        assertEquals(1, h.calls.size); assertNull(h.content)

        // non-stream message JSON
        val msg = ApiTools.messageJson(o, "想")
        assertEquals("assistant", msg["role"]!!.jsonPrimitive.content)
        assertEquals("想", msg["reasoning_content"]!!.jsonPrimitive.content)
        val tc = msg["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals("function", tc["type"]!!.jsonPrimitive.content)
        assertEquals("get_weather", tc["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(tc["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.isString)
        assertEquals(JsonNull, ApiTools.messageJson(two, "")["content"])
        val body = Json.parseToJsonElement(ApiChatResponse.completionBody("id", 1, "m", "raw", "", "stop", ApiChatResponse.usage(1, 2), o)).jsonObject
        val ch = body["choices"]!!.jsonArray[0].jsonObject
        assertEquals("tool_calls", ch["finish_reason"]!!.jsonPrimitive.content)
        assertEquals("我来查一下。", ch["message"]!!.jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test fun unknownToolNameIgnored() {
        val sp = spec("get_weather")
        // the app's own tools (read_file, web_search…) and aliases never map onto request tools
        val t1 = "<tool_call>{\"name\":\"read_file\",\"arguments\":{\"path\":\"a\"}}</tool_call>"
        assertEquals(ApiTools.Output(t1, emptyList()), ApiTools.parseOutput(t1, sp))
        val t2 = "<tool_call>{\"name\":\"weather\",\"arguments\":{}}</tool_call>"
        assertTrue(ApiTools.parseOutput(t2, sp).calls.isEmpty())
        val t3 = "<tool_call>{\"name\":\"get_wether\",\"arguments\":{}}</tool_call>" // no fuzzy fix
        assertTrue(ApiTools.parseOutput(t3, sp).calls.isEmpty())
        // an unknown call next to a valid one: only the valid one is returned
        val mix = ApiTools.parseOutput("<tool_call>{\"name\":\"nope\",\"arguments\":{}}</tool_call>\n<tool_call>{\"name\":\"get_weather\",\"arguments\":{\"city\":\"X\"}}</tool_call>", sp)
        assertEquals(listOf("get_weather"), mix.calls.map { it.name })
        // plain answers and JSON data stay plain content
        listOf("北京今天晴。", "{\"name\":\"Bob\",\"age\":3}", "```json\n{\"a\":1}\n```").forEach { t ->
            assertEquals(t, ApiTools.Output(t, emptyList()), ApiTools.parseOutput(t, sp))
        }
    }

    @Test fun callIds() {
        val a = ApiTools.newCallId(Random(7)); val b = ApiTools.newCallId(Random(7))
        assertEquals(a, b)
        assertTrue(Regex("^call_[A-Za-z0-9]{24}$").matches(ApiTools.newCallId()))
        assertTrue(ApiTools.newCallId() != ApiTools.newCallId())
    }

    // ---------------- 流式扣留

    private fun stream(sp: ApiTools.Spec, vararg pieces: String): Pair<String, List<String>> {
        val g = ApiTools.StreamGate()
        val sent = StringBuilder()
        pieces.forEach { p -> ApiChatResponse.routePiece(g, StreamingThinkSplitter.Piece(false, p))?.let { sent.append(it.text) } }
        return sent.toString() to ApiChatResponse.streamEnd("id", 1, "m", "stop", g, sp, Random(3))
    }

    @Test fun streamingHoldBack() {
        val sp = spec("get_weather")
        // call after prose: prose streams, the call is held and sent as tool_calls
        val (sent, end) = stream(sp, "好的，", "我查一下", "<tool", "_call>\n{\"name\":\"get_", "weather\",\"arguments\":{\"city\":\"北京\"}}\n</tool_call>")
        assertEquals("好的，我查一下", sent)
        assertEquals(2, end.size)
        val d = Json.parseToJsonElement(end[0].removePrefix("data: ").trim()).jsonObject["choices"]!!.jsonArray[0].jsonObject
        assertEquals(JsonNull, d["finish_reason"])
        val call = d["delta"]!!.jsonObject["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals(0, call["index"]!!.jsonPrimitive.content.toInt())
        assertTrue(call["id"]!!.jsonPrimitive.content.startsWith("call_"))
        assertEquals("get_weather", call["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("{\"city\":\"北京\"}", call["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)
        assertTrue(end[1].contains("\"delta\":{},\"finish_reason\":\"tool_calls\""))

        // no call: same text overall, normal finish
        val (s2, e2) = stream(sp, "北京", "今天<", "b>晴</b>")
        assertEquals("北京今天<b>晴</b>", s2 + e2.dropLast(1).joinToString("") { Json.parseToJsonElement(it.removePrefix("data: ").trim()).jsonObject["choices"]!!.jsonArray[0].jsonObject["delta"]!!.jsonObject["content"]!!.jsonPrimitive.content })
        assertTrue(e2.last().contains("\"finish_reason\":\"stop\""))

        // a held-back possible marker that turns out not to be one is released
        val g = ApiTools.StreamGate()
        assertEquals("a", g.push("a<tool"))
        assertEquals("<toolbox", g.push("box"))

        // a reply opening with `{` is held (bare JSON call) and released when it is not a call
        val (s3, e3) = stream(sp, "{\"a\":", "1}")
        assertEquals("", s3)
        assertTrue(e3[0].contains("\"content\":\"{\\\"a\\\":1}\""))
        assertTrue(e3.last().contains("\"finish_reason\":\"stop\""))

        // a call to an unknown tool: the held text is released as content
        val (s4, e4) = stream(sp, "x <tool_call>{\"name\":\"nope\",\"arguments\":{}}</tool_call>")
        assertEquals("x ", s4)
        assertTrue(e4[0].contains("nope"))
        assertTrue(e4.last().contains("\"finish_reason\":\"stop\""))

        // reasoning is never held
        val g5 = ApiTools.StreamGate()
        g5.push("<tool_call>")
        val r = StreamingThinkSplitter.Piece(true, "<tool_call>思考")
        assertSame(r, ApiChatResponse.routePiece(g5, r))
        assertEquals(null, ApiChatResponse.routePiece(g5, StreamingThinkSplitter.Piece(false, "more")))
        assertEquals("more", ApiChatResponse.heldOnError(g5)!!.removePrefix("<tool_call>"))
    }

    @Test fun requiredWithoutCallIsPlainContent() {
        val sp = ApiTools.Spec(listOf(ApiTools.Fn("get_weather", null, null)), ApiTools.Choice.Required)
        assertEquals(ApiTools.Output("我不知道", emptyList()), ApiTools.parseOutput("我不知道", sp))
        val (sent, end) = stream(sp, "我不", "知道")
        assertEquals("我不知道", sent)
        assertEquals(1, end.size)
    }

    @Test fun jsonArrayHelpers() {
        val arr: JsonArray = ApiTools.toolCallsJson(listOf(ApiTools.Call("call_a", "f", "{}")), withIndex = true)
        assertEquals("""[{"index":0,"id":"call_a","type":"function","function":{"name":"f","arguments":"{}"}}]""", arr.toString())
    }
}
