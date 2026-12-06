package com.iris.localai.v32

import com.iris.localai.engine.Backend
import com.iris.localai.engine.GgufQuant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** vc344：专家按需加载生效时 MoE 不走 NPU（CPU/HTP 每层交替会出乱码）；整模型常驻、稠密模型不受影响。 */
class V344NpuMoeTest {
    private val moe = GgufQuant.Info(types = emptySet(), arch = "qwen35moe", expertCount = 256, expertUsed = 8)
    private val dense = GgufQuant.Info(types = emptySet(), arch = "qwen3")

    @Test fun moeCpuDropsNpu() {
        assertEquals(listOf(Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.CPU), moe, moeCpu = true))
        assertEquals(listOf(Backend.GPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.GPU, Backend.CPU), moe, moeCpu = true))
        assertEquals(listOf(Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU), moe, moeCpu = true))
    }

    @Test fun residentMoeKeepsNpu() {
        assertEquals(listOf(Backend.NPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.CPU), moe, moeCpu = false))
        assertEquals(listOf(Backend.NPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.CPU), moe))
    }

    @Test fun denseUnaffected() {
        assertEquals(listOf(Backend.NPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.CPU), dense, moeCpu = true))
        assertEquals(listOf(Backend.NPU), GgufQuant.chainFor(listOf(Backend.NPU), null, moeCpu = true))
    }

    @Test fun engineManagerPassesMoeCpu() {
        val em = File("app/src/main/java/com/iris/localai/engine/EngineManager.kt").readText()
        assertTrue(em.contains("BackendPlanner.chain(preferred, options, crashed), quant, moeCpu)"))
    }
}
