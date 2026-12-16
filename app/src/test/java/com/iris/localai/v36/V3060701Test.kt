package com.iris.localai.v36

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.ThinkLevel
import com.iris.localai.engine.remote.RemoteEngine
import com.iris.localai.engine.remote.RemoteRequest
import com.iris.localai.engine.remote.RemoteThinking
import com.iris.localai.engine.remote.RemoteThinking.Style
import com.iris.localai.engine.resources.CoolDown
import com.iris.localai.ui.chat.ThinkToggle
import com.iris.localai.ui.components.FishSwim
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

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
        assertEquals(3, CoolDown.effort(3, hasLevels = false, hot = true))
        val eng = src("engine/remote/RemoteEngine.kt")
        assertTrue(eng.contains("supportsThinking = true, thinkEffort = THINK_KIND"))
        assertTrue(eng.contains("RemoteThinking.retryWithout(code)") && eng.contains("noThinkParams += thinkKey"))
        assertTrue(src("engine/EngineManager.kt").contains("RemoteEngine.THINK_KIND, CoolDown.hotNow()"))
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

    // ---- 游鱼：分段缓存 + 外框跳过，结果与逐段全算完全一样
    private fun reference(f: FishSwim.Fish, px: Float, py: Float): Float {
        val s = f.sampled
        if (s.size < 2) return 0f
        var best = Float.MAX_VALUE; var bestT = 0f; var side = 0f; var acc = 0f
        val total = run { var t = 0f; for (i in 1 until s.size) t += s[i].dist(s[i - 1]); max(t, 1f) }
        for (i in 1 until s.size) {
            val a = s[i - 1]; val b = s[i]
            val abx = b.x - a.x; val aby = b.y - a.y; val l2 = abx * abx + aby * aby; val seg = sqrt(l2)
            val u = if (l2 > 0f) (((px - a.x) * abx + (py - a.y) * aby) / l2).coerceIn(0f, 1f) else 0f
            val d = hypot(px - (a.x + abx * u), py - (a.y + aby * u))
            if (d < best) { best = d; bestT = (acc + seg * u) / total; side = (abx * (py - a.y) - aby * (px - a.x)) }
            acc += seg
        }
        val hw = FishSwim.halfWidth(bestT, f.width)
        if (hw <= 0f || best > hw) return 0f
        val lat = (best / hw) * (if (side >= 0f) 1f else -1f)
        val spot = if (Math.floorMod((px * 0.37f).toInt() * 73 + (py * 0.41f).toInt() * 151 + f.seed, 11) == 0) 0.35f else 0f
        return (0.55f - 0.35f * lat + spot).coerceIn(0.15f, 1f) * (1f - 0.5f * (best / hw).pow(4))
    }

    @Test fun fishSameAsBruteForce() {
        val f = FishSwim.Fish(200f, 300f, 0.7f, 40f, 160f, 14f, 5, 1)
        var hits = 0
        repeat(6) { round ->
            repeat(60) { FishSwim.step(f, 1f / 20f, 600f, 900f, { n -> FishSwim.hash01(n + round) }) }
            assertEquals(f.sampled.size - 1, f.segAx.size)
            var y = f.minY - 20f
            while (y <= f.maxY + 20f) {
                var x = f.minX - 20f
                while (x <= f.maxX + 20f) {
                    val a = FishSwim.density(f, x, y); val b = reference(f, x, y)
                    assertEquals("($x,$y)", b, a, 1e-4f)
                    if (a > 0f) hits++
                    x += 3f
                }
                y += 3f
            }
        }
        assertTrue(hits > 100)
        // 外框一定盖住身体最宽处（halfWidth ≤ reach）
        for (i in 0..100) assertTrue(FishSwim.halfWidth(i / 100f, 10f) <= FishSwim.reach(10f))
        assertTrue(src("ui/components/HomeFish.kt").contains("prepare(f)"))
    }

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
        assertEquals("3.6.7", UpdateNotes.RELEASES.first().version)
        assertEquals(3, UpdateNotes.RELEASES.first().items.size)
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(g.contains("versionCode = 3060701") && g.contains("versionName = \"3.6.7\""))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            for (k in listOf("b367_n1", "b367_n2", "b367_n3")) assertTrue("$d $k", res("$d/strings.xml").contains("name=\"$k\""))
    }
}
