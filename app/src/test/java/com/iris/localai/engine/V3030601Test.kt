package com.iris.localai.engine

import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.remote.RemoteErrors
import com.iris.localai.engine.remote.RemoteIds
import com.iris.localai.engine.remote.RemoteModelList
import com.iris.localai.engine.remote.RemotePresets
import com.iris.localai.engine.remote.RemoteProvider
import com.iris.localai.engine.remote.RemoteProviders
import com.iris.localai.engine.remote.RemoteRequest
import com.iris.localai.engine.remote.RemoteUrls
import com.iris.localai.engine.remote.SseEvent
import com.iris.localai.engine.remote.SseParser
import com.iris.localai.engine.remote.ThinkWrap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.6（3030601）：外部模型（OpenAI 兼容）——地址、请求体、SSE、/models、错误归类、接入点。 */
class V3030601Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    // ---- 地址
    @Test fun urls() {
        assertEquals("https://api.deepseek.com/v1/chat/completions", RemoteUrls.chat("https://api.deepseek.com/v1"))
        assertEquals("https://api.deepseek.com/v1/chat/completions", RemoteUrls.chat("https://api.deepseek.com/v1/"))
        assertEquals("https://api.deepseek.com/v1/chat/completions", RemoteUrls.chat(" https://api.deepseek.com/v1/chat/completions "))
        assertEquals("https://api.siliconflow.cn/v1/models", RemoteUrls.models("https://api.siliconflow.cn/v1///"))
        assertEquals("https://openrouter.ai/api/v1/models", RemoteUrls.models("https://openrouter.ai/api/v1/models"))
        assertEquals("http://192.168.1.5:8080/v1", RemoteUrls.normalizeBase("http://192.168.1.5:8080/v1/"))
        assertTrue(RemoteUrls.valid("https://api.deepseek.com"))
        assertTrue(RemoteUrls.valid("http://127.0.0.1:11434/v1"))
        assertFalse(RemoteUrls.valid("api.deepseek.com/v1"))
        assertFalse(RemoteUrls.valid("https://"))
        assertFalse(RemoteUrls.valid(""))
        assertTrue(RemoteUrls.insecure("http://x.y"))
        assertFalse(RemoteUrls.insecure("https://x.y"))
    }

    @Test fun presets() {
        assertEquals(listOf("DeepSeek", "硅基流动", "OpenRouter"), RemotePresets.ALL.map { it.name })
        RemotePresets.ALL.forEach { assertTrue(it.baseUrl, RemoteUrls.valid(it.baseUrl)) }
    }

    // ---- 条目 id
    @Test fun ids() {
        val f = RemoteIds.fileName("abc", "deepseek/deepseek-r1:free")
        assertEquals("api:abc/deepseek/deepseek-r1:free", f)
        assertEquals("abc" to "deepseek/deepseek-r1:free", RemoteIds.parse(f))
        assertTrue(RemoteIds.isRemote(f))
        assertFalse(RemoteIds.isRemote("qwen3-4b-q4_k_m.gguf"))
        assertNull(RemoteIds.parse("qwen.gguf"))
        assertNull(RemoteIds.parse("api:abc/"))
        assertNull(RemoteIds.parse("api:/x"))
        val ms = RemoteProviders.toModels(listOf(RemoteProvider("p1", "DeepSeek", "https://api.deepseek.com/v1", listOf("deepseek-chat", "deepseek-reasoner"))))
        assertEquals(2, ms.size)
        assertTrue(ms.all { it.format == ModelFormat.REMOTE && it.isRemote && it.quantization == null && !it.isFolder })
        assertEquals("deepseek-chat", ms[0].displayName)
        assertEquals("api:p1/deepseek-reasoner", ms[1].fileName)
        assertTrue(ms[1].path.startsWith(RemoteIds.PATH_PREFIX))
    }

    // ---- 请求体
    private fun sampling(seed: Int = -1, pp: Float = 0f) = SamplingConfig(
        temperature = 0.7f, topP = 0.95f, topK = 40, minP = 0.05f, repeatPenalty = 1.1f,
        maxNewTokens = 2048, disableThinking = false, seed = seed, presencePenalty = pp,
    )

    @Test fun messages() {
        val h = listOf(
            PromptMessage(PromptMessage.SYSTEM, "你是助手"),
            PromptMessage(PromptMessage.USER, "你好"),
            PromptMessage(PromptMessage.ASSISTANT, "<think>想一想</think>你好！"),
            PromptMessage(PromptMessage.USER, "第一句"),
            PromptMessage(PromptMessage.USER, "第二句"),
            PromptMessage(PromptMessage.ASSISTANT, "<think>没写完"),
            PromptMessage("tool", "结果"),
        )
        val m = RemoteRequest.messages(h)
        assertEquals(listOf("system", "user", "assistant", "user"), m.map { it.first })
        assertEquals("你好！", m[2].second)
        assertEquals("第一句\n\n第二句\n\n结果", m[3].second)
    }

    @Test fun body() {
        val o = Json.parseToJsonElement(RemoteRequest.body("deepseek-chat", listOf(PromptMessage(PromptMessage.USER, "hi")), sampling())).jsonObject
        assertEquals("deepseek-chat", o["model"]!!.jsonPrimitive.content)
        assertEquals("true", o["stream"]!!.jsonPrimitive.content)
        assertEquals(1, o["messages"]!!.jsonArray.size)
        assertTrue(o.containsKey("temperature"))
        assertTrue(o.containsKey("top_p"))
        assertFalse(o.containsKey("max_tokens"))
        assertFalse(o.containsKey("seed"))
        assertFalse(o.containsKey("presence_penalty"))
        val o2 = Json.parseToJsonElement(RemoteRequest.body("m", emptyList(), sampling(seed = 7, pp = 0.5f))).jsonObject
        assertEquals("7", o2["seed"]!!.jsonPrimitive.content)
        assertTrue(o2.containsKey("presence_penalty"))
    }

    // ---- SSE
    @Test fun sse() {
        assertEquals(listOf(SseEvent.Content("你好")), SseParser.parseLine("""data: {"choices":[{"index":0,"delta":{"content":"你好"}}]}"""))
        assertEquals(listOf(SseEvent.Reasoning("嗯")), SseParser.parseLine("""data:{"choices":[{"delta":{"content":null,"reasoning_content":"嗯"}}]}"""))
        assertEquals(listOf(SseEvent.Reasoning("r")), SseParser.parseLine("""data: {"choices":[{"delta":{"reasoning":"r","content":""}}]}"""))
        assertEquals(listOf(SseEvent.Done), SseParser.parseLine("data: [DONE]"))
        assertTrue(SseParser.parseLine(": keep-alive").isEmpty())
        assertTrue(SseParser.parseLine("").isEmpty())
        assertTrue(SseParser.parseLine("event: ping").isEmpty())
        assertTrue(SseParser.parseLine("data: not json").isEmpty())
        val fin = SseParser.parseLine("""data: {"choices":[{"delta":{},"finish_reason":"length"}],"usage":{"completion_tokens":42}}""")
        assertEquals(listOf(SseEvent.Finish(StopReason.MAX_TOKENS), SseEvent.Usage(42)), fin)
        assertEquals(listOf(SseEvent.Finish(StopReason.END)), SseParser.parseLine("""data: {"choices":[{"delta":{},"finish_reason":"stop"}]}"""))
        assertEquals(listOf(SseEvent.Error("Rate limit")), SseParser.parseLine("""data: {"error":{"message":"Rate limit","code":429}}"""))
        // 非流式整段 JSON
        assertEquals(listOf(SseEvent.Content("ok"), SseEvent.Finish(StopReason.END)),
            SseParser.parseChunk("""{"choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""))
        // \r\n 结尾
        assertEquals(listOf(SseEvent.Content("a")), SseParser.parseLine("data: {\"choices\":[{\"delta\":{\"content\":\"a\"}}]}\r"))
    }

    @Test fun thinkWrap() {
        val w = ThinkWrap()
        val out = StringBuilder()
        out.append(w.reasoning("先想")).append(w.reasoning("再想")).append(w.content("答案")).append(w.content("。")).append(w.close())
        assertEquals("<think>先想再想</think>答案。", out.toString())
        val w2 = ThinkWrap()
        assertEquals("<think>x", w2.reasoning("x"))
        assertTrue(w2.inThink)
        assertEquals("</think>", w2.close())
        assertEquals("", w2.close())
    }

    // ---- /models
    @Test fun modelList() {
        assertEquals(listOf("deepseek-chat", "deepseek-reasoner"),
            RemoteModelList.parse("""{"object":"list","data":[{"id":"deepseek-reasoner","object":"model"},{"id":"deepseek-chat"}]}"""))
        assertEquals(listOf("a", "b"), RemoteModelList.parse("""{"models":[{"name":"b"},{"name":"a"},{"name":"a"}]}"""))
        assertEquals(listOf("x"), RemoteModelList.parse("""["x"," "]"""))
        assertTrue(RemoteModelList.parse("<html>").isEmpty())
        assertTrue(RemoteModelList.parse("""{"data":"nope"}""").isEmpty())
    }

    // ---- 错误
    @Test fun errors() {
        assertEquals(RemoteErrors.Kind.KEY, RemoteErrors.ofHttp(401))
        assertEquals(RemoteErrors.Kind.KEY, RemoteErrors.ofHttp(403))
        assertEquals(RemoteErrors.Kind.BALANCE, RemoteErrors.ofHttp(402))
        assertEquals(RemoteErrors.Kind.NOT_FOUND, RemoteErrors.ofHttp(404))
        assertEquals(RemoteErrors.Kind.RATE, RemoteErrors.ofHttp(429))
        assertEquals(RemoteErrors.Kind.SERVER, RemoteErrors.ofHttp(503))
        assertEquals(RemoteErrors.Kind.BAD_REQUEST, RemoteErrors.ofHttp(400))
        assertEquals(RemoteErrors.Kind.OTHER, RemoteErrors.ofHttp(418))
        assertEquals(RemoteErrors.Kind.NETWORK, RemoteErrors.ofThrowable(java.net.UnknownHostException("x")))
        assertEquals(RemoteErrors.Kind.NETWORK, RemoteErrors.ofThrowable(java.net.ConnectException("x")))
        assertEquals(RemoteErrors.Kind.TIMEOUT, RemoteErrors.ofThrowable(java.net.SocketTimeoutException("x")))
        assertEquals(RemoteErrors.Kind.OTHER, RemoteErrors.ofThrowable(IllegalStateException()))
        assertEquals("Authentication Fails", RemoteErrors.detail("""{"error":{"message":"Authentication Fails","type":"auth"}}"""))
        assertEquals("bad", RemoteErrors.detail("""{"error":"bad"}"""))
        assertEquals("Model does not exist", RemoteErrors.detail("""{"code":20012,"message":"Model does not exist"}"""))
        assertNull(RemoteErrors.detail("<html><body>502</body></html>"))
        assertNull(RemoteErrors.detail(null))
        assertTrue(RemoteErrors.detail("x".repeat(500))!!.length <= RemoteErrors.MAX_DETAIL)
        assertEquals("key *** wrong", RemoteErrors.scrub("key sk-abcdef123 wrong", "sk-abcdef123"))
    }

    // ---- 接入点
    @Test fun wiring() {
        assertTrue(root("app/src/full/java/com/iris/localai/engine/EngineFactory.kt").contains("ModelFormat.REMOTE -> com.iris.localai.engine.remote.RemoteEngine(context)"))
        assertTrue(src("ui/chat/ChatTopBar.kt").contains("ModelFormat.REMOTE -> \"API\""))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("vm.pickerModels.collectAsStateWithLifecycle()"))
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("if (cfg.warmup && model.format != ModelFormat.REMOTE)"))
        assertTrue(em.contains("if (model.format == ModelFormat.REMOTE) return MemoryPreflight.Verdict"))
        assertTrue(src("data/ModelRepository.kt").contains("?: remoteFind(n)"))
        // 密钥：Keystore 加密，不写日志
        val store = src("engine/remote/RemoteProviders.kt")
        assertTrue(store.contains("AndroidKeyStore") && store.contains("AES/GCM/NoPadding"))
        val engine = src("engine/remote/RemoteEngine.kt")
        assertFalse(store.contains("Log.") || engine.contains("Log.") || engine.contains("AppLog"))
        assertTrue(root("app/src/main/AndroidManifest.xml").contains("android:allowBackup=\"false\""))
        // 本机 API 服务端不碰外部模型
        File("app/src/main/java/com/iris/localai/server").let { if (it.exists()) it else File("../app/src/main/java/com/iris/localai/server") }
            .walkTopDown().filter { it.isFile }.forEach { assertFalse(it.name, it.readText().contains("engine.remote")) }
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("onOpen(SettingsPage.REMOTE)"))
        assertTrue(Backend.FALLBACK_ORDER.isNotEmpty())
        val opts = BackendCapabilities.options(ModelFormat.REMOTE, "api:p/m", BackendEnvironment(false, null, false, true))
        assertEquals(listOf(Backend.CPU), opts.filter { it.available }.map { it.backend })
        assertNull(BackendCapabilities.contextShiftUnsupported(ModelFormat.REMOTE))
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = 30306\\d\\d").containsMatchIn(g)); assertTrue(g.contains("versionName = \"3.3.6\""))
        val first = com.iris.localai.data.UpdateNotes.RELEASES.first()
        assertEquals("3.3.6", first.version)
        assertTrue(first.items.size >= 2)
        assertTrue(first.items.none { it.text.contains("未测试") || it.text.contains("SSE") || it.text.contains("API") })
        assertTrue(root("CHANGELOG.md").contains("## 3.3.6"))
    }
}
