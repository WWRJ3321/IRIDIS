package com.iris.localai.v40

import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.mobi.MobiAssets
import com.iris.localai.engine.mobi.MobiRuntime
import com.iris.localai.engine.mobi.MobiSupport
import com.iris.localai.engine.mobi.MobiTurns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.3 第3包（4000303）：接入 MobiInfer，移除 Edge0。 */
class V4000303Test {
    private fun src(p: String) = listOf("app/src/main/java/com/iris/localai/$p", "../app/src/main/java/com/iris/localai/$p").map { File(it) }.first { it.exists() }.readText()
    private fun any(p: String) = listOf(p, "../$p").map { File(it) }.first { it.exists() }

    @Test fun onlyEightElite() {
        assertTrue(MobiSupport.archOk(79)); assertTrue(MobiSupport.archOk(81))
        assertFalse(MobiSupport.archOk(75)); assertFalse(MobiSupport.archOk(null))
    }

    @Test fun budgetAndContext() {
        assertEquals(10_200, MobiSupport.budgetMb(16_000_000_000L))
        assertEquals(8_900, MobiSupport.budgetMb(12_000_000_000L))
        assertEquals(3_800, MobiSupport.budgetMb(0))
        assertEquals(16_384, MobiSupport.context(0))
        assertEquals(1024, MobiSupport.context(256))
        assertEquals(16_384, MobiSupport.context(131_072))
        assertEquals(8192, MobiSupport.context(8192))
    }

    @Test fun assetFiles() {
        assertTrue(MobiAssets.isFileSet(listOf("models/qwen4-les-hexagon.gguf", "experts-htp-tiled/manifest.json", "README.md")))
        assertFalse(MobiAssets.isFileSet(listOf("models/qwen4-les-hexagon.gguf")))
        assertTrue(MobiAssets.shouldDownload("models/qwen4-les-hexagon.gguf"))
        assertTrue(MobiAssets.shouldDownload("experts-htp-tiled/layer_000.bin"))
        assertTrue(MobiAssets.shouldDownload("models/Qwen4-35B-A3B-DFlashSpine-IQ2.gguf"))
        assertTrue(MobiAssets.shouldDownload("SHA256SUMS"))
        assertFalse(MobiAssets.shouldDownload("models/Qwen4-35B-A3B-Dflash2-Q4_0.gguf"))
        assertFalse(MobiAssets.shouldDownload("models/mmproj-Qwen4-35B-A3B-Q8_0-pad4320.gguf"))
        assertFalse(MobiAssets.shouldDownload("README.md"))
        assertFalse(MobiAssets.shouldDownload(".gitattributes"))
    }

    @Test fun fiveTiersOneCard() {
        val items = com.iris.localai.data.RecommendedCatalog.mobiTiers()
        assertEquals(listOf("HQ2", "Mix23", "HQ3", "HQ4", "HQ5"), items.map { it.variant })
        assertEquals(1, items.map { it.name }.distinct().size)
        assertEquals(items.size, items.map { it.id }.distinct().size)
        items.forEach { assertTrue(it.id, com.iris.localai.data.DownloadSources.modelScopeFor(it.repoId!!) != null) }
        assertTrue(items.zipWithNext().all { (a, b) -> a.sizeBytes < b.sizeBytes })
    }

    @Test fun turns() {
        val h = listOf(
            PromptMessage("system", "你是助手"), PromptMessage("user", "你好"),
            PromptMessage("assistant", "<think>想想</think>\n你好呀"), PromptMessage("user", "再见"),
        )
        val p = MobiTurns.plan(h)!!
        assertEquals("再见", p.user)
        assertEquals(listOf("system" to "你是助手", "user" to "你好", "assistant" to "你好呀"), p.before)
        assertNull(MobiTurns.plan(h.dropLast(1)))
        assertEquals("答", MobiTurns.norm("<think>\nabc\n</think>\n答"))
        assertEquals("", MobiTurns.norm("<think>\n还没想完"))
    }

    @Test fun runtimePinnedAndOrdered() {
        assertEquals(64, MobiRuntime.APK_SHA256.length)
        assertTrue(MobiRuntime.APK_URL.startsWith("https://github.com/IPADS-SAI/Mobiinfer-Android/releases/download/v${MobiRuntime.VERSION}/"))
        val o = MobiRuntime.LOAD_ORDER
        assertEquals("libmobiinfer.so", o.last())
        assertTrue(o.indexOf("libggml-base.so") < o.indexOf("libllama.so"))
        assertTrue(o.indexOf("libomp.so") < o.indexOf("libggml-cpu.so"))
        assertTrue("libggml-htp-v79.so" in MobiRuntime.EXTRA && "libggml-htp-v81.so" in MobiRuntime.EXTRA)
    }

    @Test fun edge0Gone() {
        assertFalse(ModelFormat.entries.any { it.name == "EDGE0" })
        assertFalse(any("app/src/main/java/com/iris/localai/engine/mobi").resolve("../edge0").exists())
        assertFalse(any("app/src/main/cpp").resolve("edge0").exists())
        assertTrue(any("app/src/main/assets/licenses/apache-2.0-mobiinfer.txt").readText().contains("ADDITIONAL TERMS (COMMERCIAL USE)"))
        assertTrue(any("app/src/main/assets/licenses/index.json").readText().contains("apache-2.0-mobiinfer.txt"))
        assertTrue(any("app/proguard-rules.pro").readText().contains("-keep class com.mobiinfer.demo.LlamaEngine"))
        assertTrue(src("data/DownloadSources.kt").contains("MobiAssets.TIERS"))
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("it != ModelFormat.QAIRT && it != ModelFormat.MOBI"))
        assertTrue(any("app/src/full/java/com/iris/localai/engine/geniex/GenieXRuntime.kt").readText().contains("MobiRuntime.inProcess()"))
    }
}
