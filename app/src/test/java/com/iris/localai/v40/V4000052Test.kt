package com.iris.localai.v40

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta8 第2包（4000052）：没模型时发送不留孤立消息、推荐不矛盾、旧模型不误报、语音先下载、下载页不预先要权限。 */
class V4000052Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    @Test fun sendWithoutModelStays() {
        val vm = src("ui/chat/ChatViewModel.kt")
        val send = vm.substringAfter("fun send(").substringBefore("append(ChatMessage(role = Role.USER")
        assertTrue(send.contains("c.engine.nothingToLoad(") && send.contains("R.string.b8_need_model") && send.contains("return false"))
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("fun nothingToLoad(") && em.contains("if (!models.scanned) return false"))
        val scr = src("ui/chat/ChatScreen.kt").substringAfter("onSend = {").substringBefore("onStop =")
        assertTrue(scr.indexOf("maybeAskNotifications()") > scr.indexOf("if (ok) {"))
    }

    @Test fun recommendAndHints() {
        val dl = src("ui/models/DownloadModelsScreen.kt")
        assertTrue(dl.contains("ramHint(item).let { it == null || it == MemoryPreflight.Level.OK }") && dl.contains("R.string.b8_rec_title_plain"))
        assertTrue(dl.contains("RecStatus.Idle -> { askNotif(); vm.downloadCatalog"))
        assertTrue(!dl.contains("LaunchedEffect(Unit) {\n            val prefs = ctx.getSharedPreferences(\"iris_dl244\""))
        assertTrue(src("IrisApp.kt").contains("LostModelsHint.recordFirstLaunch(this)"))
        assertTrue(src("ui/models/ModelsScreen.kt").contains("LostModelsHint.preexisted("))
        val tb = src("ui/toolbox/ToolboxPage.kt")
        assertTrue(tb.contains("if (asrPacks.isEmpty()) { com.iris.localai.ui.models.DownloadNav.opener?.invoke(); return@detectTapGestures }"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (k in listOf("b8_need_model", "b8_rec_title_plain", "b8_stt_get", "b801_n4")) assertTrue("$dir $k", xml.contains("name=\"$k\""))
        }
    }
}
