package com.iris.localai.v40

import com.iris.localai.engine.StopReason
import com.iris.localai.engine.litert.LiteRtCtxGuard
import com.iris.localai.util.thinking.ApiThinkOnly
import com.iris.localai.util.thinking.ThinkOnlyPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第10包（4000049）引擎区：LiteRT 上下文守卫按实际用量算、主动停报上下文已满；缺组件 / 通知 / 语音固定句不再写死中文。 */
class V4000049EngineTest {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun file(p: String) = File(root, p).readText()
    private fun main(p: String) = file("app/src/main/java/com/iris/localai/$p")
    private val litert get() = file("app/src/full/java/com/iris/localai/engine/litert/LiteRtEngine.kt")
    private val dirs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    // ---- LiteRtCtxGuard 纯函数 ----

    @Test fun imageTokens() {
        assertEquals(0, LiteRtCtxGuard.imageTokens(0))
        assertEquals(0, LiteRtCtxGuard.imageTokens(-1))
        assertEquals(LiteRtCtxGuard.IMG_TOKENS, LiteRtCtxGuard.imageTokens(1))
        assertEquals(2 * LiteRtCtxGuard.IMG_TOKENS, LiteRtCtxGuard.imageTokens(2))
        assertTrue("视觉 token 要保守估", LiteRtCtxGuard.IMG_TOKENS >= 256)
    }

    @Test fun promptTokensUsesRuntimeCount() {
        // 拿不到实际数（或无效）只按估算
        assertEquals(1000, LiteRtCtxGuard.promptTokens(1000, null, 50))
        assertEquals(1000, LiteRtCtxGuard.promptTokens(1000, -1, 50))
        // KV 里有旧思考：实际数 + 本条消息更大，取它
        assertEquals(2050, LiteRtCtxGuard.promptTokens(1000, 2000, 50))
        // 估算更大时取估算
        assertEquals(3000, LiteRtCtxGuard.promptTokens(3000, 2000, 50))
        assertEquals(1000, LiteRtCtxGuard.promptTokens(1000, 0, 50))
    }

    @Test fun shouldRebuildWhenReuseNearlyFull() {
        // 4096 窗口，余量 256：复用后只剩 340 < 1024，而重建只占 1500 → 重建
        assertTrue(LiteRtCtxGuard.shouldRebuild(4096, 3500, 1500))
        // 空间够，继续复用
        assertFalse(LiteRtCtxGuard.shouldRebuild(4096, 2000, 1500))
        // 重建也省不出空间，就不重建（预算会让回复早停）
        assertFalse(LiteRtCtxGuard.shouldRebuild(4096, 3500, 3500))
        assertFalse(LiteRtCtxGuard.shouldRebuild(4096, 3500, 3600))
    }

    @Test fun budgetUnchanged() {
        assertEquals(8192 - 3100 - 512, LiteRtCtxGuard.budget(8192, 3100))
        assertEquals(4096 - 1000 - 256, LiteRtCtxGuard.budget(4096, 1000))
        assertEquals(64, LiteRtCtxGuard.budget(4096, 9000))
        assertEquals(128, LiteRtCtxGuard.margin(1024))
        assertEquals(512, LiteRtCtxGuard.margin(8192))
        // 带图时预算变小
        val noImg = LiteRtCtxGuard.budget(4096, 1000)
        val twoImg = LiteRtCtxGuard.budget(4096, 1000 + LiteRtCtxGuard.imageTokens(2))
        assertEquals(noImg - 600, twoImg)
    }

    // ---- LiteRtEngine 接线 ----

    @Test fun litertWiring() {
        val s = litert
        assertTrue(s.contains("conversation?.getTokenCount()"))
        assertTrue(s.contains("LiteRtCtxGuard.promptTokens(") && s.contains("LiteRtCtxGuard.shouldRebuild(") && s.contains("LiteRtCtxGuard.imageTokens("))
        assertTrue(s.contains("LiteRtCtxGuard.budget(maxTokens, if (reuse) reusePrompt else estTokens)"))
        // 主动停 = 上下文满，不再当成达到回复长度
        assertTrue(s.contains("ctxFull -> StopReason.CONTEXT_FULL"))
        assertTrue(s.contains("Triple(StopReason.CONTEXT_FULL, null, null)"))
        assertFalse(s.contains("|| ctxFull"))
        assertFalse(s.contains("Triple(StopReason.MAX_TOKENS, null, null)"))
        // 发出去的图和估算用的是同一份
        assertTrue(s.contains("val images = sendImages"))
    }

    // ---- 缺组件提示（P1-2）----

    @Test fun missingComponentTexts() {
        val c = main("components/Components.kt")
        assertFalse(c.contains("const val MISSING_"))
        assertFalse(c.contains("需先下载"))
        listOf("compat", "litert", "voice", "npu").forEach { assertTrue(it, c.contains("I18n.s(R.string.b710_miss_$it)")) }
        // 判断缺兼容组件用标志，不比文字
        assertTrue(c.contains("compatMissing = true"))
        val native = main("engine/llama/LlamaNative.kt")
        assertTrue(native.contains("Components.loadCompat(appContext)"))
        assertTrue(native.contains("compatMissing = err != null && com.iris.localai.components.Components.compatMissing"))
        val engine = main("engine/llama/LlamaEngine.kt")
        assertTrue(engine.contains("if (LlamaNative.compatMissing) com.iris.localai.components.Components.askMissing(com.iris.localai.components.Components.Id.COMPAT)"))
        assertFalse(engine.contains("== com.iris.localai.components.Components.MISSING_COMPAT"))
    }

    // ---- 通知 / 聊天提示（system P1-2）----

    @Test fun noticesNotHardcoded() {
        val keep = main("service/LoadKeepAliveService.kt")
        assertFalse(keep.contains("编译完成前") || keep.contains("?: \"模型\""))
        assertTrue(keep.contains("R.string.b710_keep_running") && keep.contains("R.string.b710_model"))
        val bg = main("util/io/BackgroundGuard.kt")
        assertFalse(bg.contains("后台被系统暂停"))
        assertTrue(bg.contains("val STALL_NOTICE: String get() = I18n.s(R.string.b710_stall)"))
        val think = main("util/thinking/ThinkOnly.kt")
        assertFalse(think.contains("只输出了思考") || think.contains("上下文已满") || think.contains("未知错误"))
        listOf("b710_think_only", "b710_think_err", "b710_think_ctx", "b710_think_len", "b710_think_end", "b710_unknown_err")
            .forEach { assertTrue(it, think.contains("R.string.$it")) }
        val heat = main("engine/resources/ThermalCutoff.kt")
        assertFalse(heat.contains("过热，已卸载模型") || heat.contains("\"系统过热\""))
        assertTrue(heat.contains("R.string.b710_heat_unloaded") && heat.contains("R.string.b710_heat_wait"))
        val app = main("IrisApp.kt")
        assertFalse(app.contains("当前计算结束后完成卸载"))
        assertTrue(app.contains("ThermalCutoff.noticeWaiting(tempC)"))
    }

    /** API 的 502 错误和其他 API 错误一样用固定英文，不跟界面语言。 */
    @Test fun apiThinkOnlyEnglish() {
        val r = "x".repeat(10)
        val full = ApiThinkOnly.afterFirst(false, r, "", StopReason.CONTEXT_FULL, null, 512)
        assertEquals(ApiThinkOnly.Step.FAIL, full.step)
        assertTrue(full.message!!.startsWith(ApiThinkOnly.THINK_ONLY))
        assertTrue(full.message!!.contains("context window is full"))
        val err = ApiThinkOnly.afterFirst(false, r, "", StopReason.ERROR, "boom", 512)
        assertEquals(ApiThinkOnly.THINK_ONLY + ": inference failed (boom)", err.message)
        assertEquals(ApiThinkOnly.THINK_ONLY + ": inference failed (unknown error)", ApiThinkOnly.afterFirst(false, r, "", StopReason.ERROR, null, 512).message)
        assertEquals(ApiThinkOnly.Step.CONTINUE, ApiThinkOnly.afterFirst(false, r, "", StopReason.END, null, 512).step)
        val len = ApiThinkOnly.afterContinuation(r, "", StopReason.MAX_TOKENS, null, 512)
        assertEquals(ApiThinkOnly.Step.FAIL, len.step)
        assertTrue(len.message!!.contains("max_tokens (512)"))
        val ended = ApiThinkOnly.afterContinuation(r, "", StopReason.END, null, 512)
        assertTrue(ended.message!!.startsWith(ApiThinkOnly.THINK_ONLY))
        // 不含中文
        listOf(full, err, len, ended).forEach { assertFalse(it.message!!, Regex("\\p{IsHan}").containsMatchIn(it.message!!)) }
        // 有正文 / 用户取消不管
        assertEquals(ApiThinkOnly.Step.DONE, ApiThinkOnly.afterFirst(false, r, "答", StopReason.END, null, 512).step)
        assertEquals(ApiThinkOnly.Step.DONE, ApiThinkOnly.afterContinuation(r, "", StopReason.CANCELLED, null, 512).step)
        // 每种情况都有英文
        ThinkOnlyPolicy.Kind.values().forEach { k -> assertTrue(ApiThinkOnly.message(k, null, 1).startsWith(ApiThinkOnly.THINK_ONLY)) }
    }

    // ---- 语音固定句（system P1-4）----

    @Test fun voiceLinesNotHardcoded() {
        val v = main("voice/VoiceReply.kt")
        listOf("代码已放在屏幕上。", "详细的我放在屏幕上了。", "我查一下。", "好，我来弄。", "稍等，我看看。", "这个要你在屏幕上确认，我先不动。")
            .forEach { assertFalse(it, v.contains("\"$it\"")) }
        listOf("b710_v_code", "b710_v_more", "b710_v_cue1", "b710_v_cue2", "b710_v_cue3", "b710_v_confirm")
            .forEach { assertTrue(it, v.contains("I18n.s(R.string.$it)")) }
        assertFalse(v.contains("const val CODE_SAID") || v.contains("const val MORE_SAID") || v.contains("const val CONFIRM_ON_SCREEN"))
    }

    // ---- 文案已进 6 种语言，占位符一致；被旧测试断言的简中原文不变 ----

    @Test fun stringsInAllLanguages() {
        val keys = listOf(
            "b710_miss_compat", "b710_miss_litert", "b710_miss_voice", "b710_miss_npu", "b710_model", "b710_keep_running", "b710_stall",
            "b710_think_only", "b710_think_err", "b710_unknown_err", "b710_think_ctx", "b710_think_len", "b710_think_end",
            "b710_heat_unloaded", "b710_heat_sys", "b710_heat_sys_batt", "b710_heat_hot", "b710_heat_batt", "b710_heat_wait",
            "b710_v_code", "b710_v_more", "b710_v_cue1", "b710_v_cue2", "b710_v_cue3", "b710_v_confirm",
        )
        val xml = dirs.associateWith { file("app/src/main/res/$it/strings.xml") }
        fun get(dir: String, k: String) = Regex("<string name=\"$k\">([^<]*)</string>").find(xml.getValue(dir))?.groupValues?.get(1)
        fun ph(s: String) = Regex("%\\d\\$[.\\d]*[sdf]").findAll(s).map { it.value }.sorted().toList()
        for (k in keys) {
            val zh = get("values", k) ?: error("缺 $k")
            for (d in dirs) {
                val t = get(d, k) ?: error("$d 缺 $k")
                assertEquals("$d $k", ph(zh), ph(t))
            }
        }
        assertEquals("编译完成前请让 IRIDIS 保持运行", get("values", "b710_keep_running"))
        assertEquals("我查一下。", get("values", "b710_v_cue1"))
        assertEquals("后台被系统暂停，回复中断了", get("values", "b710_stall"))
        assertTrue(get("values", "b710_heat_sys")!!.contains("系统报告严重过热"))
        assertEquals("电池 %1\$.1f°C", get("values", "b710_heat_batt"))
    }
}
