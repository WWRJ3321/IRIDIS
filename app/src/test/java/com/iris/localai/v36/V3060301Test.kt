package com.iris.localai.v36

import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.data.Attachment
import com.iris.localai.data.AttachmentKind
import com.iris.localai.ui.chat.AudioInput
import com.iris.localai.util.io.Attachments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.3（RJ 12-14 清单）。 */
class V3060301Test {
    private fun src(rel: String) = File("src/main/java/com/iris/localai/$rel").let { if (it.exists()) it else File("app/" + it.path) }.readText()
    private fun cpp(rel: String) = File("src/main/cpp/$rel").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun unlimitedToolCalls() {
        assertEquals(AgentSettings.UNLIMITED, AgentSettings(maxSteps = 999).sanitized().maxSteps)
        assertEquals(Int.MAX_VALUE, AgentSettings(maxSteps = AgentSettings.UNLIMITED).stepLimit)
        assertEquals(8, AgentSettings(maxSteps = 8).stepLimit)
        assertTrue(AgentSettings(maxSteps = AgentSettings.UNLIMITED).unlimitedSteps)
        assertTrue(src("ui/chat/ChatViewModelAgent.kt").contains("maxSteps = ag.stepLimit"))
    }

    @Test fun audioAttachments() {
        assertEquals(AttachmentKind.AUDIO, Attachments.kindOf("会议.m4a", null))
        assertEquals(AttachmentKind.AUDIO, Attachments.kindOf("x.bin", "audio/ogg"))
        assertEquals(AttachmentKind.IMAGE, Attachments.kindOf("a.png", null))
        val heard = Attachments.promptBlock(listOf(Attachment("a.mp3", "/x/a.mp3", kind = AttachmentKind.AUDIO)))
        assertTrue(heard.contains("[音频：a.mp3]"))
        val tr = Attachments.promptBlock(listOf(Attachment("a.mp3", "/x/a.mp3", kind = AttachmentKind.AUDIO, text = "你好")))
        assertTrue(tr.contains("<audio") && tr.contains("你好"))
        val w = AudioInput.wav(floatArrayOf(0f, 1f, -1f))
        assertEquals(44 + 6, w.size)
        assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4))
        assertEquals(java.io.File("/d/a.hear.wav").path, AudioInput.hearPath("/d/a.m4a"))
        assertEquals(listOf("i", "s"), AudioInput.media(listOf("i"), listOf("s"), vision = true, audio = true))
        assertEquals(listOf("s"), AudioInput.media(listOf("i"), listOf("s"), vision = false, audio = true))
        // 原生：纯音频 mmproj 也收；info 带 audio
        assertTrue(cpp("iris_engine.cpp").contains("!mtmd_support_audio(mtmd_)"))
        assertTrue(cpp("jni_bridge.cpp").contains("\\\"audio\\\":"))
    }

    // 3.6.7 第 2 包：游鱼换成太阳系背景（几何测试在 V3060702Test）
    @Test fun fishReplacedBySolar() {
        assertFalse(File("src/main/java/com/iris/localai/ui/components/HomeFish.kt").exists() || File("app/src/main/java/com/iris/localai/ui/components/HomeFish.kt").exists())
        assertTrue(src("ui/components/HomeSolar.kt").contains("object SolarSystem"))
    }

    @Test fun uiItems() {
        val cap = src("ui/chat/MenuCapsule.kt")
        assertTrue("胶囊从按钮里长出来", cap.contains("state.contentH") && cap.contains("an.left + (leftRoot - an.left) * lin")) // 3.6.7：几何挪进 geom()，变量名 a → an
        assertFalse("附件栏不再有小横条", src("ui/chat/ComposerAttachTray.kt").contains(".width(32.dp).height(4.dp)"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("settings.homeSolar"))
    }
}
