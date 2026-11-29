package com.iris.localai.v30

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.geniex.GenieX
import com.iris.localai.engine.geniex.GenieXLibs
import com.iris.localai.engine.geniex.GenieXSampling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.1.4：GenieX 0.10.0 → 0.12.0（LiteRT-LM 0.20.0 因 Java 25 类文件无法用当前 R8 构建，保持 0.18.0）。 */
class V314Test {
    private fun f(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = f(p).readText()

    private fun sampling(t: Float = 0.7f, topP: Float = 0.95f, topK: Int = 40, minP: Float = 0.05f, rep: Float = 1.1f, seed: Int = -1) =
        SamplingConfig(temperature = t, topP = topP, topK = topK, minP = minP, repeatPenalty = rep, maxNewTokens = 512,
            disableThinking = false, seed = seed, presencePenalty = 0.3f, frequencyPenalty = 0.2f)

    // ---- GenieX 0.12：显式采样值按原样使用（含 0）

    @Test fun genieXSamplerCarriesUserValues() {
        val a = GenieXSampling.args(sampling())
        assertEquals(0.7f, a.temperature); assertEquals(0.95f, a.topP); assertEquals(40, a.topK)
        assertEquals(0.05f, a.minP); assertEquals(1.1f, a.repetitionPenalty)
        assertEquals(0.3f, a.presencePenalty); assertEquals(0.2f, a.frequencyPenalty)
        assertNull("random seed stays unset (plugin random), not a literal 0", a.seed)
        assertEquals(0, GenieXSampling.args(sampling(seed = 0)).seed)   // 0 is now a real seed
        assertEquals(7, GenieXSampling.args(sampling(seed = 7)).seed)
    }

    @Test fun genieXZeroMeansOffLikeOurLlamaEngine() {
        val g = GenieXSampling.args(sampling(t = 0f))
        assertEquals(0f, g.temperature); assertEquals(1, g.topK)          // literal greedy
        assertEquals(1f, GenieXSampling.args(sampling(topP = 0f)).topP)   // top-p off, not "top-p 0"
        assertEquals(1f, GenieXSampling.args(sampling(topP = 1.5f)).topP)
        assertEquals(0.9f, GenieXSampling.args(sampling(topP = 0.9f)).topP)
        assertEquals(0, GenieXSampling.args(sampling(topK = 0)).topK)      // top-k 0 = off in llama.cpp
        assertEquals(0, GenieXSampling.args(sampling(topK = -3)).topK)
        assertEquals(0f, GenieXSampling.args(sampling(minP = 0f)).minP)    // was silently 0.05 in 0.10
        assertEquals(1f, GenieXSampling.args(sampling(rep = 0f)).repetitionPenalty)
        val eng = root("app/src/full/java/com/iris/localai/engine/geniex/GenieXEngine.kt")
        assertTrue(eng.contains("frequencyPenalty = s.frequencyPenalty, seed = s.seed"))
    }

    // ---- GenieX 0.12 「只收 org/repo 模型名」：IRIDIS 只传本地文件路径，不受影响

    @Test fun genieXLoadsLocalPathsNotHubNames() {
        val eng = root("app/src/full/java/com/iris/localai/engine/geniex/GenieXEngine.kt")
        assertTrue(eng.contains("modelPath = f.absolutePath"))
        assertTrue(eng.contains("LlmCreateInput(model_path = modelPath"))
        for (src in listOf(eng, root("app/src/full/java/com/iris/localai/engine/geniex/GenieXRuntime.kt"))) {
            assertFalse(src.contains("ModelManager"))
            assertFalse(src.contains("huggingface.co"))
            assertFalse(src.contains("resolveAlias"))
        }
    }

    @Test fun genieXRuntimePinnedTo012() {
        assertEquals("0.12.0", GenieX.VERSION)
        assertEquals("2.51", GenieX.QAIRT_VERSION)
        assertEquals(91_968_331L, GenieXLibs.AAR_BYTES)
        assertEquals("a758c08c5a5e6ad93cead3ff933c91fb64ff13bb8dd91054c3238ebe6da4b645", GenieXLibs.AAR_SHA256)
        assertTrue(GenieXLibs.AAR_URLS.all { "/geniex-android/0.12.0/geniex-android-0.12.0.aar" in it })
        assertEquals(27, GenieXLibs.PINS.size)
        assertEquals(4158224L, GenieXLibs.PINS.getValue("libQnnHtp.so").size)
        assertEquals(361192L, GenieXLibs.PINS.getValue("libgeniex_plugin_llama_cpp.so").size)
        for (a in listOf(73, 75, 79, 81)) GenieXLibs.forArch(a)
        val mb = GenieXLibs.installedBytes(81) / (1 shl 20)
        assertTrue("installed $mb MB", mb in 40..60)
        // a 0.10.0 runtime on disk asks for the new download
        assertEquals("0.10.0", GenieXLibs.oldRuntime(listOf("rt-0.10.0-v79"), "rt-0.12.0-v79"))
    }

    // ---- LiteRT-LM：0.20.0 的类文件是 Java 25（R8 8.7 读不了），保持 0.18.0，NPU 开关沿用 0.18 默认（全开）

    @Test fun liteRtStaysOn018() {
        val toml = root("gradle/libs.versions.toml")
        assertTrue(toml.contains("litertlm = \"0.18.0\"") && toml.contains("geniex = \"0.12.0\""))
        assertTrue(toml.contains("agp = \"8.7.3\""))
        val qc = root("app/src/full/java/com/iris/localai/engine/litert/QualcommNpuRuntime.kt")
        assertTrue(qc.contains("const val QNN_VERSION = \"2.50.0\""))
        // 0.18 has no NPU flag overrides; nothing sets them, so its NpuConfig defaults (all true) apply.
        assertFalse(root("app/src/full/java/com/iris/localai/engine/litert/LiteRtEngine.kt").contains("ForNpu"))
    }

    // ---- 发布

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.1.4", r.version)
        assertEquals(2, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        val cl = root("CHANGELOG.md")
        assertTrue(cl.indexOf("## 3.1.4") in 0 until cl.indexOf("## 3.1.3"))
        assertFalse(cl.substringBefore("## 3.1.3").contains("未真机测试"))
        val gradle = root("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 318"))
        assertTrue(gradle.contains("versionName = \"3.1.4\""))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b314_n1", "b314_n2")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }
}
