package com.iris.localai.v40

import com.iris.localai.data.ChatFiles
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第5包（4000044）：聊天里的网页文件卡点一下就在 App 内全屏运行（同小游戏沙箱）。 */
class V4000044Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    @Test fun htmlRunsInApp() {
        assertEquals(ChatFiles.Tap.RUN, ChatFiles.tapAction("pelican-bike.html"))
        assertEquals(ChatFiles.Tap.RUN, ChatFiles.tapAction("GAME.HTM"))
        assertTrue(ChatFiles.runsInApp("a.Html") && !ChatFiles.runsInApp("a.svg") && !ChatFiles.runsInApp("html"))
    }

    @Test fun otherFilesUnchanged() {
        // 图片 / 文本照旧预览，其余交给别的应用——和 4000043 一样
        for (n in listOf("a.png", "a.JPG", "notes.md", "data.json", "main.py", "a.txt")) {
            assertEquals(n, ChatFiles.Tap.PREVIEW, ChatFiles.tapAction(n))
            assertEquals(n, ChatFiles.isImage(n) || ChatFiles.textPreviewable(n), true)
        }
        for (n in listOf("a.zip", "a.mp4", "a.mp3", "a.pdf", "blob", "a.xhtml")) {
            assertEquals(n, ChatFiles.Tap.EXTERNAL, ChatFiles.tapAction(n))
        }
    }

    @Test fun sizeCheck() {
        assertEquals(ChatFiles.RunCheck.EMPTY, ChatFiles.runCheck(0))
        assertEquals(ChatFiles.RunCheck.OK, ChatFiles.runCheck(1))
        assertEquals(ChatFiles.RunCheck.OK, ChatFiles.runCheck(ChatFiles.RUN_MAX_BYTES))
        assertEquals(ChatFiles.RunCheck.TOO_BIG, ChatFiles.runCheck(ChatFiles.RUN_MAX_BYTES + 1))
        assertTrue(ChatFiles.RUN_MAX_BYTES in 1_000_000L..20_000_000L)
    }

    @Test fun wiring() {
        val sheet = src("ui/chat/ChatFilesSheet.kt")
        // 点卡片按 tapAction 分：运行 / 预览 / 外部打开；运行走全屏沙箱
        assertTrue(sheet.contains("when (ChatFiles.tapAction(name))"))
        assertTrue(sheet.contains("ChatFiles.Tap.RUN -> scope.launch"))
        assertTrue(sheet.contains("com.iris.localai.ui.markdown.HtmlFileRunner("))
        // 太大 / 读不出 / 渲染进程没了都有提示
        assertTrue(sheet.contains("R.string.b705_run_big") && sheet.contains("R.string.b705_run_fail") && sheet.contains("R.string.b705_run_gone"))
        // 手柄按钮仍只存进小游戏，分享不变
        assertTrue(sheet.contains("PressableIcon(IrisIcons.Game, I18n.s(R.string.b704_game)"))
        assertTrue(sheet.contains("PressableIcon(IrisIcons.Share, I18n.s(R.string.b370_files_share)"))
        val views = src("ui/markdown/RichViews.kt")
        val runner = views.substringAfter("fun HtmlFileRunner(").substringBefore("\n}\n")
        // 和工坊小游戏同一套：SandboxGameView；关闭 / 返回键都走 onDismiss
        assertTrue(runner.contains("SandboxGameView(source, Modifier.fillMaxSize(), onGone = onGone)"))
        assertTrue(runner.contains("Dialog(onDismissRequest = onDismiss"))
        assertTrue(runner.contains("PressableIcon(IrisIcons.Close"))
        assertTrue(runner.contains("R.string.b704_game"))
        // SandboxGameView 自己在 onRelease 里销毁 WebView、带看门狗
        val game = views.substringAfter("fun SandboxGameView(").substringBefore("\n}\n")
        assertTrue(game.contains("onRelease = { destroyWebView(it) }") && game.contains("it.loadWhenSized(doc, guard)"))
    }

    @Test fun releaseNote() {
        val r = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta7" }
        assertEquals("4.0.0 Beta7", r.version)
        assertTrue(r.items.any { it.text.contains("全屏运行") && it.res != 0 })
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (k in listOf("b701_n17", "b705_run_big", "b705_run_fail", "b705_run_gone")) assertTrue("$dir $k", xml.contains("name=\"$k\""))
            assertTrue(dir, Regex("name=\"b705_run_big\">[^<]*%1\\\$s").containsMatchIn(xml))
        }
        assertTrue(Regex("versionCode = (\\d+)").find(File(root, "app/build.gradle.kts").readText())!!.groupValues[1].toInt() >= 4000044) // 第6包：放宽
        assertTrue(File(root, "CHANGELOG.md").readText().substringBefore("## 4.0.0 Beta6").contains("4000044（Beta7 第5包）"))
    }
}
