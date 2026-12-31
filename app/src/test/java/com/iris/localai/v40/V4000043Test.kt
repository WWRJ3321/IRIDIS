package com.iris.localai.v40

import com.iris.localai.agent.core.AgentStep
import com.iris.localai.agent.core.StepStatus
import com.iris.localai.agent.tools.Plan
import com.iris.localai.agent.tools.PlanStatus
import com.iris.localai.agent.tools.PlanStep
import com.iris.localai.data.ChatFiles
import com.iris.localai.ui.agent.PlanBar
import com.iris.localai.ui.agent.PlanCards
import com.iris.localai.ui.chat.TurnAgent
import com.iris.localai.ui.markdown.GameLoad
import com.iris.localai.ui.markdown.HtmlBlocks
import com.iris.localai.ui.markdown.HtmlSandbox
import com.iris.localai.ui.v4.MiniGameStore
import com.iris.localai.ui.v4.MiniGames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.0 Beta7 第4包（4000043）：小游戏白屏、计划卡只留最新、计划完成浮条收起、文件卡图标、中途开联网。 */
class V4000043Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    private val pelican = "<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n<meta charset=\"UTF-8\">\n<title>鹈鹕骑车</title>\n" +
        "<style>html,body{margin:0;height:100%}</style>\n</head>\n<body>\n<svg viewBox=\"0 0 800 500\"><circle r=\"6\" fill=\"#333\"/></svg>\n" +
        "<script>requestAnimationFrame(function(){});</script>\n</body>\n</html>\n"

    // ---------------------------------------------------------------- 1 小游戏白屏

    @Test fun savedGameRoundTripsAndBuildsTheSameDocumentAsSamples() {
        val dir = Files.createTempDirectory("mg").toFile()
        val store = MiniGameStore(dir)
        val m = store.save(GameLoad.normalize("\uFEFF" + pelican), MiniGames.titleFor(pelican, "pelican-bike", "pelican-bike"), "pelican-bike", 1000L)
        assertEquals("鹈鹕骑车", m.title)
        val back = store.read(m.id)!!
        assertEquals(pelican, back) // BOM 去掉，其余原样
        assertEquals(m.id, store.list().single().id)
        val doc = HtmlSandbox.document(back, HtmlBlocks.Kind.HTML, allowImages = false)
        // CSP 放在 <head> 一开头，页面自己的内容一字不差跟在后面
        assertTrue(doc.startsWith("<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\""))
        assertTrue(doc.endsWith(pelican.substringAfter("<head>")))
        assertTrue(HtmlSandbox.csp(false).contains("script-src 'unsafe-inline'") && HtmlSandbox.csp(false).contains("style-src 'unsafe-inline'"))
        dir.deleteRecursively()
    }

    @Test fun normalize() {
        assertEquals("<!DOCTYPE html>", GameLoad.normalize("\uFEFF\u200B \r\n<!DOCTYPE html>"))
        assertEquals(pelican, GameLoad.normalize(pelican))
    }

    @Test fun loadGuard() {
        assertTrue(GameLoad.shouldRetry(finished = false, retried = false))
        assertFalse(GameLoad.shouldRetry(finished = true, retried = false))
        assertFalse(GameLoad.shouldRetry(finished = false, retried = true))
        assertTrue(GameLoad.FALLBACK_MS in 100..1000 && GameLoad.RETRY_AFTER_MS > GameLoad.FALLBACK_MS)
        val views = src("ui/markdown/RichViews.kt")
        // 不再清掉整个窗口共用 handler 里的任务（会吞掉别的 WebView 刚排上的加载）
        assertFalse(views.contains("handler?.removeCallbacksAndMessages(null)"))
        assertTrue(views.contains("it.loadWhenSized(doc, guard)"))
        val screen = src("ui/v4/MiniGamesScreen.kt")
        assertTrue(screen.contains("LaunchedEffect(Unit) { vm.refresh() }") && screen.contains("onDispose { vm.stopPlaying() }"))
    }

    // ---------------------------------------------------------------- 2 计划卡只留最新

    private fun planStep(id: String, done: Int, n: Int) = AgentStep(id = id, tool = "plan", status = StepStatus.OK,
        plan = Plan(steps = List(n) { i -> PlanStep("s$i", if (i < done) PlanStatus.DONE else PlanStatus.TODO) }))

    @Test fun onlyLatestPlanCard() {
        val a = planStep("a", 0, 3)
        val read = AgentStep(id = "r", tool = "read", status = StepStatus.OK)
        val b = planStep("b", 0, 1)
        val c = planStep("c", 1, 1)
        val all = listOf(a, read, b, c)
        assertEquals("c", PlanCards.latestId(all))
        assertEquals(listOf("r"), PlanCards.visible(listOf(a, read, b), "c").map { it.id })
        assertEquals(listOf("c"), PlanCards.visible(listOf(c), "c").map { it.id })
        assertTrue(PlanCards.hidden(a, "c") && !PlanCards.hidden(read, "c") && !PlanCards.hidden(c, "c"))
        assertNull(PlanCards.latestId(listOf(read)))
        assertEquals(all, PlanCards.visible(all, null)) // 没提供时不过滤
        // 没清单的计划步骤（出错 / 清除）不算计划卡，照常显示
        val err = AgentStep(id = "e", tool = "plan", status = StepStatus.ERROR)
        assertFalse(PlanCards.hidden(err, "c"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("LocalLatestPlanStep provides latestPlanStep"))
    }

    // ---------------------------------------------------------------- 3 计划完成浮条收起

    @Test fun planBarCollapsesWhenDone() {
        val running = Plan(steps = listOf(PlanStep("a", PlanStatus.DONE), PlanStep("b", PlanStatus.DOING)), updatedAt = 5)
        val done = running.copy(steps = running.steps.map { it.copy(status = PlanStatus.DONE) }, updatedAt = 6)
        assertTrue(PlanBar.shows(running, null))
        assertTrue(PlanBar.shows(running, 5)) // 没完成不收
        assertTrue(PlanBar.shows(done, null)) // 刚完成先停一下
        assertFalse(PlanBar.shows(done, 6)) // 收起
        assertTrue(PlanBar.shows(done.copy(updatedAt = 7), 6)) // 计划又变了再出来
        assertFalse(PlanBar.shows(null, null))
        assertFalse(PlanBar.shows(Plan(), null))
        assertEquals(PlanBar.AUTO_HIDE_MS, PlanBar.hideDelay(sawRunning = true))
        assertEquals(0L, PlanBar.hideDelay(sawRunning = false))
    }

    // ---------------------------------------------------------------- 4 文件卡图标

    @Test fun fileKinds() {
        assertEquals(ChatFiles.Kind.WEB, ChatFiles.kindOf("pelican-bike.html"))
        assertEquals(ChatFiles.Kind.WEB, ChatFiles.kindOf("a.HTM"))
        assertEquals(ChatFiles.Kind.IMAGE, ChatFiles.kindOf("a.png"))
        assertEquals(ChatFiles.Kind.AUDIO, ChatFiles.kindOf("a.mp3"))
        assertEquals(ChatFiles.Kind.VIDEO, ChatFiles.kindOf("a.mp4"))
        assertEquals(ChatFiles.Kind.CODE, ChatFiles.kindOf("main.py"))
        assertEquals(ChatFiles.Kind.ARCHIVE, ChatFiles.kindOf("a.zip"))
        assertEquals(ChatFiles.Kind.TEXT, ChatFiles.kindOf("notes.md"))
        assertEquals(ChatFiles.Kind.OTHER, ChatFiles.kindOf("blob"))
        val sheet = src("ui/chat/ChatFilesSheet.kt")
        assertTrue(sheet.contains("ChatFiles.Kind.WEB -> IrisIcons.Globe"))
        assertFalse(sheet.contains("if (html) IrisIcons.Game else"))
    }

    // ---------------------------------------------------------------- 5 中途开联网

    @Test fun webSwitchReadAtReplyTime() {
        // 重新生成 / 改了再发：没经过「发送」（sendTools = null），联网开着也要带上
        assertEquals(setOf(TurnAgent.WEB), TurnAgent.replyTools(true, null, agentOn = false, webOn = true, webUsable = true))
        // 发送时开着、回复前关了 → 去掉
        assertNull(TurnAgent.replyTools(true, setOf(TurnAgent.WEB), agentOn = false, webOn = false, webUsable = true))
        // 手机指令的临时工具保留，联网按当前开关
        assertEquals(setOf(TurnAgent.PHONE, TurnAgent.WEB), TurnAgent.replyTools(true, setOf(TurnAgent.PHONE), false, true, true))
        assertEquals(setOf(TurnAgent.PHONE), TurnAgent.replyTools(true, setOf(TurnAgent.PHONE, TurnAgent.WEB), false, false, true))
        // 智能体模式本来就带联网；工具被关掉时不加；语音不在这里加
        assertNull(TurnAgent.replyTools(true, null, agentOn = true, webOn = true, webUsable = true))
        assertNull(TurnAgent.replyTools(true, null, agentOn = false, webOn = true, webUsable = false))
        assertNull(TurnAgent.replyTools(false, setOf(TurnAgent.WEB), false, true, true))
        assertTrue(TurnAgent.viaAgent(false, false, TurnAgent.replyTools(true, null, false, true, true)))
        val reply = src("ui/chat/ChatViewModelReply.kt")
        assertTrue(reply.contains("TurnAgent.replyTools(requester == Requester.CHAT, turnTools, agentOn"))
    }
}
