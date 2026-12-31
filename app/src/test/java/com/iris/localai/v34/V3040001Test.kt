package com.iris.localai.v34

import com.iris.localai.data.ModelOverrides
import com.iris.localai.engine.Backend
import com.iris.localai.engine.SpeedTuneMath
import com.iris.localai.engine.SpeedTuneMath.Combo
import com.iris.localai.engine.SpeedTuneMath.Skip
import com.iris.localai.ui.chat.ClipSuggest
import com.iris.localai.ui.chat.ComposerInput
import com.iris.localai.ui.feedback.CopyFeedback
import com.iris.localai.ui.toolbox.ToolboxCatalog
import com.iris.localai.util.io.LogShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.0 第 1 包（3040001）：猜你想贴、去提示、主题、输入框、工具页、日志文本分享、测最快配置。 */
class V3040001Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private fun res(dir: String) = root("app/src/main/res/$dir/strings.xml")

    // ---- 1 猜你想贴
    @Test fun clipFingerprintOnce() {
        val a = ClipSuggest.fingerprint(1000L, listOf("text/plain"))
        assertTrue(ClipSuggest.isNew(a, null))
        assertFalse(ClipSuggest.isNew(a, a))
        assertTrue(ClipSuggest.isNew(ClipSuggest.fingerprint(1001L, listOf("text/plain")), a))
        // 类型顺序不影响
        assertEquals(ClipSuggest.fingerprint(5L, listOf("image/png", "text/plain")), ClipSuggest.fingerprint(5L, listOf("TEXT/PLAIN", "image/png")))
        assertFalse(ClipSuggest.isNew(null, a))
        assertTrue(ClipSuggest.isImage(listOf("image/jpeg")))
        assertFalse(ClipSuggest.isImage(listOf("text/plain")))
    }

    @Test fun clipPreviewAndMerge() {
        assertEquals("短文字", ClipSuggest.preview("  短文字 "))
        val long = "一二三四五六七八九十一二三四五六七八九十多出来的"
        assertEquals("一二三四五六七八九十一二三四五六七八九十…", ClipSuggest.preview(long))
        // 换行压成空格
        assertEquals("a b", ClipSuggest.preview("a\n\n b"))
        // 表情不被切断（20 个码点）
        val emoji = "😀".repeat(25)
        assertEquals("😀".repeat(20) + "…", ClipSuggest.preview(emoji))
        assertTrue(ClipSuggest.worth("你好", ""))
        assertFalse(ClipSuggest.worth("  ", ""))
        assertFalse(ClipSuggest.worth("你好", "我说你好呀"))
        assertEquals("abc", ClipSuggest.merge("", "abc"))
        assertEquals("hi abc", ClipSuggest.merge("hi", "abc"))
        assertEquals("hi\nabc", ClipSuggest.merge("hi\n", "abc"))
    }

    @Test fun clipWiring() {
        val chat = src("ui/chat/ChatScreen.kt")
        assertFalse(chat.contains("ClipSuggestPill(")) // 3.5.4 RJ 去掉剪贴板提示条
        val c = src("ui/chat/ClipSuggest.kt")
        // 先看描述，再读正文；需要焦点；敏感内容跳过
        assertTrue(c.indexOf("primaryClipDescription") < c.indexOf("primaryClip?"))
        assertTrue(c.contains("isWindowFocused"))
        assertTrue(c.contains("EXTRA_IS_SENSITIVE"))
        assertTrue(c.contains("Lifecycle.State.RESUMED"))
    }

    // ---- 2 去掉无意义提示
    @Test fun noiseRemoved() {
        assertFalse(src("ui/chat/ChatScreen.kt").contains("showNotice(ComposerText.agentNotice"))
        assertFalse(src("ui/chat/ChatViewModel.kt").contains("R.string.del244_done"))
        // 3.5.0：AppIcons.kt 整个删除（应用图标切换去掉）
        assertFalse(src("ui/agent/KnowledgePage.kt").contains("R.string.kb232_saved"))
        assertFalse(src("ui/character/CharactersPage.kt").contains("R.string.kb232_saved"))
        val h = src("ui/imagegen/ImageHistory.kt")
        assertFalse(h.contains("toast(HistoryText.REUSED)"))
        assertFalse(h.contains("b5_upscale_done"))
        assertFalse(src("ui/imagegen/ImageGenScreen.kt").contains("已复制生图日志，可直接发给开发者"))
        // 「已复制」只在 Android 12 及以下
        assertTrue(CopyFeedback.needed(32))
        assertFalse(CopyFeedback.needed(33))
        assertFalse(CopyFeedback.needed(35))
        // 错误提示保留
        assertTrue(src("ui/agent/KnowledgePage.kt").contains("kb232_failed"))
    }

    // ---- 3 主题
    @Test fun themeTokens() {
        val t = src("ui/theme/Theme.kt")
        assertTrue(t.contains("DARK_CARD = 0xFF22252C")) // 4.0.0 Beta6（U1）：夜间四级灰阶，卡片 / 浮层 #22252C
        assertTrue(t.contains("DARK_T = 0.35f"))
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("smoothShape(28.dp)"))
        assertFalse(src("ui/whatsnew/UpdateNotesSheet.kt").contains("smoothShape(20.dp)"))
        assertFalse(src("ui/chat/ImageEditor.kt").contains("14.dp"))
        assertTrue(src("ui/components/Kit.kt").contains("if (soft || c.isDark) Modifier.border"))
    }

    // ---- 4 输入框
    @Test fun composerGrowAndStop() {
        assertEquals(10, ComposerInput.maxLines(900, false))
        assertEquals(7, ComposerInput.maxLines(900, true))
        assertEquals(3, ComposerInput.maxLines(200, true))
        for (h in listOf(300, 600, 800, 1200, 2000)) for (ime in listOf(true, false)) {
            val n = ComposerInput.maxLines(h, ime)
            assertTrue(n in ComposerInput.MIN_LINES..ComposerInput.MAX_LINES)
            if (!ime) assertTrue(n >= ComposerInput.maxLines(h, true))
        }
        assertFalse(src("ui/chat/Composer.kt").contains("maxLines = 8,"))
        assertTrue(src("ui/chat/ComposerVoiceSkills.kt").contains("action == ComposerAction.STOP -> ComposerStopStyle.background"))
        // 占位文案短
        val zh = res("values")
        val ph = Regex("""name="v340_ph">([^<]*)<""").find(zh)!!.groupValues[1]
        assertTrue(ph.length <= 6)
        assertTrue(src("ui/chat/Composer.kt").contains("R.string.v340_ph)"))
    }

    // ---- 5 工具页
    @Test fun toolbox() {
        assertEquals(listOf("tts", "stt"), ToolboxCatalog.ordered(ToolboxCatalog.Group.VOICE, emptyList()))
        assertEquals(listOf("stt", "tts"), ToolboxCatalog.ordered(ToolboxCatalog.Group.VOICE, listOf("stt")))
        assertEquals(listOf("find", "float"), ToolboxCatalog.ordered(ToolboxCatalog.Group.UTIL, listOf("tts", "find")))
        assertEquals(listOf("find", "tts"), ToolboxCatalog.touch(listOf("tts", "find"), "find"))
        assertEquals(listOf("tts"), ToolboxCatalog.parse("tts,image,,bogus"))
        // 生图不再在工具页重复（侧栏已有）
        val p = src("ui/toolbox/ToolboxPage.kt")
        assertFalse(p.contains("Tool(\"image\""))
        assertFalse(p.contains("SectionTitle(I18n.s(R.string.v30_tb_find))"))
        // 每项一句话说明 6–15 字
        val zh = res("values")
        for (k in listOf("v30_tb_float_sub2", "v340_tb_float_on", "v30_tb_tts_sub", "v30_tb_stt_sub", "v30_tb_find_sub", "v340_log_share_sub", "v340_tune_sub")) {
            val v = Regex("""name="$k">([^<]*)<""").find(zh)!!.groupValues[1]
            assertTrue("$k=$v", v.length in 6..15)
        }
    }

    // ---- 6 日志以文本分享
    @Test fun logShare() {
        assertEquals("short", LogShare.trim("short", "NOTE"))
        val lines = (1..20000).joinToString("\n") { "line $it xxxxxxxxxxxx" }
        val text = "HEADER v1\n" + lines
        val out = LogShare.trim(text, "NOTE", 10_000)
        assertTrue(out.length <= 10_000)
        assertTrue(out.startsWith("HEADER v1\nNOTE\n\n"))
        assertTrue(out.endsWith("line 20000 xxxxxxxxxxxx"))
        // 从完整的一行开始
        assertTrue(out.substringAfter("NOTE\n\n").startsWith("line "))
        assertTrue(src("ui/agent/AgentExtras.kt").contains("LogShare.intent("))
        assertTrue(src("util/io/LogShare.kt").contains("ACTION_SEND"))
        assertTrue(src("util/io/LogShare.kt").contains("text/plain"))
    }

    // ---- 7 测最快配置
    @Test fun tuneCandidates() {
        assertEquals(listOf(2, 4, 6, 8), SpeedTuneMath.threadCandidates(4, 8))
        assertEquals(listOf(2, 4, 5, 6, 8), SpeedTuneMath.threadCandidates(5, 8))
        assertEquals(listOf(2, 4, 6), SpeedTuneMath.threadCandidates(6, 6))
        assertEquals(listOf(1, 2), SpeedTuneMath.threadCandidates(1, 2))
        assertEquals(listOf(Backend.CPU, Backend.GPU), SpeedTuneMath.backends(listOf(Backend.GPU, Backend.CPU, Backend.NPU), listOf(Backend.NPU)))
        assertEquals(11, SpeedTuneMath.steps(listOf(Backend.CPU, Backend.GPU), { if (it == Backend.CPU) 4 else 1 }, { 3 }))
    }

    @Test fun tuneScoreAndBest() {
        assertEquals(0f, SpeedTuneMath.score(0f, 10f))
        // 读 300 / 写 150：预填 300 t/s、生成 15 t/s → 450 / (1 + 10) ≈ 40.9
        assertEquals(450f / 11f, SpeedTuneMath.score(300f, 15f), 0.01f)
        val rows = listOf(
            SpeedTuneMath.Row(Combo(Backend.CPU, 4), 100f, 10f),
            SpeedTuneMath.Row(Combo(Backend.CPU, 6), 120f, 12f),
            SpeedTuneMath.Row(Combo(Backend.GPU), 900f, 9f),
            SpeedTuneMath.Row(Combo(Backend.NPU), skip = Skip.MEMORY),
        )
        assertEquals(Combo(Backend.CPU, 6), SpeedTuneMath.best(rows)!!.combo)
        assertEquals(6, SpeedTuneMath.bestThreads(rows, Backend.CPU))
        assertEquals(0, SpeedTuneMath.bestThreads(rows, Backend.NPU))
        assertNull(SpeedTuneMath.best(listOf(SpeedTuneMath.Row(Combo(Backend.CPU), skip = Skip.FAILED))))
        assertEquals(0f, rows[3].score)
        assertTrue(SpeedTuneMath.looksLikeMemory("内存不足"))
        assertTrue(SpeedTuneMath.looksLikeMemory("failed to allocate buffer"))
        assertFalse(SpeedTuneMath.looksLikeMemory("模型文件损坏"))
        assertFalse(SpeedTuneMath.looksLikeMemory(null))
    }

    @Test fun tuneApply() {
        val o = ModelOverrides(threads = 3, batchSize = 1024, temperature = 0.5f)
        val a = SpeedTuneMath.apply(o, Combo(Backend.CPU, threads = 6, batch = 256))
        assertEquals("CPU", a.backend); assertEquals(6, a.threads); assertEquals(256, a.batchSize); assertEquals(0.5f, a.temperature)
        val g = SpeedTuneMath.apply(o, Combo(Backend.GPU))
        assertEquals("GPU", g.backend); assertEquals(3, g.threads); assertEquals(1024, g.batchSize)
        val t = root("app/src/main/java/com/iris/localai/ui/models/SpeedTune.kt")
        // 测完恢复原设置；可取消；内存不足跳过
        assertTrue(t.contains("repo.update(model.id) { original }") || t.contains("repo.endTune(model.id, original)")) // 3.4.4：改由 endTune 写回并删测速标记
        assertTrue(t.contains("NonCancellable"))
        assertTrue(t.contains("cancelBenchmark()"))
        assertTrue(t.contains("Skip.MEMORY"))
        assertTrue(src("ui/models/ModelConfigSheet.kt").contains("SpeedTuner.ask(model)"))
        assertTrue(src("engine/EngineManager.kt").contains("suspend fun benchOnce("))
    }

    // ---- 文案 6 语言、版本
    @Test fun stringsAllLanguages() {
        val keys = listOf("v340_clip_paste", "v340_log_share", "v340_tune", "v340_tune_step", "b340_n1", "b340_n7")
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = res(d)
            for (k in keys) assertTrue("$d/$k", x.contains("name=\"$k\""))
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3040001) // 3.4.1：放宽
        val first = com.iris.localai.data.UpdateNotes.RELEASES.first { it.version == "3.4.0" }
        assertEquals(7, first.items.size)
        assertTrue(first.items.none { it.text.contains("token") || it.text.contains("ACTION_SEND") || it.text.contains("Intent") || it.text.contains("未测试") })
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("## 3.4.0")); assertTrue(ch.contains("3040001"))
    }
}
