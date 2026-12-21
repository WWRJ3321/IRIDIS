package com.iris.localai.v32

import com.iris.localai.data.FormatPairs
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.RecommendedCatalog.Section
import com.iris.localai.engine.GgufQuant
import com.iris.localai.engine.MoeLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.3.3：推荐列表按 RJ 清单重排（每卡可切量化 / 格式）、特色模型栏关闭、MoE 默认按需加载 + 8 专家。 */
class V3030301Test {
    private fun card(name: String) = RecommendedCatalog.section(Section.CHAT).filter { it.name == name }.sortedBy(RecommendedCatalog::variantRank)
    private fun labels(name: String) = card(name).map { it.variant }

    @Test fun cardsSwitch() {
        for (n in listOf("Gemma 4 E2B", "Gemma 4 E4B", "Gemma 4 12B")) assertEquals(n, listOf("LiteRT", "Q4_0", "Q4_K_M"), labels(n)) // 4.0.0 Beta2：Gemma 默认官方 LiteRT
        for (n in listOf("Qwen3.5 0.8B", "Qwen3.5 2B", "Qwen3.5 4B", "Qwen3.5 9B", "Qwen3 0.6B", "Qwen3 1.7B", "Qwen3-VL 2B Thinking", "Qwen3-VL 4B Thinking", "Qwen3-VL 8B Thinking"))
            assertEquals(n, listOf("Q4_0", "Q4_K_M", "MNN"), labels(n))
        for (n in listOf("Spark X2.6 1.7B", "Spark X2.6 4B", "Nanbeige 4.2 3B")) assertEquals(n, listOf("Q4_0", "Q4_K_M"), labels(n))
        assertEquals(listOf("Q4_0", "APEX", "LCO"), labels(RecommendedCatalog.MINICPM5_NAME))
        // 一张卡里名字和用途一致（FormatPairs 才会合成一张）
        for (n in listOf("Gemma 4 E2B", "Qwen3.5 4B", "Qwen3-VL 8B Thinking", RecommendedCatalog.MINICPM5_NAME))
            assertEquals(n, 1, FormatPairs.groups(card(n)).size)
    }

    @Test fun ggufFilesAndIds() {
        val all = RecommendedCatalog.section(Section.CHAT)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        val q = card("Qwen3.5 4B").first()
        val k = q.kind as RecommendedCatalog.Kind.Gguf
        assertEquals("unsloth/Qwen3.5-4B-GGUF", k.repoId); assertEquals("Qwen3.5-4B-Q4_0.gguf", k.file); assertEquals("mmproj-BF16.gguf", k.mmproj)
        assertEquals("gemma-4-12b-it-Q4_K_M.gguf", (card("Gemma 4 12B")[2].kind as RecommendedCatalog.Kind.Gguf).file)
        // 去掉的：Opus 蒸馏、Qwen3 4B/8B
        assertTrue(all.none { "Opus" in it.id || it.name == "Qwen3 4B" || it.name == "Qwen3 8B" })
        // 魔搭镜像
        for (r in listOf("unsloth/Qwen3-VL-8B-Thinking-GGUF", "bartowski/MiniCPM5-15B-A2.5B-GGUF", "bartowski/Spark-X2.6-4B-GGUF"))
            assertTrue(r, com.iris.localai.data.DownloadSources.modelScopeFor(r) != null)
    }

    @Test fun defaultPickQ40() {
        val g = card("Qwen3.5 4B")
        assertEquals("Q4_0", FormatPairs.pick(g, null) { false }.variant)
        assertEquals("MNN", FormatPairs.pick(g, g.last().id) { false }.variant)
    }

    @Test fun featuredHidden() {
        assertFalse(Section.FEATURED in RecommendedCatalog.SHOWN)
        assertTrue(Section.CHAT in RecommendedCatalog.SHOWN)
    }

    @Test fun sameRepoHubOwner() {
        val (a, b) = card("Qwen3.5 4B").take(2)
        RecommendedCatalog.lastStarted = b.id
        assertFalse(RecommendedCatalog.ownsHub(a)); assertTrue(RecommendedCatalog.ownsHub(b))
        RecommendedCatalog.lastStarted = null
        assertTrue(RecommendedCatalog.ownsHub(a))
    }

    @Test fun moeDefaults() {
        assertTrue(MoeLoad.DEFAULT_ON)
        val big = GgufQuant.Info(types = emptySet(), arch = "minicpm5_moe", expertCount = 160, expertUsed = 16)
        val small = GgufQuant.Info(types = emptySet(), arch = "x", expertCount = 32, expertUsed = 4)
        assertEquals(8, MoeLoad.expertUsed(0, big))
        assertEquals(0, MoeLoad.expertUsed(0, small))
        assertEquals(12, MoeLoad.expertUsed(12, big))
        val cfg = java.io.File("app/src/main/java/com/iris/localai/data/ModelConfig.kt").readText()
        assertTrue(cfg.contains("moeCpu = m.moeCpu ?: MoeLoad.DEFAULT_ON"))
    }
}
