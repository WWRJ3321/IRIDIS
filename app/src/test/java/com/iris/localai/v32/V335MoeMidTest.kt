package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.GgufQuant
import com.iris.localai.engine.MoeLoad
import com.iris.localai.engine.load.MoeLowMemoryKill
import com.iris.localai.engine.load.MoeLowMemoryKill.IMPORTANCE_PERCEPTIBLE
import com.iris.localai.engine.load.MoeLowMemoryKill.REASON_LOW_MEMORY
import com.iris.localai.engine.load.MoeLowMemoryKill.REASON_OTHER
import com.iris.localai.engine.load.MoeLowMemoryKill.REASON_SIGNALED
import com.iris.localai.engine.load.MoeLowMemoryKill.SIGKILL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc335：MoE 专家按需加载「中间模式」（专家留映射、其余 repack 常驻、按选中专家 WILLNEED），
 * 以及常驻 MoE 被低内存杀后下次自动改中间模式。
 */
class V335MoeMidTest {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private val fg = 100     // IMPORTANCE_FOREGROUND
    private val cached = 400 // IMPORTANCE_CACHED

    @Test fun lowMemoryKillRule() {
        // 前台被低内存杀：算
        assertTrue(MoeLowMemoryKill.lowMemoryKill(REASON_LOW_MEMORY, 0, fg, null, generating = false))
        assertTrue(MoeLowMemoryKill.lowMemoryKill(REASON_LOW_MEMORY, 0, IMPORTANCE_PERCEPTIBLE, null, generating = false))
        // 退到后台（缓存）被杀：不算；但后台仍在生成时被杀：算
        assertFalse(MoeLowMemoryKill.lowMemoryKill(REASON_LOW_MEMORY, 0, cached, null, generating = false))
        assertTrue(MoeLowMemoryKill.lowMemoryKill(REASON_LOW_MEMORY, 0, cached, null, generating = true))
        // 部分系统记成 SIGKILL / OTHER，只有描述说是内存才算
        assertTrue(MoeLowMemoryKill.lowMemoryKill(REASON_SIGNALED, SIGKILL, fg, "lmk: kill", generating = false))
        assertTrue(MoeLowMemoryKill.lowMemoryKill(REASON_OTHER, 0, fg, "Low memory", generating = true))
        assertFalse(MoeLowMemoryKill.lowMemoryKill(REASON_SIGNALED, SIGKILL, fg, null, generating = true))
        assertFalse(MoeLowMemoryKill.lowMemoryKill(REASON_SIGNALED, 11, fg, "memory", generating = true))
        // 用户划掉 / 原生崩溃 / 未知重要度：不算
        assertFalse(MoeLowMemoryKill.lowMemoryKill(10, 0, fg, null, generating = true))
        assertFalse(MoeLowMemoryKill.lowMemoryKill(5, 0, fg, null, generating = true))
        assertFalse(MoeLowMemoryKill.lowMemoryKill(REASON_LOW_MEMORY, 0, 0, null, generating = false))
    }

    @Test fun markOnlyResidentMoeOnCpu() {
        assertTrue(MoeLowMemoryKill.shouldMark(moe = true, moeCpu = false, cpuBackend = true))
        assertFalse(MoeLowMemoryKill.shouldMark(moe = true, moeCpu = true, cpuBackend = true))
        assertFalse(MoeLowMemoryKill.shouldMark(moe = true, moeCpu = false, cpuBackend = false))
        assertFalse(MoeLowMemoryKill.shouldMark(moe = false, moeCpu = false, cpuBackend = true))
    }

    @Test fun killedMeansNotFitsButManualOffStaysResident() {
        // 被杀过 → fits=false：自动 → 按需（CPU 上即中间模式）；手动关 → 仍整模型常驻；手动开 → 按需
        val info = GgufQuant.Info(types = emptySet(), arch = "minicpm5_moe", expertCount = 160, expertUsed = 8)
        assertTrue(MoeLoad.active(null, info, fits = false))
        assertTrue(MoeLoad.active(true, info, fits = false))
        assertFalse(MoeLoad.active(false, info, fits = false))
        val src = root("app/src/main/java/com/iris/localai/engine/EngineManager.kt")
        assertTrue(src.contains("&& !lowMemKilled"))
        assertTrue(src.contains("crashMemory.markResidentMoe(model.id)"))
        assertTrue(src.contains("crashMemory.residentMoeGenerating(true)"))
        assertTrue(src.contains("crashMemory.residentMoeGenerating(false)"))
        assertTrue(Regex("crashMemory\\.clearResidentMoe\\(\\)").findAll(src).count() >= 4)
        val backend = root("app/src/main/java/com/iris/localai/engine/Backend.kt")
        assertTrue(backend.contains("MoeLowMemoryKill.lowMemoryKill(last.reason, last.status, last.importance, last.description, generating)"))
    }

    @Test fun nativeMiddleMode() {
        val eng = root("app/src/main/cpp/iris_engine.cpp")
        assertTrue(eng.contains("moe_mid = moe_cpu && !devices[0] && params.use_mmap;"))
        assertTrue(eng.contains("if (moe_cpu && !moe_mid) mp.use_extra_bufts = false;"))
        assertTrue(eng.contains("llama_set_mmap_experts(moe_mid);"))
        assertTrue(eng.contains("ggml_cpu_set_moe_willneed(moe_mid || lco_inplace);"))
        assertTrue(eng.contains("llama_set_mmap_experts(false);"))
        val patch = root("native-patches/llama-mmap-prefetch.patch")
        for (s in listOf("LLAMA_HAS_MMAP_EXPERTS", "llama_set_mmap_experts", "llama_mmap_get_experts()",
            "GGML_CPU_HAS_MOE_WILLNEED", "MADV_WILLNEED", "ggml_cpu_moe_willneed(src0, matrix_row_counts, n_as)",
            "!llama_mmap_get_prefetch() && !llama_mmap_get_experts()")) assertTrue(s, patch.contains(s))
        // 专家留在普通 CPU buffer（不经 extra bufts 选择）
        assertTrue(patch.contains("overrides->buft == ggml_backend_cpu_buffer_type() && use_mmap && llama_mmap_get_experts()"))
    }

    @Test fun releaseNotes() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.3.0", r.version)
        assertTrue(r.items.any { it.res == R.string.b330_n2 })
        assertTrue(root("CHANGELOG.md").contains("vc335"))
    }
}
