package com.iris.localai.v34

import com.iris.localai.data.GgufFolder
import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.Backend
import com.iris.localai.engine.load.EngineCtx
import com.iris.localai.imagegen.ImageGenGuard
import com.iris.localai.imagegen.SdRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.iris.localai.imagegen.Backend as ImgBackend

/** 3.4.5（3040504）：自查 Bug C-01~C-06（I-026）；死功能清理第一批（I-027）。 */
class V3040504Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    /** C-01：文本模型正在回复时，会卸载它的生图（SD.cpp / QNN）不开始；生图页先检查再卸载。 */
    @Test fun c01ImageGenDoesNotCutRunningReply() {
        assertTrue(ImageGenGuard.blockedByChat(ImgBackend.SDCPP, chatBusy = true))
        assertTrue(ImageGenGuard.blockedByChat(ImgBackend.QNN, chatBusy = true))
        assertFalse(ImageGenGuard.blockedByChat(ImgBackend.SDCPP, chatBusy = false))
        assertFalse(ImageGenGuard.blockedByChat(ImgBackend.MNN_CPU, chatBusy = true))
        assertTrue(ImageGenGuard.CHAT_BUSY.isNotBlank())
        val vm = src("ui/imagegen/ImageGenViewModel.kt")
        val check = vm.indexOf("ImageGenGuard.blockedByChat(model.backend, container.engine.busy.value != null)")
        val unload = vm.indexOf("container.engine.unload(I18n.s(R.string.chat_19a9bc))")
        assertTrue(check in 0 until unload)
        assertFalse(vm.contains("if (model.backend == Backend.QNN || model.backend == Backend.SDCPP) runCatching { container.engine.unload"))
    }

    /** C-02：只有 GGUF / MNN 会因内存紧而缩上下文；LiteRT（GPU / NPU）、QAIRT、Edge0 不缩，也不提示「已缩短」。 */
    @Test fun c02ShrinkOnlyWhereItWorks() {
        assertTrue(EngineCtx.canShrink(ModelFormat.GGUF, Backend.CPU))
        assertTrue(EngineCtx.canShrink(ModelFormat.MNN, Backend.GPU))
        assertFalse(EngineCtx.canShrink(ModelFormat.LITERT, Backend.GPU))
        assertFalse(EngineCtx.canShrink(ModelFormat.LITERT, Backend.NPU))
        assertFalse(EngineCtx.canShrink(ModelFormat.QAIRT, Backend.NPU))
        assertFalse(EngineCtx.canShrink(ModelFormat.EDGE0, Backend.CPU))
        // 真的变小才提示
        assertTrue(EngineCtx.cutNotice(ModelFormat.GGUF, Backend.CPU, 16384, 8192))
        assertFalse(EngineCtx.cutNotice(ModelFormat.GGUF, Backend.CPU, 8192, 8192))
        assertFalse(EngineCtx.cutNotice(ModelFormat.LITERT, Backend.GPU, 16384, 8192))
        // MNN 设 128K 实际只用 32768：缩到 40000 不算缩短
        assertFalse(EngineCtx.cutNotice(ModelFormat.MNN, Backend.CPU, 131072, 40000))
        assertTrue(EngineCtx.cutNotice(ModelFormat.MNN, Backend.CPU, 131072, 16384))
        assertTrue(src("engine/EngineManager.kt").contains("EngineCtx.shrinkOnLoad(model.format, preferred, moe, memConfirmed)"))
    }

    /** C-03：内存预检按引擎实际用的上下文估；MNN / GenieX 回报引擎上限，面板不再列出无效选项。 */
    @Test fun c03EffectiveContext() {
        assertEquals(32768, EngineCtx.effective(ModelFormat.MNN, Backend.CPU, 131072))
        assertEquals(512, EngineCtx.effective(ModelFormat.MNN, Backend.CPU, 256))
        assertEquals(EngineCtx.NPU_FIXED_ESTIMATE, EngineCtx.effective(ModelFormat.QAIRT, Backend.NPU, 131072))
        assertEquals(EngineCtx.NPU_FIXED_ESTIMATE, EngineCtx.effective(ModelFormat.LITERT, Backend.NPU, 65536))
        assertEquals(65536, EngineCtx.effective(ModelFormat.LITERT, Backend.GPU, 65536))
        assertEquals(131072, EngineCtx.effective(ModelFormat.GGUF, Backend.NPU, 524288))
        assertEquals(524288, EngineCtx.effective(ModelFormat.GGUF, Backend.CPU, 524288))
        assertEquals(4096, EngineCtx.effective(ModelFormat.EDGE0, Backend.CPU, 2048))
        assertEquals(0, EngineCtx.effective(ModelFormat.MNN, Backend.CPU, 0))
        assertTrue(src("engine/EngineManager.kt").contains("EngineCtx.effective(model.format, backend, cfg0.contextLength)"))
        val full = root("app/src/full/java/com/iris/localai/engine/mnn/MnnEngine.kt")
        assertTrue(full.contains("trainContextLength = com.iris.localai.engine.load.EngineCtx.MNN_MAX"))
    }

    /** C-04：关掉风险提示后，智能体 / 本地 API 的 SD.cpp 生图也跳过内存预检；报错不再提页面上的按钮。 */
    @Test fun c04AgentAndApiFollowWarnPopups() {
        assertTrue(ImageGenGuard.skipMemoryCheck(ImgBackend.SDCPP, warnPopups = false))
        assertFalse(ImageGenGuard.skipMemoryCheck(ImgBackend.SDCPP, warnPopups = true))
        assertFalse(ImageGenGuard.skipMemoryCheck(ImgBackend.QNN, warnPopups = false))
        val low = ImageGenGuard.forAgent(SdRules.LowMemory("点『改用 CPU』／『仍然生成』"))
        assertTrue(low is SdRules.LowMemory)
        assertNotEquals("点『改用 CPU』／『仍然生成』", low.message)
        assertFalse(low.message!!.contains("仍然生成"))
        val other = IllegalStateException("x")
        assertSame(other, ImageGenGuard.forAgent(other))
        assertTrue(src("server/AppApiMedia.kt").contains("warnPopups = { c.settings.current.warnPopups }"))
        assertTrue(src("agent/core/AgentSettings.kt").contains("warnPopups = {"))
    }

    /** C-05：分卷 GGUF 第一卷把同目录其余分卷算进大小。 */
    @Test fun c05SplitGgufCountsAllShards() {
        val first = "Qwen3-30B-A3B-Q4_K_M-00001-of-00003.gguf"
        val names = listOf(
            first,
            "Qwen3-30B-A3B-Q4_K_M-00002-of-00003.gguf",
            "Qwen3-30B-A3B-Q4_K_M-00003-of-00003.gguf",
            "Qwen3-30B-A3B-Q8_0-00002-of-00003.gguf", // 别的量化
            "Qwen3-30B-A3B-Q4_K_M-00002-of-00004.gguf", // 总卷数不同
            "other.gguf",
        )
        assertEquals(
            listOf("Qwen3-30B-A3B-Q4_K_M-00002-of-00003.gguf", "Qwen3-30B-A3B-Q4_K_M-00003-of-00003.gguf"),
            GgufFolder.splitSiblings(first, names).sorted(),
        )
        assertTrue(GgufFolder.splitSiblings("Qwen3-30B-A3B-Q4_K_M-00002-of-00003.gguf", names).isEmpty())
        assertTrue(GgufFolder.splitSiblings("plain.gguf", names).isEmpty())
        assertTrue(src("data/ModelRepository.kt").contains("GgufFolder.splitSiblings(f.name"))
    }

    /** C-06：点了「仍要加载」后按原上下文加载，不再重复同样的内存提示。 */
    @Test fun c06ConfirmedLoadNoShrinkNoRepeatWarning() {
        assertTrue(EngineCtx.shrinkOnLoad(ModelFormat.GGUF, Backend.CPU, moe = false, userConfirmed = false))
        assertFalse(EngineCtx.shrinkOnLoad(ModelFormat.GGUF, Backend.CPU, moe = false, userConfirmed = true))
        assertFalse(EngineCtx.shrinkOnLoad(ModelFormat.MNN, Backend.GPU, moe = false, userConfirmed = true))
        assertFalse(EngineCtx.shrinkOnLoad(ModelFormat.GGUF, Backend.CPU, moe = true, userConfirmed = false))
        assertFalse(EngineCtx.shrinkOnLoad(ModelFormat.LITERT, Backend.GPU, moe = false, userConfirmed = false))
        assertTrue(EngineCtx.warnOnLoad(short = true, warnPopups = true, userConfirmed = false))
        assertFalse(EngineCtx.warnOnLoad(short = true, warnPopups = true, userConfirmed = true))
        assertFalse(EngineCtx.warnOnLoad(short = true, warnPopups = false, userConfirmed = false))
        assertFalse(EngineCtx.warnOnLoad(short = false, warnPopups = true, userConfirmed = false))
        // 两处「仍要加载」都带上确认标记，EngineManager 一路传到 loadLocked
        assertTrue(src("ui/chat/ChatViewModel.kt").contains("c.engine.load(p.first, userConfirmedMemory = true)"))
        assertTrue(src("ui/models/ModelsScreen.kt").contains("c.engine.load(p.first, userConfirmedMemory = true)"))
        assertTrue(src("engine/EngineManager.kt").contains("memConfirmed = userConfirmedMemory"))
    }

    /** I-027 第一批：死开关 / 只写字段 / 无人调用的永久删除入口已删。 */
    @Test fun deadCodeBatch1Removed() {
        assertFalse(src("data/Models.kt").contains("topBarCapsules"))
        assertFalse(src("data/Models.kt").contains("liquidGlass"))
        assertTrue(src("ui/theme/Theme.kt").contains("LIQUID")) // 液态玻璃风格本身保留
        assertFalse(src("ui/settings/SettingsViewModel.kt").contains("deleteAllConversations"))
        assertFalse(src("ui/chat/ChatViewModel.kt").contains("quickPhoneCommand"))
        assertFalse(src("ui/settings/GenieXSettings.kt").contains("fun GenieXSection("))
        assertFalse(File("app/src/main/java/com/iris/localai/ui/components/SoftKit.kt").exists() ||
            File("../app/src/main/java/com/iris/localai/ui/components/SoftKit.kt").exists())
    }
}
