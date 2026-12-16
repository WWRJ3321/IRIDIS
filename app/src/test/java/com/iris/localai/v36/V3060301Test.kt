package com.iris.localai.v36

import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.data.Attachment
import com.iris.localai.data.AttachmentKind
import com.iris.localai.ui.chat.AudioInput
import com.iris.localai.ui.components.FishSwim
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
        assertEquals("/d/a.hear.wav", AudioInput.hearPath("/d/a.m4a"))
        assertEquals(listOf("i", "s"), AudioInput.media(listOf("i"), listOf("s"), vision = true, audio = true))
        assertEquals(listOf("s"), AudioInput.media(listOf("i"), listOf("s"), vision = false, audio = true))
        // 原生：纯音频 mmproj 也收；info 带 audio
        assertTrue(cpp("iris_engine.cpp").contains("!mtmd_support_audio(mtmd_)"))
        assertTrue(cpp("jni_bridge.cpp").contains("\\\"audio\\\":"))
    }

    @Test fun fishGeometry() {
        assertEquals(0f, FishSwim.halfWidth(-0.1f, 10f), 0f)
        assertTrue(FishSwim.halfWidth(0.4f, 10f) > FishSwim.halfWidth(0.05f, 10f))
        assertTrue(FishSwim.halfWidth(0.99f, 10f) > FishSwim.halfWidth(0.85f, 10f)) // 尾鳍张开
        val f = FishSwim.Fish(100f, 100f, 0f, 50f, 120f, 12f, 3, 0)
        repeat(200) { FishSwim.step(f, 1f / 30f, 400f, 800f, { n -> FishSwim.hash01(n) }) }
        assertTrue(FishSwim.density(f, f.x, f.y) > 0f)
        assertEquals(0f, FishSwim.density(f, f.x + 1000f, f.y + 1000f), 0f)
    }

    @Test fun uiItems() {
        val cap = src("ui/chat/MenuCapsule.kt")
        assertTrue("胶囊从按钮里长出来", cap.contains("state.contentH") && cap.contains("an.left + (leftRoot - an.left) * lin")) // 3.6.7：几何挪进 geom()，变量名 a → an
        assertFalse("附件栏不再有小横条", src("ui/chat/ComposerAttachTray.kt").contains(".width(32.dp).height(4.dp)"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("settings.homeFish"))
    }
}
