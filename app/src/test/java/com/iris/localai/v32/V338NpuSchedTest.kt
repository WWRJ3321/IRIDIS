package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc338：NPU + 专家按需加载（HTP / CPU 分段交替）时 MiniCPM5 输出乱码。
 * 上游调度器提前拷下一段输入时覆盖了当前 HTP 分段还在读的 host 内存（issue #32994），移植 PR #33496 为原生补丁。
 */
class V338NpuSchedTest {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    @Test fun patchSkipsOverlappingPrefetch() {
        val patch = root("native-patches/ggml-sched-host-overlap.patch")
        assertTrue(patch.startsWith("diff --git a/ggml/src/ggml-backend.cpp b/ggml/src/ggml-backend.cpp"))
        for (s in listOf(
            "static bool ggml_backend_sched_host_overlap(", "a_data < b_data + ggml_nbytes(b) && b_data < a_data + ggml_nbytes(a)",
            "in_use = ggml_backend_sched_host_overlap(node, input_cpy);", "in_use = ggml_backend_sched_host_overlap(node->src[s], input_cpy);",
            "ggml_iris_sched_overlap_fix", "iris-sched-host-overlap-pr33496",
        )) assertTrue(s, patch.contains(s))
        // 只加不删
        assertFalse(patch.lines().any { it.startsWith("-") && !it.startsWith("---") })
    }

    @Test fun appliedAfterOtherPatchesAndVerifiedInCi() {
        val deps = root("scripts/fetch-deps.sh")
        val loop = deps.lines().first { it.startsWith("PATCHES=\"native-patches/") }   // vc340: patch stack list (fetch-deps)
        assertTrue(loop.indexOf("ggml-sched-host-overlap.patch") > loop.indexOf("llama-mmap-prefetch.patch"))
        assertTrue(loop.indexOf("llama-mmap-prefetch.patch") > loop.indexOf("llama-les.patch"))
        val ci = root(".github/workflows/native.yml")
        assertTrue(ci.contains("grep -w ggml_iris_sched_overlap_fix"))
        assertTrue(ci.indexOf("ggml_iris_sched_overlap_fix") in ci.indexOf("build-llama-htp.sh") until ci.indexOf("name: Commit binaries"))
        // 补丁已带上，不用 HOSTBUF=0 的退路（保留性能）
        assertFalse(root("app/src/main/java/com/iris/localai/engine/llama/LlamaHtp.kt").contains("GGML_HEXAGON_HOSTBUF"))
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 338)
        assertTrue(Regex("versionName = \"(?:3\\.[34567]|4\\.0)\\.\\d+( Beta\\d+)?\"").containsMatchIn(g)) // 3.3.x
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.0" }
        assertTrue(r.items.any { it.res == R.string.b330_n3 })
        assertTrue(root("CHANGELOG.md").contains("vc338"))
    }
}
