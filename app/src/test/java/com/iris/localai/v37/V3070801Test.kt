package com.iris.localai.v37

import com.iris.localai.engine.MnnCompat
import com.iris.localai.ui.chat.ActionIcons
import com.iris.localai.util.streaming.ReplySpeed
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 3.7.8：消息工具排放大、只留 tok/s；上下文胶囊回右边；MNN 新模型先拦截。 */
class V3070801Test {
    private fun src(p: String) = File(listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }, p).readText()

    @Test fun actionRowBigger() {
        assertEquals(20, ActionIcons.SIZE_DP)
        assertEquals(38, ActionIcons.BUTTON_DP)
    }

    @Test fun onlyTokensPerSecond() {
        assertEquals("41.0 tok/s", ReplySpeed.tokOnly(41f))
        assertNull(ReplySpeed.tokOnly(0f))
        val mi = src("app/src/main/java/com/iris/localai/ui/chat/MessageItem.kt")
        assertTrue(mi.contains("ReplySpeed.tokOnly("))
        assertFalse(mi.contains("ReplySpeed.format(message"))
    }

    @Test fun contextPillOnTheRight() {
        val cs = src("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt")
        val end = cs.substringAfter("val trayEnd: @Composable () -> Unit = {").substringBefore("// 3.5.4（RJ 12-13")
        assertTrue(end.contains("ContextMeter("))
        val start = cs.substringAfter("val trayStart: @Composable () -> Unit = {").substringBefore("val trayEnd")
        assertFalse(start.contains("ContextMeter("))
        assertTrue(cs.contains("trayEnd = trayEnd"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/ComposerAttachTray.kt").contains("if (end != null && !showEar)"))
    }

    @Test fun mnnTooNewIsBlocked() {
        val d = kotlin.io.path.createTempDirectory().toFile()
        assertNull(MnnCompat.problem(d))
        File(d, "refresh_metadata.json").writeText("{\n  \"date\": \"2026-11-09\",\n  \"minimum_mnn_version\": \"3.6.2\"\n}")
        assertEquals("3.6.2", MnnCompat.requiredVersion(d))
        assertNotNull(MnnCompat.problem(d, "3.6.1"))
        assertNull(MnnCompat.problem(d, "3.6.2"))
        assertNull(MnnCompat.problem(d, "3.7.0"))
        assertTrue(MnnCompat.compare("3.10", "3.9") > 0)
        assertTrue(src("app/src/full/java/com/iris/localai/engine/mnn/MnnEngine.kt").contains("MnnCompat.problem(dir)"))
    }
}
