package com.iris.localai.data

import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.Backend
import com.iris.localai.engine.BackendCapabilities
import com.iris.localai.engine.BackendEnvironment
import com.iris.localai.engine.NpuIds
import com.iris.localai.data.RecommendedCatalog as R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.4.4 (Issue #6): MediaTek NeuroPilot NPU through LiteRT-LM. 3.4.6：天玑 NPU 已移除，这里只留文件名识别与「不可用」检查。 */
class V244Test {
    private val mt = "Gemma3-1B-IT_q4_ekv1280_mt6991.litertlm"

    @Test fun mediatekFileNamesAndChips() {
        assertEquals("mt6991", NpuIds.targetSoc(mt))
        assertEquals("mt6989", NpuIds.targetSoc("Gemma3-1B-IT_q4_ekv1280_mt6989.litertlm"))
        assertEquals(1280, NpuIds.kvCapacity(mt))
        assertEquals("sm8750", NpuIds.targetSoc("Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm"))
        assertNull(NpuIds.targetSoc("gemma3-1b-it-int4.litertlm"))
        assertEquals("mt6991", NpuIds.baseSocId("MT6991"))
        assertEquals("mt6989", NpuIds.baseSocId("MT6989W"))
        assertTrue(NpuIds.isRemovedMediatekModel(mt)); assertFalse(NpuIds.isRemovedMediatekModel("Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm"))
        assertTrue(NpuIds.socMatches("mt6991", "mt6991"))
        assertFalse(NpuIds.socMatches("mt6989", "mt6991"))
        assertFalse(NpuIds.socMatches("mt6991", "sm8750"))
        assertTrue(NpuIds.isMediatekTarget("mt6991")); assertFalse(NpuIds.isMediatekTarget("sm8750")); assertFalse(NpuIds.isMediatekTarget(null))
        assertEquals(null, NpuIds.hexagonArch("Mediatek", "MT6991"))
    }

    @Test fun backendOptionsForMediatekFile() {
        val env = BackendEnvironment(hasOpenCl = false, npuSoc = "mt6991", npuRuntimeInstalled = true, fullFlavor = true)
        val opts = BackendCapabilities.options(ModelFormat.LITERT, mt, env)
        // 3.4.6：天玑 NPU 已移除 —— 三个后端都不可用，理由是同一句「可删除」。
        assertTrue(opts.none { it.available })
        assertTrue(opts.all { it.reason == com.iris.localai.I18n.s(com.iris.localai.R.string.b346_mtk_gone) })
        assertEquals(1280, BackendCapabilities.features(ModelFormat.LITERT, mt).fixedContext)
    }

    @Test fun catalogHasNoDimensityNpuBuild() {
        for (s in R.Section.entries) assertTrue(R.section(s).none { (it.kind as? R.Kind.Hub)?.file?.let(NpuIds::isRemovedMediatekModel) == true })
    }

    @Test fun downloadsFromModelScopeAndKeepsGenericPick() {
        assertTrue("litert-community/Gemma3-1B-IT" in com.iris.localai.data.DownloadSources.MODELSCOPE)
        val files = listOf(mt to 1L, "gemma3-1b-it-int4.litertlm" to 2L, "Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm" to 3L)
        assertEquals("gemma3-1b-it-int4.litertlm", com.iris.localai.data.MnnHub.pickLiteRtFile(files)?.first)
    }

    @Test fun npuLogNoLongerKeepsNeuronLines() {
        val lines = listOf("E/NeuronAdapter( 123): compile failed", "I/Other( 1): nothing", "E/qnn: graph failed")
        val got = com.iris.localai.engine.NpuLog.relevant(lines, 10)
        assertTrue("qnn" in got && "NeuronAdapter" !in got && "Other" !in got)
    }


    // ---- 删除消息 ----
    private fun msg(id: String, role: com.iris.localai.data.Role) = com.iris.localai.data.ChatMessage(id = id, role = role, content = id)






    private fun src(p: String) = java.io.File(p).readText()
}
