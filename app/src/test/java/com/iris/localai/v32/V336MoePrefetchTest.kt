package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc336：中间模式下的专家预读（本层选中专家的全部专家张量提前排队 + 下一层路由器预测下一层专家），
 * 后台线程发 WILLNEED，只在中间模式开。
 */
class V336MoePrefetchTest {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    @Test fun patchAddsPrefetch() {
        val patch = root("native-patches/llama-mmap-prefetch.patch")
        for (s in listOf(
            "LLAMA_HAS_MOE_PREFETCH", "llama_set_moe_prefetch(bool on)", "llama_moe_prefetch_stats(uint64_t * out, int n, bool reset)",
            "llama_moe_prefetch_op", "ggml_custom_4d(", "ffn_moe_prefetch_next", "ln.ffn_gate_inp", "ln.ffn_exp_probs_b",
            "ggml_argsort_top_k(ctx0, sel, n_expert_used)", "iris-moe-pf", "MADV_WILLNEED",
            // 只在专家留在主机内存（映射）、无 LES 槽位 / MoE cache 时插节点
            "llama_moe_prefetch_get() && selected_experts_mm == nullptr && moe_cache == nullptr",
            // vc335 的中间模式仍在
            "LLAMA_HAS_MMAP_EXPERTS", "ggml_cpu_moe_willneed(src0, matrix_row_counts, n_as)",
        )) assertTrue(s, patch.contains(s))
        // 计算线程只入队，madvise 只在后台线程
        val op = patch.substringAfter("void llama_moe_prefetch_op(").substringBefore("s.cv.notify_one();")
        assertTrue(!op.contains("madvise("))
    }

    @Test fun engineOnlyInMiddleMode() {
        val eng = root("app/src/main/cpp/iris_engine.cpp")
        assertTrue(eng.contains("llama_set_moe_prefetch(moe_mid || lco_inplace);"))
        // 加载失败、卸载时关
        assertTrue(Regex("llama_set_moe_prefetch\\(false\\)").findAll(eng).count() >= 2)
        assertTrue(eng.contains("llama_moe_prefetch_stats(nullptr, 0, true);"))
        assertTrue(eng.contains("moe prefetch: predicted"))
        // 开关在 moe_mid 最终确定（LES 退回）之后
        assertTrue(eng.indexOf("llama_set_moe_prefetch(moe_mid || lco_inplace);") > eng.indexOf("moe_mid = false;"))
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 336)
        assertTrue(Regex("versionName = \"(?:3\\.[34567]|4\\.0)\\.\\d+( Beta\\d+)?\"").containsMatchIn(g)) // 3.3.x
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.0" }
        assertTrue(r.items.any { it.res == R.string.b330_n2 })
        assertTrue(root("CHANGELOG.md").contains("vc336"))
    }
}
