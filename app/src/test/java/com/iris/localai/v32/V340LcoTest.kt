package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.GgufQuant
import com.iris.localai.engine.LesNote
import com.iris.localai.engine.MoeLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.2.5 vc340：MiniCPM5 Q3_gud LCO。GGUF 头识别（les.moe.layout）与能力矩阵、LCO 只走 CPU / 无 MTP / 不落盘、
 * 内存预检、LES 未启用原因可见、推荐列表换成官方 LCO 一项（带 SHA-256）、原生补丁与 CI 核对。
 */
class V340LcoTest {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/$p")

    /** 最小 GGUF v3：KV + 张量信息（无数据）。 */
    private fun gguf(kvs: List<Pair<String, Any>>, tensors: List<String> = emptyList()): ByteArray {
        val out = ByteArrayOutputStream()
        fun le(n: Int, f: (ByteBuffer) -> Unit) = out.write(ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).also(f).array())
        fun str(s: String) { val b = s.toByteArray(); le(8) { it.putLong(b.size.toLong()) }; out.write(b) }
        out.write("GGUF".toByteArray()); le(4) { it.putInt(3) }; le(8) { it.putLong(tensors.size.toLong()) }; le(8) { it.putLong(kvs.size.toLong()) }
        for ((k, v) in kvs) {
            str(k)
            when (v) {
                is String -> { le(4) { it.putInt(8) }; str(v) }
                is Int -> { le(4) { it.putInt(4) }; le(4) { it.putInt(v) } }
                else -> error("type")
            }
        }
        tensors.forEachIndexed { i, name ->
            str(name); le(4) { it.putInt(1) }; le(8) { it.putLong(1024) }
            le(4) { it.putInt(if (name.contains("packed")) 24 else 12) }   // I8 carrier / Q4_K
            le(8) { it.putLong(i * 1024L) }
        }
        return out.toByteArray()
    }

    private fun moe(arch: String, extra: List<Pair<String, Any>> = emptyList()) = listOf(
        "general.architecture" to arch, "$arch.block_count" to 3, "$arch.expert_count" to 160, "$arch.expert_used_count" to 16,
    ) + extra
    private val layout = """{"kind":"expert_major_packed","groups":[]}"""
    private val lcoTensors = listOf("token_embd.weight", "blk.1.moe_exps_packed.weight", "blk.1.ffn_gate_inp_pred.weight", "blk.2.moe_exps_packed.weight", "output.weight")

    private fun scan(b: ByteArray) = GgufQuant.scan(b.inputStream(), b.size.toLong() + 8192)

    @Test fun capabilityMatrix() {
        val plain = scan(gguf(moe("minicpm5_moe"), listOf("blk.1.ffn_gate_exps.weight", "blk.1.ffn_up_exps.weight")))!!
        val lco = scan(gguf(moe("minicpm5_moe", listOf("les.moe.version" to 1, "les.moe.layout" to layout, "les.moe.requires" to "[]")), lcoTensors))!!
        val q35 = scan(gguf(moe("qwen35moe")))!!
        val dense = scan(gguf(listOf("general.architecture" to "llama", "llama.block_count" to 2)))!!
        val corrupt = scan("GGUX0000".toByteArray() + ByteArray(32))
        val truncated = gguf(moe("minicpm5_moe", listOf("les.moe.layout" to layout)), lcoTensors).let { runCatching { scan(it.copyOf(it.size - 30)) }.getOrNull() }

        assertFalse(plain.lesPacked); assertEquals(0, plain.lesLayers)
        assertTrue(lco.lesPacked); assertEquals(2, lco.lesLayers); assertTrue(lco.moe)
        assertEquals(MoeLoad.LesKind.NONE, MoeLoad.lesKind(plain))
        assertEquals(MoeLoad.LesKind.LCO, MoeLoad.lesKind(lco))
        assertEquals(MoeLoad.LesKind.MANIFEST, MoeLoad.lesKind(q35))
        assertEquals(MoeLoad.LesKind.NONE, MoeLoad.lesKind(dense))
        assertNull(corrupt); assertEquals(MoeLoad.LesKind.NONE, MoeLoad.lesKind(corrupt))
        assertEquals(MoeLoad.LesKind.NONE, MoeLoad.lesKind(truncated))
        // les.moe.layout on another architecture is not LCO streaming
        assertEquals(MoeLoad.LesKind.NONE, MoeLoad.lesKind(scan(gguf(moe("deepseek2", listOf("les.moe.layout" to layout)), lcoTensors))))
        assertTrue(MoeLoad.lco(lco)); assertFalse(MoeLoad.lco(plain)); assertFalse(MoeLoad.lco(q35))
        assertTrue(MoeLoad.lesSupported(lco)); assertTrue(MoeLoad.lesSupported(q35)); assertFalse(MoeLoad.lesSupported(plain))
    }

    @Test fun byHeaderNotFileName() {
        val dir = java.nio.file.Files.createTempDirectory("v340").toFile()
        try {
            val lcoBytes = gguf(moe("minicpm5_moe", listOf("les.moe.layout" to layout)), lcoTensors)
            val renamed = File(dir, "my-model.gguf").apply { writeBytes(lcoBytes) }
            val fake = File(dir, "MiniCPM5-15B-A2_5B-Q3_gud-LCO.gguf").apply { writeBytes(gguf(moe("minicpm5_moe"))) }
            assertTrue(MoeLoad.lco(GgufQuant.of(renamed)))
            assertFalse(MoeLoad.lco(GgufQuant.of(fake)))
        } finally { dir.deleteRecursively() }
    }

    @Test fun lesSwitchRules() {
        val lco = scan(gguf(moe("minicpm5_moe", listOf("les.moe.layout" to layout)), lcoTensors))!!
        val q35 = scan(gguf(moe("qwen35moe")))!!
        val plain = scan(gguf(moe("minicpm5_moe")))!!
        // vc341 LCO: auto = stream only when the file does not fit (moeActive); the user can force either way
        assertTrue(MoeLoad.lesActive(null, lco, moeActive = true, gpu = true))
        assertFalse(MoeLoad.lesActive(null, lco, moeActive = false))
        assertTrue(MoeLoad.lesActive(true, lco, moeActive = false))
        assertFalse(MoeLoad.lesActive(false, lco, moeActive = true))
        // qwen35moe unchanged; plain MiniCPM5 never
        assertTrue(MoeLoad.lesActive(null, q35, moeActive = true))
        assertFalse(MoeLoad.lesActive(null, q35, moeActive = true, gpu = true))
        assertFalse(MoeLoad.lesActive(null, q35, moeActive = false))
        assertFalse(MoeLoad.lesActive(true, plain, moeActive = true))
    }

    @Test fun memoryNeed() {
        val gb = 1L shl 30
        // MiniCPM5 LCO-like: 6.35 GiB file, ~5.3 GiB experts in 31 layers, 160 experts top-16, 28 KiB/token
        val info = GgufQuant.Info(types = emptySet(), arch = "minicpm5_moe", expertCount = 160, expertUsed = 16,
            expsBytes = 53L * gb / 10, tensorBytes = 635L * gb / 100, kvBytesPerToken = 28L * 1024, lesPacked = true, lesLayers = 31)
        val need = MoeLoad.lcoNeed(info, 6_819_610_624L, 0, 4096)
        val resident = MoeLoad.nonExpertBytes(info, 6_819_610_624L)
        assertTrue(need > resident)
        assertTrue("need $need", need < 6_819_610_624L)          // not the file size
        val kv8k = MoeLoad.lcoNeed(info, 6_819_610_624L, 0, 8192) - need
        assertEquals(28L * 1024 * 4096, kv8k)
        assertEquals(100L, MoeLoad.lcoNeed(info, 6_819_610_624L, 100, 4096) - need)
    }

    @Test fun lesSkipVisible() {
        assertEquals("layout rejected", LesNote.skipReason(true, "skip: layout rejected"))
        assertNull(LesNote.skipReason(true, "on"))
        assertNull(LesNote.skipReason(true, "off"))
        assertNull(LesNote.skipReason(false, "skip: x"))
        assertNotNull(LesNote.skipNote(true, "skip: x"))
        val eng = src("java/com/iris/localai/engine/llama/LlamaEngine.kt")
        assertTrue(eng.contains("LesNote.skipNote(config.les && !npu, lesStatus)"))
        assertTrue(eng.contains("if (lesOn) \" · LES\""))
    }

    @Test fun lcoLoadPath() {
        val em = src("java/com/iris/localai/engine/EngineManager.kt")
        assertTrue(em.contains("val preferred = if (cpuOnly || safeMode || lco) Backend.CPU"))
        assertTrue(em.contains("GgufQuant.chainFor(if (safeMode || lco) listOf(Backend.CPU)"))
        assertTrue(em.contains("mtpDraft = if (safeMode || lco ||"))
        assertTrue(em.contains("prefixCacheDir = if (safeMode || lco ||"))
        // vc341: LCO 也用激活专家数；预检按实际 top-k
        assertTrue(em.contains("expertUsed = if (model.format == ModelFormat.GGUF) MoeLoad.expertUsed(cfg.expertUsed, quant)"))
        assertTrue(em.contains("MoeLoad.lcoNeed(info, model.sizeBytes, proj, cfg.contextLength, topK)"))
        // no new settings: the config sheet reuses the LES switch
        val sheet = src("java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertTrue(sheet.contains("val lco = MoeLoad.lco(mi)"))
        assertTrue(sheet.contains("it.copy(les = on)"))
    }

    @Test fun catalogEntry() {
        // vc341：普通版两项恢复，LCO 一项保留（名字带 LCO，标实验）
        val items = RecommendedCatalog.ITEMS.filter { it.name.startsWith("MiniCPM5") }
        assertEquals(3, items.size) // vc344 Q3 → APEX
        val it = items.single { it.repoId == RecommendedCatalog.MINICPM5_LCO_REPO }
        assertTrue(it.id.contains("Q3_gud-LCO"))
        assertEquals("openbmb/MiniCPM5-15B-A2.5B-Q3_gud-LCO-GGUF", it.repoId)
        assertEquals(RecommendedCatalog.MINICPM5_NAME, it.name) // 3.3.3 合成一张卡
        assertEquals(RecommendedCatalog.Engine.GGUF, it.engine)
        assertEquals("Q3_gud LCO", it.quant)
        assertEquals("Apache-2.0", it.licence)
        assertEquals(6_819_610_624L, it.sizeBytes)
        assertFalse(it.top)
        val k = it.kind as RecommendedCatalog.Kind.Gguf
        assertEquals("MiniCPM5-15B-A2_5B-Q3_gud-LCO.gguf", k.file)
        assertEquals(6_819_610_624L, k.size)
        assertEquals("eaf2ebe86871055a18785b2dc2ab57879db6da36bf6d01bf0a5742aef5870e17", k.sha256)
        assertNull(k.mmproj)
        assertFalse(it.purpose.contains("NPU") && !it.purpose.contains("不支持 NPU") && !it.purpose.contains("no NPU"))
        assertFalse(it.purpose.contains("30 tok"))
        assertEquals("OpenBMB/MiniCPM5-15B-A2.5B-Q3_gud-LCO-GGUF", DownloadSources.modelScopeFor(it.repoId!!)!!.id)
        // the pinned hash is checked before the file is renamed into place
        assertTrue(src("java/com/iris/localai/util/io/ParallelDownload.kt").contains("val sha = pinnedSha ?: probeSha"))
        assertTrue(src("java/com/iris/localai/data/MnnHub.kt").contains("sha256.takeIf { name == mainName }"))
        assertTrue(src("java/com/iris/localai/ui/models/ModelsScreen.kt").contains("sha256 = k.sha256"))
    }

    @Test fun nativeSide() {
        val eng = src("cpp/iris_engine.cpp")
        for (s in listOf("iris_les_lco_support", "llama_moe_experts_geometry_from_file", "mp.load_mode = LLAMA_LOAD_MODE_MMAP",
            "mp.moe_slot_bank = lco_geo.n_expert", "mp.moe_expert_predictor = lco_geo.has_predictor != 0",
            "spec_req_ = lco ? 0 : params.spec_draft", "std::min<int64_t>(64, slots / 8 * 8)")) assertTrue(s, eng.contains(s))
        val patch = root("native-patches/llama-les-lco.patch")
        for (s in listOf("LLAMA_HAS_LES_LCO", "ggml_iris_les_lco", "iris-les-lco-omni-c4ae744", "moe_exps_packed", "les.moe.layout"))
            assertTrue(s, patch.contains(s))
        val fd = root("scripts/fetch-deps.sh")
        assertTrue(fd.contains("native-patches/ggml-sched-host-overlap.patch native-patches/llama-les-lco.patch"))
        assertTrue(fd.contains("stack_state"))
        val yml = root(".github/workflows/native.yml")
        assertTrue(yml.contains("grep -w iris_les_lco_support"))
        assertTrue(root("native-patches/README.md").contains("c4ae744b9a2ce86639185d6a2bf3edac4118a534"))
        assertTrue(root("THIRD_PARTY_NOTICES.md").contains("c4ae744b9a2ce86639185d6a2bf3edac4118a534"))
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 340)
        assertTrue(Regex("versionName = \"3\\.[34]\\.\\d+\"").containsMatchIn(g)) // 3.3.x
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.0" }
        assertTrue(r.items.any { it.res == R.string.b325_n10 || it.res == R.string.b330_n1 }) // vc341 换成 n11
        assertFalse(r.items.any { it.res == R.string.b325_n1 })
        val cl = root("CHANGELOG.md")
        assertTrue(cl.contains("vc340"))
        for (t in listOf(cl.substringBefore("## 3.2.4"), r.items.joinToString { it.text }))
            for (w in listOf("未测试", "未真机")) assertFalse(w, t.contains(w))
    }
}
