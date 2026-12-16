package com.iris.localai.v36

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.ThinkLevel
import com.iris.localai.engine.remote.RemoteEngine
import com.iris.localai.engine.remote.RemoteRequest
import com.iris.localai.engine.remote.RemoteThinking
import com.iris.localai.engine.remote.RemoteThinking.Style
import com.iris.localai.ui.chat.ThinkToggle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.7：云端模型思考（GitHub #34）、通知小图标、游鱼 / ☰ 胶囊省电、删掉的多余代码。 */
class V3060701Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()

    private fun sampling(off: Boolean = false, effort: Int = 0) = SamplingConfig(
        temperature = 0.7f, topP = 0.95f, topK = 40, minP = 0.05f, repeatPenalty = 1.1f,
        maxNewTokens = 2048, disableThinking = off, thinkEffort = effort,
    )

    // ---- 云端思考：按地址认供应商
    @Test fun styleByHost() {
        assertEquals(Style.DEEPSEEK, RemoteThinking.style("https://api.deepseek.com/v1"))
        assertEquals(Style.DEEPSEEK, RemoteThinking.style("https://api.deepseek.com"))
        assertEquals(Style.ENABLE_FLAG, RemoteThinking.style("https://api.siliconflow.cn/v1/"))
        assertEquals(Style.ENABLE_FLAG, RemoteThinking.style("https://dashscope.aliyuncs.com/compatible-mode/v1"))
        assertEquals(Style.OPENROUTER, RemoteThinking.style("https://openrouter.ai/api/v1"))
        assertEquals(Style.THINKING_TYPE, RemoteThinking.style("https://open.bigmodel.cn/api/paas/v4"))
        assertEquals(Style.THINKING_TYPE, RemoteThinking.style("https://ark.cn-beijing.volces.com/api/v3"))
        assertEquals(Style.OPENAI, RemoteThinking.style("https://api.openai.com/v1"))
        assertEquals(Style.GEMINI, RemoteThinking.style("https://generativelanguage.googleapis.com/v1beta/openai"))
        assertEquals(Style.GENERIC, RemoteThinking.style("http://192.168.1.5:8080/v1"))
        // 只认域名本身，不被路径 / 相似域名骗
        assertEquals(Style.GENERIC, RemoteThinking.style("https://notdeepseek.com.example.org/v1"))
        assertEquals(Style.GENERIC, RemoteThinking.style("https://relay.example.com/deepseek.com/v1"))
    }

    @Test fun paramsPerStyle() {
        fun p(s: Style, on: Boolean, lv: Int = 0) = JsonObject(RemoteThinking.params(s, on, lv))
        assertEquals("enabled", p(Style.DEEPSEEK, true)["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("disabled", p(Style.DEEPSEEK, false)["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("max", p(Style.DEEPSEEK, true, 3)["reasoning_effort"]!!.jsonPrimitive.content)
        assertNull(p(Style.DEEPSEEK, false, 3)["reasoning_effort"])
        assertEquals(true, p(Style.ENABLE_FLAG, true)["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals(false, p(Style.ENABLE_FLAG, false)["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals(1024, p(Style.ENABLE_FLAG, true, 1)["thinking_budget"]!!.jsonPrimitive.content.toInt())
        assertNull(p(Style.ENABLE_FLAG, true, 3)["thinking_budget"])
        assertEquals("disabled", p(Style.THINKING_TYPE, false)["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val or = p(Style.OPENROUTER, true, 2)["reasoning"]!!.jsonObject
        assertEquals(true, or["enabled"]!!.jsonPrimitive.boolean); assertEquals("medium", or["effort"]!!.jsonPrimitive.content)
        assertEquals(false, p(Style.OPENROUTER, false)["reasoning"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
        // OpenAI：关着什么都不带（推理模型关不掉，只隐藏）
        assertTrue(p(Style.OPENAI, false).isEmpty())
        assertEquals("medium", p(Style.OPENAI, true)["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("none", p(Style.GEMINI, false)["reasoning_effort"]!!.jsonPrimitive.content)
        val g = p(Style.GENERIC, true, 1)
        assertEquals(true, g["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals(true, g["chat_template_kwargs"]!!.jsonObject["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals("low", g["reasoning_effort"]!!.jsonPrimitive.content)
        assertNull(p(Style.GENERIC, true, 0)["reasoning_effort"])
    }

    @Test fun bodyCarriesThinking() {
        val h = listOf(PromptMessage(PromptMessage.USER, "hi"))
        val on = Json.parseToJsonElement(RemoteRequest.body("deepseek-flash", h, sampling(), thinking = Style.DEEPSEEK)).jsonObject
        assertEquals("enabled", on["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val off = Json.parseToJsonElement(RemoteRequest.body("deepseek-flash", h, sampling(off = true, effort = 0), thinking = Style.DEEPSEEK)).jsonObject
        assertEquals("disabled", off["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        // 不带（被拒过 / 旧调用）：和 3.6.6 一样
        val plain = Json.parseToJsonElement(RemoteRequest.body("m", h, sampling())).jsonObject
        assertFalse("thinking" in plain || "enable_thinking" in plain || "reasoning_effort" in plain)
        assertEquals(JsonPrimitive(true), plain["stream"])
        assertTrue(RemoteThinking.retryWithout(400) && RemoteThinking.retryWithout(422))
        assertFalse(RemoteThinking.retryWithout(401) || RemoteThinking.retryWithout(429) || RemoteThinking.retryWithout(500))
    }

    @Test fun thinkButtonAndLevels() {
        // 思考按钮：云端模型报 supportsThinking = true → 可点
        assertTrue(ThinkToggle.enabled(ready = true, supports = true, thinkAlways = false))
        // 档位原样给服务端；本机不按 token 截断思考
        assertEquals(0, ThinkLevel.budget(ThinkLevel.LOW, 2048, RemoteEngine.THINK_KIND))
        assertEquals(2, ThinkLevel.effort(ThinkLevel.MID, RemoteEngine.THINK_KIND))
        // 3.7.0：「过热暂停 / 少算」(CoolDown) 删除，档位不再随温度变
        val eng = src("engine/remote/RemoteEngine.kt")
        assertTrue(eng.contains("supportsThinking = true, thinkEffort = THINK_KIND"))
        assertTrue(eng.contains("RemoteThinking.retryWithout(code)") && eng.contains("noThinkParams += thinkKey"))
        assertTrue(src("engine/EngineManager.kt").contains("thinkEffort = if (disableThinking) 0 else ThinkLevel.effort(settings.current.thinkLevel, readyDetails?.thinkEffort.orEmpty())"))
    }

    // ---- 通知小图标统一白色单色
    @Test fun notificationIcons() {
        val root = file("src/main/java")
        val bad = root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.flatMap { f ->
            f.readLines().filter { "setSmallIcon(" in it && "R.drawable.ic_stat_iris" !in it }.map { f.name + ": " + it.trim() }
        }.toList()
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        // 悬浮球本身仍用 ic_iris_mark（白色着色），别误删
        assertTrue(src("floating/FloatingService.kt").contains("setImageResource(R.drawable.ic_iris_mark)"))
        assertTrue(res("drawable/ic_stat_iris.xml").contains("#FFFFFFFF"))
    }

    // ---- 游鱼：3.6.7 第 2 包整个换成太阳系背景（HomeFish.kt 已删，逐点对比测试随之去掉，见 V3060702Test）

    // ---- ☰ 胶囊：动画值不在组合里读
    @Test fun capsuleNoPerFrameRecompose() {
        val ui = src("ui/chat/MenuCapsule.kt")
        assertFalse(ui.contains("if (!state.open && p.value <= 0f) return"))
        assertTrue(ui.contains("derivedStateOf { state.open || p.value > 0f }"))
        assertTrue(ui.contains(".layout { m, _ ->") && ui.contains("CapsuleShape { geom().radius }"))
        assertFalse(ui.contains("val v = p.value\n        val lin"))
    }

    // ---- 删掉的多余东西
    @Test fun deadCodeGone() {
        assertFalse(src("ui/chat/ComposerControls.kt").contains("fun speedBackground"))
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("hueMatrix"))
        assertFalse(src("ui/chat/MenuCapsuleLogic.kt").contains("START_SCALE_"))
        assertFalse(src("agent/core/AgentLoop.kt").contains("const val ASK_FIRST"))
        val zh = res("values/strings.xml")
        for (k in listOf("b365_n1", "b365_n2", "chat_92a62b", "settings_9efdd4", "settings_37200b", "agent_6b1d8b"))
            assertFalse(k, zh.contains("name=\"$k\""))
    }

    @Test fun release() {
        assertEquals("3.6.7", UpdateNotes.find("3.6.7")!!.version) // 3.7.0 起不再是第一条
        assertEquals(4, UpdateNotes.find("3.6.7")!!.items.size) // 第 2 包加 b367_n4
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3060701) // 3.6.7 起往上走
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            for (k in listOf("b367_n1", "b367_n2", "b367_n3")) assertTrue("$d $k", res("$d/strings.xml").contains("name=\"$k\""))
    }
}
