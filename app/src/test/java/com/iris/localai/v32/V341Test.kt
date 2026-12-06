package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.GgufQuant
import com.iris.localai.engine.MoeLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc341：普通 MiniCPM5 恢复推荐（LCO 排后面、标实验）；LCO 放得下时原地映射 + 专家 WILLNEED / 预读，
 * 放不下才槽位流式；LCO 也能调激活专家数（1..模型自带值，原生上下文级 llama_set_n_expert_used）。
 */
class V341Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/$p")

    private val gb = 1L shl 30
    private fun lcoInfo() = GgufQuant.Info(types = emptySet(), arch = "minicpm5_moe", expertCount = 160, expertUsed = 16,
        expsBytes = 53L * gb / 10, tensorBytes = 635L * gb / 100, kvBytesPerToken = 28L * 1024, lesPacked = true, lesLayers = 31)
    private fun plainInfo() = GgufQuant.Info(types = emptySet(), arch = "minicpm5_moe", expertCount = 160, expertUsed = 16)

    @Test fun expertsForLco() {
        val lco = lcoInfo()
        assertTrue(MoeLoad.lco(lco))
        assertEquals(16, MoeLoad.maxExperts(lco))
        assertEquals(8, MoeLoad.expertUsed(8, lco))
        assertEquals(16, MoeLoad.expertUsed(30, lco))
        assertEquals(1, MoeLoad.expertUsed(1, lco))
        assertEquals(0, MoeLoad.expertUsed(0, lco))
        // ordinary MoE unchanged: min(32, experts)
        assertEquals(32, MoeLoad.maxExperts(plainInfo()))
        assertEquals(30, MoeLoad.expertUsed(30, plainInfo()))
        // fewer active experts → fewer decode slots in the streamed estimate
        val f = 6_819_610_624L
        assertTrue(MoeLoad.lcoNeed(lco, f, 0, 4096, 8) < MoeLoad.lcoNeed(lco, f, 0, 4096))
        assertEquals(MoeLoad.lcoNeed(lco, f, 0, 4096), MoeLoad.lcoNeed(lco, f, 0, 4096, 16))
    }

    @Test fun streamOnlyWhenItDoesNotFit() {
        val lco = lcoInfo()
        assertFalse(MoeLoad.lesActive(null, lco, moeActive = false))
        assertTrue(MoeLoad.lesActive(null, lco, moeActive = true))
        assertTrue(MoeLoad.lesActive(true, lco, moeActive = false))
        assertFalse(MoeLoad.lesActive(false, lco, moeActive = true))
        val em = src("java/com/iris/localai/engine/EngineManager.kt")
        val branch = em.substringAfter("if (info != null && MoeLoad.lco(info)) {").substringBefore("// 自动「专家按需加载」")
        assertTrue(branch.contains("MemoryPreflight.fitsResident(resident, mi.availMem, mi.totalMem)"))
        assertTrue(branch.contains("MoeLoad.lesActive(cfg.les, info, moeActive = !fits)"))
        assertTrue(branch.contains("to stream"))
        assertTrue(em.contains("expertUsed = if (model.format == ModelFormat.GGUF) MoeLoad.expertUsed(cfg.expertUsed, quant) else 0"))
    }

    @Test fun settingsShowExpertsForLco() {
        val sheet = src("java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertTrue(sheet.contains("val maxExp = MoeLoad.maxExperts(mi)"))
        assertTrue(sheet.contains("R.string.v341_les_lco_auto"))
        // the experts slider is outside the LCO / ordinary branch
        val lcoBranch = sheet.substringAfter("if (lco) {").substringBefore("} else {")
        assertFalse(lcoBranch.contains("v251_experts"))
        assertTrue(sheet.substringAfter("val maxExp = MoeLoad.maxExperts(mi)").contains("R.string.v251_experts"))
    }

    @Test fun catalogOrder() {
        val chat = RecommendedCatalog.section(RecommendedCatalog.Section.CHAT)
        val q3 = chat.indexOfFirst { it.repoId == RecommendedCatalog.MINICPM5_APEX_REPO }
        val q4 = chat.indexOfFirst { it.repoId == RecommendedCatalog.MINICPM5_REPO }
        val lco = chat.indexOfFirst { it.repoId == RecommendedCatalog.MINICPM5_LCO_REPO }
        assertTrue("$q3 $q4 $lco", q3 >= 0 && q4 > q3 && lco > q4)
        val item = chat[lco]
        assertTrue(item.name.contains("实验"))
        assertTrue(item.purpose.contains("实验") || item.purpose.contains("Experimental", true))
        for (w in listOf("快", "faster")) assertFalse(item.purpose.contains(w))
    }

    @Test fun nativeSide() {
        val eng = src("cpp/iris_engine.cpp")
        for (s in listOf("llama_set_n_expert_used(ctx_, lco_topk_)", "ggml_cpu_set_moe_willneed(moe_mid || lco_inplace)",
            "llama_set_moe_prefetch(moe_mid || lco_inplace)", "depth = std::clamp(topk, 1, 16)", "iris_lco_inplace_support",
            "lco_window_slots(lco_geo, fsize, params.n_ctx > 0 ? params.n_ctx : 4096, topk)")) assertTrue(s, eng.contains(s))
        assertTrue(src("cpp/iris_engine.h").contains("int32_t lco_topk_ = 0;"))
        val patch = root("native-patches/llama-lco-inplace.patch")
        assertTrue(patch.contains("ggml/src/ggml-cpu/ggml-cpu.c") && patch.contains("src/llama-mmap.cpp"))
        assertTrue(patch.contains("src0->nb[1]*(size_t) src0->ne[1]"))
        assertTrue(root("scripts/fetch-deps.sh").contains("native-patches/llama-les-lco.patch native-patches/llama-lco-inplace.patch\""))
        assertTrue(root(".github/workflows/native.yml").contains("grep -w iris_lco_inplace_support"))
        val host = root("scripts/les-lco-host-test.sh")
        assertTrue(host.contains("LCO_TEST_TOPK=2") && host.contains("LCO_TEST_WILLNEED=1"))
    }

    @Test fun splashAnimation() {
        for (d in listOf("values", "values-night")) {
            val t = src("res/$d/themes.xml")
            assertTrue(t.contains("@drawable/iridis_splash_anim"))
            val ms = Regex("windowSplashScreenAnimationDuration\">(\\d+)<").find(t)!!.groupValues[1].toInt()
            assertTrue(ms in 1..1000)
        }
        val avd = src("res/drawable/iridis_splash_anim.xml")
        assertTrue(avd.contains("<animated-vector"))
        Regex("android:duration=\"(\\d+)\"").findAll(avd).forEach { assertTrue(it.groupValues[1].toInt() <= 1000) }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 341)
        assertTrue(Regex("versionName = \"3\\.[34]\\.\\d+\"").containsMatchIn(g)) // 3.3.x
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.0" }
        assertTrue(r.items.any { it.res == R.string.b330_n1 })
        assertTrue(r.items.any { it.res == R.string.b330_n7 })
        assertFalse(r.items.any { it.res == R.string.b325_n10 })
        val cl = root("CHANGELOG.md")
        assertTrue(cl.contains("vc341"))
        for (t in listOf(cl.substringBefore("## 3.2.4"), r.items.joinToString { it.text }))
            for (w in listOf("未测试", "未真机")) assertFalse(w, t.contains(w))
    }
}
