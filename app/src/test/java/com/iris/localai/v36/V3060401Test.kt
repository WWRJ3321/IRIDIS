package com.iris.localai.v36

import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.data.Attachment
import com.iris.localai.data.AttachmentKind
import com.iris.localai.ui.chat.GlitchInput
import com.iris.localai.ui.chat.VideoInput
import com.iris.localai.util.io.Attachments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.4：视频输入、语音效果融合、相机缩略图、审查修复。 */
class V3060401Test {
    private fun src(rel: String) = File("src/main/java/com/iris/localai/$rel").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun videoKinds() {
        assertEquals(AttachmentKind.VIDEO, Attachments.kindOf("旅行.mp4", null))
        assertEquals(AttachmentKind.VIDEO, Attachments.kindOf("x.bin", "video/quicktime"))
        assertEquals(AttachmentKind.AUDIO, Attachments.kindOf("x.webm", "audio/webm"))
        assertEquals(AttachmentKind.VIDEO, Attachments.kindOf("x.webm", null))
        assertEquals(AttachmentKind.AUDIO, Attachments.kindOf("x.m4a", null))
    }

    @Test fun videoFramesPlan() {
        assertEquals(1, VideoInput.frameCount(300, 8))
        assertEquals(5, VideoInput.frameCount(4_500, 8))
        assertEquals(8, VideoInput.frameCount(600_000, 8))
        assertEquals(0, VideoInput.frameCount(10_000, 0))
        assertEquals(listOf(8), VideoInput.budgets(1))
        assertEquals(listOf(3, 3, 2), VideoInput.budgets(3))
        assertEquals(8, VideoInput.budgets(5).sum())
        assertEquals(500_000L, VideoInput.frameTimeUs(4_000, 0, 4))
        assertEquals(3_500_000L, VideoInput.frameTimeUs(4_000, 3, 4))
        assertEquals(java.io.File("/d/v.f2s512.jpg").path, VideoInput.framePath("/d/v.mp4", 2, 512))
        assertTrue(Attachments.isDerivedMedia("v.mp4", "v.f0s1024.jpg") && Attachments.isDerivedMedia("a.m4a", "a.hear.wav.cut"))
        assertEquals(8, VideoInput.framesFor(0)); assertEquals(3, VideoInput.framesFor(4096)); assertEquals(8, VideoInput.framesFor(32768)); assertEquals(1, VideoInput.framesFor(512))
        assertTrue(Attachments.isDerivedMedia("v.mp4", "v.f0.jpg"))
        assertTrue(Attachments.isDerivedMedia("a.m4a", "a.hear.wav"))
        assertFalse(Attachments.isDerivedMedia("v.mp4", "vv.f0.jpg"))
    }

    @Test fun videoPrompt() {
        val v = Attachment("v.mp4", "/x/v.mp4", kind = AttachmentKind.VIDEO)
        assertTrue(Attachments.promptBlock(listOf(v), vision = true).contains("[视频：v.mp4"))
        assertTrue(Attachments.promptBlock(listOf(v), vision = false).contains("看不到画面"))
        assertTrue(Attachments.promptBlock(listOf(v.copy(text = "大家好")), vision = true).contains("<video_audio"))
        val r = src("ui/chat/ChatViewModelReply.kt")
        assertTrue("外部模型也拿到帧", r.contains("}) + frames"))
        assertTrue("只听不看的模型不被告知有画面", r.contains("promptBlock(lastUser.attachments, vision)"))
    }

    @Test fun glitchFusion() {
        assertEquals(0f, GlitchInput.traceAlpha(0f), 0f)
        assertEquals(GlitchInput.TRACE_ALPHA, GlitchInput.traceAlpha(0.3f), 1e-4f)
        assertEquals(0f, GlitchInput.traceAlpha(0.95f), 0f)
        assertEquals(900L, GlitchInput.DURATION_MS)
        val g = src("ui/chat/ComposerGlitch.kt")
        assertTrue(g.contains("rememberTextMeasurer(cacheSize = 64)"))
        assertFalse("不再用色块盖字", g.contains("cellKind(burst"))
        assertTrue("段结束后不留空格", g.contains("for (h in g.hidden)") && g.contains("g.hidden = hid"))
        assertTrue(src("ui/chat/Composer.kt").contains("glitch.revision.let { glitchTransformation(glitch) }"))
    }

    @Test fun cameraFixes() {
        val c = src("ui/chat/InAppCamera.kt")
        assertTrue(c.contains("LatestThumb(") && c.contains("onGallery"))
        assertTrue(c.contains("ERROR_CAMERA_CLOSED") && c.contains("disposed[0] = true"))
        assertTrue(c.contains("removeObservers(owner) }\n            runCatching { provider?.unbindAll() }"))
        assertTrue(c.contains("while (shot == null)"))
        val s = src("ui/chat/ChatScreen.kt")
        assertTrue(s.contains("sysCameraPermission.launch(Manifest.permission.CAMERA)"))
        assertTrue(s.contains("onGallery = {"))
        assertTrue(src("ui/chat/InAppGallery.kt").contains("thumbKey(id, px)"))
    }

    @Test fun auditAll() {
        assertTrue(src("ui/chat/ChatViewModelMemory.kt").contains("IncognitoRule.blocksSave(convId, incognitoId.value)) return"))
        assertTrue(src("ui/chat/ChatViewModelAgent.kt").contains("AgentStop.REPEATED"))
        assertTrue(src("ui/chat/ChatViewModelReply.kt").contains("ensureTranscripts()") && src("ui/chat/ChatViewModelAgent.kt").contains("ensureTranscripts()"))
        assertFalse(src("ui/chat/ChatViewModel.kt").contains("transcribeIfDeaf"))
        assertTrue(src("voice/AudioFileDecoder.kt").contains("targetRate"))
        assertTrue(src("ui/chat/InAppCamera.kt").contains("BackHandler(enabled = shot != null)") && src("ui/chat/InAppCamera.kt").contains("CameraStab.cropOverscan(file)"))
        val r = CameraStabCrop.rect(1080, 1440); assertEquals(999, r.first); assertEquals(1333, r.second)
        assertTrue(src("util/io/StorageUsage.kt").contains("!derived(f.name)"))
        assertTrue(src("ui/chat/AudioInput.kt").contains("fun cutNote"))
        assertTrue(Attachments.promptBlock(listOf(Attachment("a.mp3", "/x/a.mp3", kind = AttachmentKind.AUDIO, text = " "))).contains("[音频：a.mp3]"))
    }

    private object CameraStabCrop { fun rect(w: Int, h: Int) = (w / com.iris.localai.ui.chat.CameraStab.OVERSCAN).toInt() to (h / com.iris.localai.ui.chat.CameraStab.OVERSCAN).toInt() }

    @Test fun agentRepeatStop() {
        assertEquals(4, AgentSettings.REPEAT_STOP)
        assertTrue(src("agent/core/AgentLoop.kt").contains("repeats >= AgentSettings.REPEAT_STOP"))
    }
}
