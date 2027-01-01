package com.iris.localai.v40

import com.iris.localai.imagegen.ImageCatalog
import com.iris.localai.ui.chat.SendIntent
import com.iris.localai.ui.imagegen.ImageGenUi
import com.iris.localai.ui.markdown.GameStorageShim
import com.iris.localai.ui.markdown.HtmlBlocks
import com.iris.localai.ui.markdown.HtmlSandbox
import com.iris.localai.ui.v4.MiniGames
import com.iris.localai.ui.v4.V4YearEgg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** 4.0.0 Beta7 第10包（4000049）：界面区修复（小游戏半截不存、localStorage 替身、生图撤销、2027 彩蛋、编辑状态、存进小游戏、聊天写死中文）。 */
class V4000049UiTest {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()
    private fun res(dir: String) = File(root, "app/src/main/res/$dir/strings.xml").readText()
    private fun str(dir: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(res(dir))?.groupValues?.get(1)
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    // ---- 小游戏：没写完整不保存，并说清原因 ----

    @Test fun miniGameIncompleteIsNotSaved() {
        val full = "<!DOCTYPE html><html><body><script>1</script></body></html>"
        val half = "<!DOCTYPE html><html><body><script>let a = 1;"
        assertTrue(MiniGames.canSave(full))
        assertFalse(MiniGames.canSave(half))
        assertFalse(MiniGames.canSave(null))
        assertNull(MiniGames.failReason(full, "boom"))
        assertEquals(MiniGames.Fail.ERROR, MiniGames.failReason(half, "上下文满了"))
        assertEquals(MiniGames.Fail.INCOMPLETE, MiniGames.failReason(half, null))
        assertEquals(MiniGames.Fail.INCOMPLETE, MiniGames.failReason(half, "  "))
        assertEquals(MiniGames.Fail.NOT_PLAYABLE, MiniGames.failReason("随便说说", null))
        assertEquals(MiniGames.Fail.NOT_PLAYABLE, MiniGames.failReason(null, null))
    }

    @Test fun miniGameScreenWiring() {
        val s = src("ui/v4/MiniGamesScreen.kt")
        // genOnce 三个参数：定义 + 两处调用都带 errs
        assertTrue(s.contains("private suspend fun genOnce(messages: List<PromptMessage>, base: Int, errs: MutableList<String>): String"))
        assertEquals(2, Regex("genOnce\\([^\\n]*, errs\\)").findAll(s).count())
        assertTrue(s.contains("!MiniGames.canSave(html)"))
        assertTrue(s.contains("R.string.b710_mg_fail_why") && s.contains("R.string.b710_mg_incomplete"))
        assertTrue(s.contains("ev is GenEvent.Done"))
    }

    // ---- localStorage 替身 ----

    @Test fun storageShimInjectedAfterOverlay() {
        val doc = HtmlSandbox.document("<!DOCTYPE html><html><head></head><body><script>localStorage.getItem('b')</script></body></html>", HtmlBlocks.Kind.HTML, allowImages = false)
        val out = GameStorageShim.inject(doc)
        val o = out.indexOf(HtmlSandbox.ERROR_OVERLAY)
        val sh = out.indexOf(GameStorageShim.SCRIPT)
        val page = out.indexOf("localStorage.getItem('b')")
        assertTrue(o >= 0 && sh == o + HtmlSandbox.ERROR_OVERLAY.length && sh < page)
        assertTrue(out.indexOf("Content-Security-Policy") < sh)
        assertEquals("<p>x</p>", GameStorageShim.inject("<p>x</p>"))
        listOf("getItem", "setItem", "removeItem", "clear", "key:", "'length'", "localStorage", "sessionStorage").forEach { assertTrue(it, GameStorageShim.SCRIPT.contains(it)) }
        assertTrue(src("ui/markdown/RichViews.kt").contains("GameStorageShim.inject(HtmlSandbox.document("))
    }

    // ---- 生图「撤销换模型」只退模型相关几项 ----

    @Test fun imageUndoRestoresOnlyModelFields() {
        val snap = ImageGenUi(modelId = ImageCatalog.SD15_QNN.id, prompt = "旧提示词", negative = "旧负面", steps = 30, cfg = 9f, width = 512, height = 768,
            packSizes = listOf(512 to 512), result = "/old.png", lastSeed = 1L, catalogRev = 1, lowMemMode = false)
        val cur = ImageGenUi(modelId = ImageCatalog.FLUX2_KLEIN.id, prompt = "新提示词", negative = "新负面", steps = 4, cfg = 1f, width = 1024, height = 1024,
            result = "/new.png", lastSeed = 2L, catalogRev = 3, lowMemMode = true, expand = false, undoSnap = snap, sizeNote = "尺寸改了")
        val u = cur.undoModel(snap)
        assertEquals(snap.modelId, u.modelId)
        assertEquals(30, u.steps); assertEquals(9f, u.cfg); assertEquals(512, u.width); assertEquals(768, u.height)
        assertEquals(listOf(512 to 512), u.packSizes)
        assertNull(u.undoSnap); assertNull(u.sizeNote)
        // 换完后写的、生成的、导入的都留着
        assertEquals("新提示词", u.prompt); assertEquals("新负面", u.negative)
        assertEquals("/new.png", u.result); assertEquals(2L, u.lastSeed)
        assertEquals(3, u.catalogRev); assertTrue(u.lowMemMode); assertFalse(u.expand)
    }

    @Test fun imageUndoWiring() {
        val vm = src("ui/imagegen/ImageGenViewModel.kt")
        val undo = vm.substringAfter("fun undoSelect() {").substringBefore("\n    }")
        assertTrue(undo.contains("undoModel("))
        assertFalse(undo.contains("snap.copy("))
        // 开始生成时清掉撤销快照
        val gen = vm.substringAfter("fun generate() {").substringBefore("ownSerial = ImageGenMonitor.begin")
        assertTrue(gen.contains("it.copy(running = true") && gen.contains("undoSnap = null) }"))
    }

    // ---- 2027 彩蛋：别的弹层都结束、且 2027 前就装了才弹 ----

    @Test fun yearEggNeedsOldInstall() {
        val utc: ZoneId = ZoneOffset.UTC
        val before = LocalDate.of(2026, 12, 31).atStartOfDay(utc).toInstant().toEpochMilli()
        val after = LocalDate.of(2027, 1, 1).atStartOfDay(utc).toInstant().toEpochMilli()
        assertTrue(V4YearEgg.installedBefore(before, utc))
        assertFalse(V4YearEgg.installedBefore(after, utc))
        assertFalse(V4YearEgg.installedBefore(null, utc))
        assertFalse(V4YearEgg.installedBefore(0L, utc))
        val day = LocalDate.of(2027, 1, 2)
        assertTrue(V4YearEgg.mayShow(day, "4.0.0-full", false, before, utc))
        assertFalse(V4YearEgg.mayShow(day, "4.0.0-full", false, after, utc))
        assertFalse(V4YearEgg.mayShow(day, "4.0.0-full", false, null, utc))
        assertFalse(V4YearEgg.mayShow(day, "4.0.0-full", true, before, utc))
        assertFalse(V4YearEgg.mayShow(LocalDate.of(2026, 12, 31), "4.0.0-full", false, before, utc))
    }

    @Test fun yearEggWaitsForOtherPopups() {
        assertTrue(V4YearEgg.othersClear(v4Up = false, notesUp = false, askTour = false, tourUp = false))
        assertFalse(V4YearEgg.othersClear(v4Up = true, notesUp = false, askTour = false, tourUp = false))
        assertFalse(V4YearEgg.othersClear(v4Up = false, notesUp = true, askTour = false, tourUp = false))
        assertFalse(V4YearEgg.othersClear(v4Up = false, notesUp = false, askTour = true, tourUp = false))
        assertFalse(V4YearEgg.othersClear(v4Up = false, notesUp = false, askTour = false, tourUp = true))
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("eggAllowed = com.iris.localai.ui.v4.V4YearEgg.othersClear(v4Up, notesUp, askTour, tourUp)"))
        assertTrue(main.contains("onTourDone: () -> Unit = {}, eggAllowed: Boolean = false)"))
        assertTrue(main.contains("if (eggAllowed && !tour.active && top == Route.CHAT.name) com.iris.localai.ui.v4.V4YearEggPrompt()"))
        val egg = src("ui/v4/V4YearEgg.kt")
        assertTrue(egg.contains("firstInstallTime") && egg.contains("V4YearEgg.mayShow("))
    }

    // ---- 聊天：换对话退出编辑 ----

    @Test fun editStateClearedOnConversationSwitch() {
        val s = src("ui/chat/ChatScreen.kt")
        val block = s.substringAfter("LaunchedEffect(ui.conversation.id, ui.conversation.messages) {").substringBefore("\n    }\n")
        assertTrue(block.contains("ui.conversation.messages.none { it.id == id }"))
        assertTrue(block.contains("editingId = null; input = EditDraft.restore(draftBeforeEdit); draftBeforeEdit = null"))
        // 要在 editingId / draftBeforeEdit 声明之后
        assertTrue(s.indexOf("var draftBeforeEdit by") < s.indexOf("LaunchedEffect(ui.conversation.id, ui.conversation.messages)"))
    }

    // ---- 聊天：文件卡「存进小游戏」走 IO、限大小 ----

    @Test fun saveGameButtonOffMainThread() {
        val s = src("ui/chat/ChatFilesSheet.kt")
        val btn = s.substringAfter("PressableIcon(IrisIcons.Apps, I18n.s(R.string.b704_game)").substringBefore("PressableIcon(IrisIcons.Share")
        assertTrue(btn.contains("scope.launch"))
        assertTrue(btn.contains("readRunnable(f.file)"))
        assertTrue(btn.contains("RunLoad.TooBig ->") && btn.contains("withContext(Dispatchers.IO)"))
        assertFalse(btn.contains("f.file.readText()"))
    }

    // ---- 聊天：写死中文改资源 ----

    @Test fun chatHardcodedChineseMovedToResources() {
        val busy = src("ui/chat/SendWhileBusy.kt")
        assertFalse(busy.contains("const val QUEUED") || busy.contains("const val INTERRUPT_AND_SEND"))
        listOf("b710_queued_label", "b710_queued_agent_label", "b710_interrupt_send", "b710_queued_hint").forEach { assertTrue(it, busy.contains("R.string.$it")) }
        // 匹配用的词不动
        assertTrue(busy.contains("private val WORDS = listOf(\"停下来\""))
        assertTrue(SendIntent.isInterrupt("停"))
        assertFalse(SendIntent.isInterrupt("停车场在哪"))
        val vm = src("ui/chat/ChatViewModel.kt")
        assertFalse(vm.contains("停下后再切模型"))
        assertTrue(vm.contains("I18n.s(R.string.b710_switch_bg_busy)"))
    }

    @Test fun newStringsInAllLanguages() {
        val keys = listOf("b710_mg_fail_why", "b710_mg_incomplete", "b710_queued_label", "b710_queued_agent_label",
            "b710_interrupt_send", "b710_queued_hint", "b710_switch_bg_busy")
        for (d in langs) for (k in keys) assertTrue("$d $k", !str(d, k).isNullOrBlank())
        for (d in langs) assertTrue(d, str(d, "b710_mg_fail_why")!!.contains("%1\$s"))
        assertEquals("没写成：%1\$s", str("values", "b710_mg_fail_why"))
        assertEquals("待回复", str("values", "b710_queued_label"))
        assertEquals("打断并发送", str("values", "b710_interrupt_send"))
        // 代码里读到的就是资源文案
        assertEquals("待回复", SendIntent.QUEUED_LABEL)
        assertEquals("已排队，点按可取消", SendIntent.QUEUED_HINT)
        assertEquals("下一步会告诉智能体", SendIntent.QUEUED_AGENT_LABEL)
        assertEquals("打断并发送", SendIntent.INTERRUPT_AND_SEND)
    }
}
