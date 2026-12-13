package com.iris.localai.v36

import com.iris.localai.ui.chat.CameraZoom
import com.iris.localai.ui.chat.GlitchInput
import com.iris.localai.voice.DictationText
import com.iris.localai.engine.geniex.GenieX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.2：相机变焦逻辑、语音「解码」效果、听写末尾不丢字、GenieX 0.13.0。 */
class V3060201Test {
    private fun src(rel: String) = File("src/main/java/com/iris/localai/$rel").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun zoomPresets() {
        assertEquals(listOf(0.6f, 1f, 2f, 2.5f, 5f), CameraZoom.presets(0.6f, 20f))
        assertEquals(listOf(1f, 2f, 2.5f, 5f), CameraZoom.presets(1f, 8f))
        assertEquals(listOf(1f), CameraZoom.presets(1f, 1f))
        assertEquals("1×", CameraZoom.label(1f, true)); assertEquals("2.5", CameraZoom.label(2.5f)); assertEquals("0.6", CameraZoom.label(0.6f))
        assertEquals(0, CameraZoom.selected(1.02f, listOf(1f, 2f))); assertEquals(-1, CameraZoom.selected(1.5f, listOf(1f, 2f)))
        assertEquals(24, CameraZoom.focalMm(1f)); assertEquals(60, CameraZoom.focalMm(2.5f))
    }

    @Test fun zoomDragAndDial() {
        // 左拖放大、右拖缩小，夹在范围内
        assertTrue(CameraZoom.dragTo(1f, -100f, 1000f, 0.6f, 10f) > 1f)
        assertTrue(CameraZoom.dragTo(1f, 100f, 1000f, 0.6f, 10f) < 1f)
        assertEquals(10f, CameraZoom.dragTo(9f, -100000f, 1000f, 0.6f, 10f), 1e-4f)
        assertEquals(0f, CameraZoom.angle(2f, 2f), 1e-6f)
        assertTrue(CameraZoom.angle(4f, 2f) > 0f && CameraZoom.angle(1f, 2f) < 0f)
        // 对数：1→2 和 5→10 角度一样
        assertEquals(CameraZoom.angle(2f, 1f), CameraZoom.angle(10f, 5f), 1e-5f)
        val t = CameraZoom.ticks(0.6f, 10f)
        assertTrue(t.first().first == 0.6f && t.last().first == 10f)
        assertTrue(t.filter { it.second }.map { it.first }.containsAll(listOf(0.6f, 1f, 2f, 2.5f, 5f)))
        assertEquals(2f, CameraZoom.crossed(1.8f, 2.1f, listOf(1f, 2f)))
        assertNull(CameraZoom.crossed(1.2f, 1.5f, listOf(1f, 2f)))
    }

    @Test fun decodeGlitch() {
        // 从左到右依次解出，最后一个也在动画结束前完全显出
        assertTrue(GlitchInput.resolveAt(0, 5) < GlitchInput.resolveAt(4, 5))
        assertEquals(1f, GlitchInput.realAlpha(0.95f, 4, 5), 0f)
        assertEquals(0f, GlitchInput.realAlpha(0.2f, 0, 5), 0f)
        assertTrue(GlitchInput.scramble(3, 2, 7) in GlitchInput.SCRAMBLE)
        val s = src("ui/chat/ComposerGlitch.kt")
        // 3.6.4：解码为主，坐标标签只做淡淡的点缀
        assertTrue(s.contains("GlitchInput.traceAlpha(") && s.contains("GlitchInput.label("))
        assertTrue(s.contains("GlitchInput.scramble("))
    }

    @Test fun dictationKeepsTail() {
        assertEquals(1000, DictationText.tailStart(true, 1000, 1000 + 16000, 16000))
        assertEquals(-1, DictationText.tailStart(false, 1000, 30000, 16000))
        assertEquals(-1, DictationText.tailStart(true, 1000, 1000 + 4000, 16000))
        // 定稿只是实时文字的开头一截 → 保留实时文字
        assertEquals("你好呀有什么我可以帮你的吗", DictationText.pickFinal("你好呀有什么我", "你好呀有什么我可以帮你的吗"))
        assertEquals("你好呀，有什么可以帮你？", DictationText.pickFinal("你好呀，有什么可以帮你？", "你好呀有什么可以帮你"))
        assertEquals("实时", DictationText.pickFinal("", "实时"))
        assertEquals("改写了", DictationText.pickFinal("改写了", "别的字"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("DictationText.pickFinal(text, shown)"))
    }

    @Test fun geniex013() {
        assertEquals("0.13.0", GenieX.VERSION)
        assertEquals("2.51", GenieX.QAIRT_VERSION)
    }

    @Test fun systemFirstLongPressInApp() {
        val cs = src("ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("else launchCamera() },\n                    onPickPhotos = {"))
        assertTrue(cs.contains("onTakePhotoSystem = { if (pending.size >= Attachments.MAX_PER_MESSAGE) vm.showNotice(I18n.s(R.string.chat_926679, Attachments.MAX_PER_MESSAGE)) else openInAppCamera() }"))
        assertTrue(cs.contains("else openInAppGallery() }"))
        assertTrue(src("ui/chat/ComposerAttachTray.kt").contains("R.string.b362_use_inapp"))
        assertTrue(src("data/UpdateNotes.kt").contains("R.string.b362_n4"))
    }

    @Test fun cameraSmoothAndFullScreen() {
        // 平滑：一帧只走一部分，足够多帧后到位；不越过目标
        val a = CameraZoom.follow(1f, 2f, 16f)
        assertTrue(a > 1f && a < 2f)
        var z = 1f; repeat(120) { z = CameraZoom.follow(z, 2f, 16f) }
        assertEquals(2f, z, 1e-6f)
        assertTrue(CameraZoom.follow(2f, 1f, 16f) in 1f..2f)
        // 跨 1× 才算换镜头；没有超广角不算
        assertTrue(CameraZoom.lensSwitch(0.9f, 1.05f, 0.6f)); assertFalse(CameraZoom.lensSwitch(1.2f, 1.5f, 0.6f)); assertFalse(CameraZoom.lensSwitch(0.99f, 1.01f, 1f))
        val c = src("ui/chat/InAppCamera.kt")
        assertTrue(c.contains("DialogWindowProvider") && c.contains("MATCH_PARENT") && c.contains("navigationBarsPadding()"))
        assertTrue(c.contains("CameraZoom.follow(") && c.contains("CameraZoom.lensSwitch(") && c.contains("ImplementationMode.COMPATIBLE"))
        assertTrue(c.contains("zoomState.observe("))
    }

    @Test fun nonThinkingModels() {
        val E = com.iris.localai.engine.ThinkSupport
        val S = com.iris.localai.engine.ThinkSwitch
        // VisionPsy2 修正后的模板：注释里提到 enable_thinking，但永远填空思考块
        val vp = "{%- if add_generation_prompt %}\n    {#- VisionPsy2 is a non-thinking model: always pre-fill an empty think block, regardless of enable_thinking. #}\n    {{- '<|im_start|>assistant\\n<think>\\n\\n</think>\\n\\n' }}\n{%- endif %}"
        assertTrue(E.nonThinking(vp, null))
        assertFalse(S.supports(true, vp))
        assertFalse(E.templateThinks(vp))
        // 名字带 VisionPsy（旧模板也算）
        assertFalse(S.supports(true, "{%- if enable_thinking %}<think>{% endif %}", "VisionPsy2-850M-q4_k_m-imat.gguf"))
        // Qwen3 正常模板：有真开关 → 仍可思考
        val q3 = "{%- if enable_thinking is defined and enable_thinking is false %}{{- '<think>\\n\\n</think>\\n\\n' }}{%- endif %}"
        assertFalse(E.nonThinking(q3, "Qwen3-4B.gguf"))
        assertTrue(S.supports(true, q3, "Qwen3-4B.gguf"))
        assertTrue(src("data/UpdateNotes.kt").contains("R.string.b362_n5"))
    }

    @Test fun layoutPreviewMatchesHome() {
        val l = src("ui/settings/LayoutPage.kt")
        assertTrue(l.contains("glassSurface(shape, state = null)") && l.contains("IrisDimens.topBarControl") && l.contains("VoiceCapsule.WIDTH_DP"))
        assertFalse(l.contains("KeyboardArrowDown, null"))
    }

    @Test fun cameraCurveZoomAndCrossfade() {
        // 对数插值：中点是几何平均
        assertEquals(kotlin.math.sqrt(0.6f * 5f), CameraZoom.logLerp(0.6f, 5f, 0.5f), 1e-3f)
        assertEquals(5f, CameraZoom.logLerp(0.6f, 5f, 1f), 1e-4f)
        assertTrue(CameraZoom.nearSwitch(0.95f, 0.6f)); assertFalse(CameraZoom.nearSwitch(2f, 0.6f)); assertFalse(CameraZoom.nearSwitch(1f, 1f))
        // 灵敏度：同样拖 1/3 屏宽，倍数变化 ≥ ×2.5
        assertTrue(CameraZoom.dragTo(1f, -1000f / 3f, 1000f, 0.6f, 20f) > 2.5f)
        val c = src("ui/chat/InAppCamera.kt")
        assertTrue(c.contains("LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID") && c.contains("CameraZoom.logLerp(") && c.contains("as? androidx.compose.ui.window.DialogWindowProvider) ?:"))
    }

    @Test fun cameraStabilizeAndFullWindow() {
        val c = src("ui/chat/InAppCamera.kt")
        assertTrue(c.contains("LENS_OPTICAL_STABILIZATION_MODE_ON") && c.contains("fitInsetsTypes = 0") && c.contains("FLAG_LAYOUT_NO_LIMITS"))
    }

    @Test fun cameraOwnStabilization() {
        val st = com.iris.localai.ui.chat.CameraStab.State()
        // 静止：不补偿
        repeat(50) { com.iris.localai.ui.chat.CameraStab.feed(st, floatArrayOf(0f, 0f, 0f), 16f) }
        assertEquals(0f, com.iris.localai.ui.chat.CameraStab.offset(st, 1000f, 1333f, 1f).first, 1e-3f)
        // 突然向左转一下（绕 y 正转）：画面要往左挪回去（dx < 0），并且不超过放大留出的余量
        com.iris.localai.ui.chat.CameraStab.feed(st, floatArrayOf(0f, 2f, 0f), 16f)
        val (dx, _, _) = com.iris.localai.ui.chat.CameraStab.offset(st, 1000f, 1333f, 1f)
        assertTrue(dx < 0f && dx >= -1000f * (com.iris.localai.ui.chat.CameraStab.OVERSCAN - 1f) / 2f - 1e-3f)
        assertFalse(com.iris.localai.ui.chat.CameraStab.steady(st.rate))
        // 慢慢平移（有意移动）：补偿逐渐回零
        repeat(300) { com.iris.localai.ui.chat.CameraStab.feed(st, floatArrayOf(0f, 0f, 0f), 16f) }
        assertEquals(0f, com.iris.localai.ui.chat.CameraStab.offset(st, 1000f, 1333f, 1f).first, 0.5f)
        assertTrue(com.iris.localai.ui.chat.CameraStab.steady(st.rate))
        val c = src("ui/chat/InAppCamera.kt")
        assertTrue(c.contains("CameraStab.offset(") && c.contains("CameraStab.steady(") && c.contains("ZoomPresetRow(") && c.contains("smallShot("))
    }
}
