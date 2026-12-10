package com.iris.localai.imagegen

import com.iris.localai.imagegen.ProbeFacts
import com.iris.localai.imagegen.SelfCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckTest {
    private val good = ProbeFacts("SM8750", 79, true, true, true, true, 6000, setOf("sd15-qnn"))
    private fun v(f: ProbeFacts) = SelfCheck.verdicts(f).associateBy { it.modelId }

    @Test fun capableDevice() {
        val m = v(good)
        assertTrue(m["sd15-qnn"]!!.ok); assertFalse(m["sd15-qnn"]!!.reasonZh.contains("未下载"))
        assertFalse("sd15-mnn" in m) // 3.4.6：SD1.5 CPU（MNN）已删
        assertTrue(m["flux2-klein-4b"]!!.ok)
        assertTrue(m["z-image-turbo"]!!.ok)
    }

    @Test fun qnnRules() {
        assertFalse(v(good.copy(htpArch = 69))["sd15-qnn"]!!.ok)
        assertFalse(v(good.copy(htpArch = null))["sd15-qnn"]!!.ok)
        assertTrue(v(good.copy(htpArch = 73))["sd15-qnn"]!!.ok)
        assertFalse(v(good.copy(qnnRuntimePresent = false))["sd15-qnn"]!!.ok)
        assertFalse(v(good.copy(qnnBackendOk = false))["sd15-qnn"]!!.ok)
        assertFalse(v(good.copy(unsignedPd = false))["sd15-qnn"]!!.ok)
        assertFalse(v(good.copy(freeRamMb = 2499))["sd15-qnn"]!!.ok)
        assertTrue(v(good.copy(freeRamMb = 2500))["sd15-qnn"]!!.ok)
    }

    @Test fun reportIsChineseAndListsAll() {
        val r = SelfCheck.report(good, SelfCheck.verdicts(good))
        assertTrue(r.contains("SM8750")); assertTrue(r.contains("可用内存"))
        for (id in listOf("sd15-qnn", "flux2-klein-4b", "z-image-turbo")) assertTrue(id, r.contains(id)) // sd15-mnn hidden since 2.5.1
    }
}
