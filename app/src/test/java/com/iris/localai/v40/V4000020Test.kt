package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.live.LiveTranslate
import com.iris.localai.live.LiveTranslate.Direction
import com.iris.localai.live.LiveTranslate.Engine
import com.iris.localai.translate.TransLang
import com.iris.localai.ui.QuickNav
import com.iris.localai.voice.SampleWindow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta4 第 2 包（4000020）：同声翻译悬浮窗。 */
class V4000020Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun main(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun zh(key: String): String? = Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/values/strings.xml"))?.groupValues?.get(1)

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000020) // 第3包：放宽
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        assertTrue(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.any { it.text.startsWith("同声翻译") })
        val keys = listOf("b405_lt", "b405_lt_sub", "b405_lt_pause", "b405_lt_resume", "b405_lt_dir_auto", "b405_lt_dir_zhen", "b405_lt_dir_enzh",
            "b405_lt_src_mic", "b405_lt_src_play", "b405_lt_close", "b405_lt_need_voice", "b405_lt_need_asr", "b405_lt_no_tr", "b405_lt_go",
            "b405_lt_play_denied", "b405_lt_play_fail", "b405_lt_need_mic", "b405_lt_need_overlay", "b405_n1", "v4i_h8")
        LANGS.forEach { l -> val s = src("app/src/main/res/$l/strings.xml"); keys.forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) } }
        // 提示文字短：中文 ≤ 18 字
        keys.filter { it.startsWith("b405_lt") }.forEach { k -> assertTrue(k, zh(k)!!.length <= 18) }
        // 开屏要点仍 6 行，含同声翻译，去掉了 v4i_h6
        val block = main("ui/v4/V4Intro.kt").substringAfter("val HIGHLIGHTS").substringBefore("\n    )")
        assertEquals(6, Regex("R\\.string\\.v4i_h\\d").findAll(block).count())
        assertTrue(block.contains("R.string.v4i_h8") && !block.contains("R.string.v4i_h6"))
    }

    // ---------------- 方向 ----------------

    @Test fun direction() {
        assertEquals(TransLang.EN, LiveTranslate.target("今天天气很好", Direction.AUTO))
        assertEquals(TransLang.EN, LiveTranslate.target("用 Kotlin 写一个 app", Direction.AUTO))
        assertEquals(TransLang.ZH, LiveTranslate.target("How are you today?", Direction.AUTO))
        assertEquals(TransLang.ZH, LiveTranslate.target("12345", Direction.AUTO))
        // 英文里夹一个汉字仍算英文
        assertEquals(TransLang.ZH, LiveTranslate.target("the word 茶 means tea in Chinese", Direction.AUTO))
        // 手动锁定优先
        assertEquals(TransLang.ZH, LiveTranslate.target("今天天气很好", Direction.EN_ZH))
        assertEquals(TransLang.EN, LiveTranslate.target("hello", Direction.ZH_EN))
        assertEquals(TransLang.EN, LiveTranslate.source(TransLang.ZH))
        assertEquals(Direction.ZH_EN, Direction.AUTO.next())
        assertEquals(Direction.EN_ZH, Direction.ZH_EN.next())
        assertEquals(Direction.AUTO, Direction.EN_ZH.next())
        assertEquals("auto", LiveTranslate.asrLanguage(Direction.AUTO))
        assertEquals("zh", LiveTranslate.asrLanguage(Direction.ZH_EN))
        assertEquals("en", LiveTranslate.asrLanguage(Direction.EN_ZH))
        assertTrue(LiveTranslate.hasCjk("abc中")); assertFalse(LiveTranslate.hasCjk("abc"))
        assertTrue(LiveTranslate.canCapturePlayback(29)); assertFalse(LiveTranslate.canCapturePlayback(28))
    }

    // ---------------- 引擎 ----------------

    @Test fun engineChoice() {
        assertEquals(Engine.OFFLINE, LiveTranslate.engine(packInstalled = true, modelReady = true, modelBusy = false))
        assertEquals(Engine.OFFLINE, LiveTranslate.engine(packInstalled = true, modelReady = false, modelBusy = true))
        assertEquals(Engine.MODEL, LiveTranslate.engine(packInstalled = false, modelReady = true, modelBusy = false))
        assertEquals(Engine.NONE, LiveTranslate.engine(packInstalled = false, modelReady = true, modelBusy = true))
        assertEquals(Engine.NONE, LiveTranslate.engine(packInstalled = false, modelReady = false, modelBusy = false))
    }

    // ---------------- 队列 ----------------

    @Test fun queueMergesBacklog() {
        val q = LiveTranslate.Queue(maxPending = 6, mergeChars = 40)
        assertNull(q.take())
        q.offer(LiveTranslate.Item(1, "你好。", TransLang.EN))
        assertEquals(1, q.take()!!.id)
        q.offer(LiveTranslate.Item(2, "今天下雨。", TransLang.EN))
        q.offer(LiveTranslate.Item(3, "带伞了吗？", TransLang.EN))
        q.offer(LiveTranslate.Item(4, "Yes I did.", TransLang.ZH))
        val m = q.take()!!
        assertEquals("今天下雨。带伞了吗？", m.text)
        assertEquals(listOf(2, 3), m.merged)
        val e = q.take()!!
        assertEquals(listOf(4), e.merged)
        assertNull(q.take())
        // 超过合并字数上限不合并
        q.offer(LiveTranslate.Item(5, "a".repeat(30), TransLang.ZH))
        q.offer(LiveTranslate.Item(6, "b".repeat(30), TransLang.ZH))
        assertEquals(listOf(5), q.take()!!.merged)
        q.clear()
        // 积压太多丢最旧的
        val small = LiveTranslate.Queue(maxPending = 2)
        (1..4).forEach { small.offer(LiveTranslate.Item(it, "s$it", TransLang.ZH)) }
        assertEquals(listOf(1, 2), small.takeDropped())
        assertEquals(listOf(3, 4), small.take()!!.merged)
        assertTrue(small.takeDropped().isEmpty())
    }

    @Test fun joinSentences() {
        assertEquals("你好。再见", LiveTranslate.joinSentences("你好。", "再见"))
        assertEquals("Hi. Bye", LiveTranslate.joinSentences("Hi.", "Bye"))
        assertEquals("Hi", LiveTranslate.joinSentences("", "Hi"))
        assertEquals("用 Kotlin写", LiveTranslate.joinSentences("用 Kotlin", "写"))
    }

    // ---------------- 字幕板 ----------------

    @Test fun boardShowsLastThreeTranslations() {
        val b = LiveTranslate.Board(keep = 8)
        assertTrue(b.isEmpty())
        val ids = (1..5).map { b.add("句$it。") }
        b.setTentative("正在说")
        assertEquals("句1。句2。句3。句4。句5。正在说", b.sourceText())
        ids.forEach { b.translate(listOf(it), "S$it") }
        assertEquals("S3\nS4\nS5", b.translationText(3))
        assertEquals("S5", b.lastTranslation())
        // 合并翻译：译文挂在第一句，后面的不重复显示
        val a = b.add("A。"); val c = b.add("C。")
        b.translate(listOf(a, c), "AC")
        assertEquals("S4\nS5\nAC", b.translationText(3))
        // 定稿后暂定句清空；最多留 keep 句
        assertFalse(b.sourceText().endsWith("正在说"))
        repeat(10) { b.add("字") }
        assertEquals(8, b.sourceText().length)
        b.clear(); assertTrue(b.isEmpty())
    }

    @Test fun tailTrim() {
        assertEquals("短句", LiveTranslate.tail("短句", 40))
        // 中文按 2 个单位
        assertEquals("四五", LiveTranslate.tail("一二三四五", 4))
        assertEquals("", LiveTranslate.tail("abc", 0))
        // 从词边界开始
        val t = LiveTranslate.tail("the quick brown fox jumps", 12)
        assertTrue(t, t.length <= 12 && !t.startsWith(" ") && "the quick brown fox jumps".endsWith(t))
        assertEquals("fox jumps", LiveTranslate.tail("the quick brown fox jumps", 11))
        assertTrue(LiveTranslate.unitsFor(1000, 40f, 2) in 80..100)
        assertEquals(0, LiveTranslate.unitsFor(1000, 0f, 2))
    }

    // ---------------- 音频窗口（实时识别共用） ----------------

    @Test fun sampleWindow() {
        val w = SampleWindow(4)
        w.add(floatArrayOf(1f, 2f, 3f))
        assertArrayEquals(floatArrayOf(2f, 3f), w.slice(1, 3), 0f)
        w.add(floatArrayOf(4f, 5f, 6f))
        assertEquals(6L, w.total)
        // 只保留最近 4 个：序号 2..5
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f), w.slice(0, 6), 0f)
        assertArrayEquals(floatArrayOf(5f), w.slice(4, 5), 0f)
        assertEquals(0, w.slice(5, 5).size)
        assertEquals(0, w.slice(7, 9).size)
        w.clear(); assertEquals(0L, w.total)
    }

    // ---------------- 接线（源码检查） ----------------

    @Test fun wiring() {
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_MICROPHONE"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION"))
        assertTrue(manifest.contains(".live.LiveTranslateService") && manifest.contains("android:foregroundServiceType=\"microphone|mediaProjection\""))
        assertTrue(manifest.contains(".live.LiveTranslateActivity"))
        val svc = main("live/LiveTranslateService.kt")
        assertTrue(svc.contains("FOREGROUND_SERVICE_TYPE_MICROPHONE") && svc.contains("FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION"))
        assertTrue(svc.contains("TYPE_APPLICATION_OVERLAY"))
        assertTrue(svc.contains("Components.ensureVoice"))
        assertTrue(svc.contains("LiveSegmenter(") && svc.contains("PlaybackCapture.frames("))
        // 先进前台（带 mediaProjection 类型）再拿投屏令牌
        val use = svc.substringAfter("private fun usePlayback").substringBefore("p.registerCallback")
        assertTrue(use.indexOf("foreground(withProjection = true)") in 0 until use.indexOf("getMediaProjection"))
        // 暂停 = 停录音
        assertTrue(svc.substringAfter("private fun setPaused").substringBefore("\n    }").contains("stopCapture()"))
        val act = main("live/LiveTranslateActivity.kt")
        assertTrue(act.contains("RECORD_AUDIO") && act.contains("createScreenCaptureIntent") && act.contains("FloatingService.canDraw"))
        assertTrue(main("floating/FloatingService.kt").contains("LiveTranslateActivity.open(this)"))
        assertTrue(main("ui/v4/Workshop.kt").contains("LiveTranslateActivity.open(context)"))
        // 听写改用共享的分句识别
        assertTrue(main("voice/Dictation.kt").contains("LiveSegmenter(recognizer, tentative = true)"))
        assertTrue(main("translate/Translator.kt").contains("fun translateWith("))
        // 「去下载」打开页面，不影响快捷动作集合
        assertEquals(setOf("new_chat", "voice", "imagegen", "toolbox"), QuickNav.ALL)
        QuickNav.openPage(QuickNav.TRANSLATE_PAGE); assertEquals(QuickNav.TRANSLATE_PAGE, QuickNav.pending.value); QuickNav.consume()
        QuickNav.openPage("bogus"); assertNull(QuickNav.pending.value)
    }
}
