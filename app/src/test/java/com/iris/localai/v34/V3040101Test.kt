package com.iris.localai.v34

import com.iris.localai.data.DownloadSource
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.GgufSniff
import com.iris.localai.engine.Backend
import com.iris.localai.engine.load.MemoryGuard
import com.iris.localai.engine.load.VisionRoute
import com.iris.localai.imagegen.ImageCatalog
import com.iris.localai.imagegen.ImageDownloads
import com.iris.localai.voice.PcmBuffering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.1 第 1 包（3040101）：生图下载卡 90%、内存保护、本地 GGUF 按文件头识别、NPU 看图回退、朗读缓冲、老芯片提示。 */
class V3040101Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private fun res(dir: String) = root("app/src/main/res/$dir/strings.xml")
    private val MB = 1024L * 1024

    // ---- 1 生图下载

    @Test fun githubGetsMirrors() {
        val u = ImageCatalog.SD_LIB.url
        val c = DownloadSources.candidates(u, listOf(DownloadSource.HF_MIRROR))
        assertEquals(3, c.size)
        assertEquals(u, c[0].url)
        assertTrue(c.drop(1).all { it.url.endsWith(u) && it.source == null })
        // 非 GitHub、非 HF 的地址不变
        assertEquals(1, DownloadSources.candidates("https://example.com/a.bin", listOf(DownloadSource.HF_MIRROR)).size)
    }

    @Test fun githubFileFirst() {
        for (m in listOf(ImageCatalog.FLUX2_KLEIN, ImageCatalog.Z_IMAGE_TURBO)) {
            val o = ImageDownloads.downloadOrder(m.files)
            assertEquals(ImageCatalog.SD_LIB.path, o.first().path)
            assertEquals(m.files.toSet(), o.toSet())
            assertEquals(m.files.filter { it != ImageCatalog.SD_LIB }, o.drop(1))
        }
        assertTrue(src("imagegen/ImageGenDownloader.kt").contains("for (f in downloadOrder(model.files))"))
    }

    // ---- 2 内存保护

    @Test fun fitContext() {
        // 够用：不变
        assertEquals(8192, MemoryGuard.fitContext(4000 * MB, 4000 * MB, 8192, 100 * 1024))
        // 不够：缩短，512 的倍数，不少于 2048
        val c = MemoryGuard.fitContext(8000 * MB, 5000 * MB, 32768, 200 * 1024)
        assertTrue(c in 2048 until 32768); assertEquals(0, c % 512)
        assertEquals(2048, MemoryGuard.fitContext(20000 * MB, 1000 * MB, 32768, 100 * 1024))
        // 本来就 ≤2048 / 读不到时不动
        assertEquals(2048, MemoryGuard.fitContext(9000 * MB, 1000 * MB, 2048, 100 * 1024))
        assertEquals(16384, MemoryGuard.fitContext(9000 * MB, 0, 16384, 100 * 1024))
    }

    @Test fun lowNow() {
        assertTrue(MemoryGuard.lowNow(2000 * MB, 300 * MB, true))
        assertTrue(MemoryGuard.lowNow(400 * MB, 300 * MB, false))
        assertFalse(MemoryGuard.lowNow(1200 * MB, 300 * MB, false))
        assertTrue(MemoryGuard.lowNow(300 * MB, 0, false))
        assertFalse(MemoryGuard.lowNow(0, 0, false))
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("contextLength = ctxLoad,"))
        assertTrue(em.contains("MemoryGuard.CHECK_EVERY == 0 && lowMemoryNow()"))
    }

    // ---- 3 本地 GGUF

    @Test fun ggufSniff() {
        val b = "GGUF".toByteArray() + ByteArray(4)
        assertTrue(GgufSniff.isGguf(b, 8))
        assertFalse(GgufSniff.isGguf("GGML".toByteArray(), 4))
        assertFalse(GgufSniff.isGguf(b, 3))
        assertEquals("qwen.bin.gguf", GgufSniff.withExt("qwen.bin"))
        assertEquals("a.GGUF", GgufSniff.withExt("a.GGUF"))
        assertTrue(GgufSniff.needsSniff("Qwen3.5-9B-Q4_K_M", 100 * MB))
        assertFalse(GgufSniff.needsSniff("x.gguf", 100 * MB))
        assertFalse(GgufSniff.needsSniff("x", 1 * MB))
        assertFalse(GgufSniff.needsSniff("x.part", 100 * MB))
        assertFalse(GgufSniff.needsSniff("x.part.s0", 100 * MB))
    }

    @Test fun ggufFixName() {
        val d = kotlin.io.path.createTempDirectory("v341").toFile()
        val f = File(d, "model-renamed")
        f.outputStream().use { o -> o.write("GGUF".toByteArray()); o.write(ByteArray((GgufSniff.MIN_BYTES).toInt())) }
        val g = GgufSniff.fixName(f)
        assertEquals("model-renamed.gguf", g.name); assertTrue(g.isFile)
        val other = File(d, "notes").apply { outputStream().use { o -> o.write(ByteArray((GgufSniff.MIN_BYTES).toInt() + 4)) } }
        assertEquals(other, GgufSniff.fixName(other))
        d.deleteRecursively()
    }

    // ---- 4 NPU 看图

    @Test fun visionRoute() {
        assertTrue(VisionRoute.needCpu(true, false, true, Backend.NPU))
        assertFalse(VisionRoute.needCpu(false, false, true, Backend.NPU))
        assertFalse(VisionRoute.needCpu(true, true, true, Backend.NPU))
        assertFalse(VisionRoute.needCpu(true, false, false, Backend.NPU))
        assertFalse(VisionRoute.needCpu(true, false, true, Backend.GPU))
        assertTrue(src("engine/EngineManager.kt").contains("visionFallbackIfNeeded(history)"))
    }

    // ---- 5 朗读

    @Test fun pcmBuffering() {
        assertEquals(24000 * 4 * 2, PcmBuffering.bufferBytes(24000))
        assertFalse(PcmBuffering.shouldStart(1000, 24000))
        assertTrue(PcmBuffering.shouldStart(7200, 24000))
        val a = src("voice/Audio.kt")
        assertTrue(a.contains("PcmBuffering.bufferBytes(sampleRate)"))
        assertFalse(a.contains("sampleRate * 4 / 2"))
    }

    // ---- 6 文案 / 版本

    @Test fun strings() {
        val keys = listOf("v341_degen_retry", "b341_n0", "v341_ctx_cut", "v341_lowmem_stop", "v341_vision_cpu", "b341_n1", "b341_n6")
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = res(d)
            for (k in keys) assertTrue("$d/$k", x.contains("name=\"$k\""))
            assertTrue(d, Regex("name=\"v250_compat_needed\">[^<]*legacy").containsMatchIn(x))
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3040101)
        val r = com.iris.localai.data.UpdateNotes.RELEASES.first { it.version == "3.4.1" }
        assertEquals(7, r.items.size)
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("KV") || it.text.contains("mmproj") })
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("## 3.4.1")); assertTrue(ch.contains("3040101"))
    }

    // ---- 0 「HHHH…」乱码：缓存校验与自愈

    @Test fun degenerateGuard() {
        val g = com.iris.localai.engine.load.CacheGuard.Degenerate()
        var hit = false
        repeat(40) { if (g.feed("H")) hit = true }
        assertTrue(hit && g.bad)
        val ok = com.iris.localai.engine.load.CacheGuard.Degenerate()
        "好的，我来看看这张图片里有什么内容，首先左边是一只猫，右边是一棵树。".forEach { assertFalse(ok.feed(it.toString())) }
        assertFalse(ok.bad)
        // 空格 / 标点不算；开头一串 "-----" 也不算乱码
        val hr = com.iris.localai.engine.load.CacheGuard.Degenerate()
        hr.feed("-".repeat(40)); hr.feed("Title of the answer is here and it is long enough")
        assertFalse(hr.bad)
        // 同一段文字重复 32 次（多字 token）
        val rep = com.iris.localai.engine.load.CacheGuard.Degenerate()
        var r = false; repeat(32) { if (rep.feed("ab")) r = true }
        assertTrue(r)
        // 提前结束：不判
        val short = com.iris.localai.engine.load.CacheGuard.Degenerate()
        short.feed("HHH"); short.close(); assertFalse(short.bad); assertTrue(short.decided)
    }

    @Test fun cacheStamp() {
        val d = kotlin.io.path.createTempDirectory("v341s").toFile()
        val k1 = com.iris.localai.engine.load.CacheGuard.key(3040101, "fp/1", "SM8650")
        val dir = File(d, "kvprefix").apply { mkdirs() }
        File(dir, "old.kvc").writeText("x")
        com.iris.localai.engine.load.CacheGuard.stamp(dir, k1) // 旧版没有章 → 清空
        assertFalse(File(dir, "old.kvc").exists())
        File(dir, "a.kvc").writeText("x")
        assertFalse(com.iris.localai.engine.load.CacheGuard.stamp(dir, k1)) // 同一把键：不动
        assertTrue(File(dir, "a.kvc").exists())
        assertTrue(com.iris.localai.engine.load.CacheGuard.stamp(dir, com.iris.localai.engine.load.CacheGuard.key(3040101, "fp/2", "SM8650"))) // 系统 / 驱动更新
        assertFalse(File(dir, "a.kvc").exists())
        File(dir, "b.kvc").writeText("xyz"); File(d, "opencl").mkdirs(); File(d, "opencl/k.bin").writeText("ab")
        assertEquals(5L, com.iris.localai.engine.load.CacheGuard.clearAll(d))
        assertTrue(File(dir, com.iris.localai.engine.load.CacheGuard.STAMP).exists())
        d.deleteRecursively()
    }

    @Test fun kvTagEnv() {
        val e1 = com.iris.localai.engine.KvPrefixCache.envTag(16384, 512, "/m/mmproj.gguf", 100, false, false, "Adreno 750", "fp1")
        val base = { e: String -> com.iris.localai.engine.KvPrefixCache.tag("/m/a.gguf", 1L to 2L, 0, true, true, 0, env = e) }
        assertTrue(base(e1) != base(com.iris.localai.engine.KvPrefixCache.envTag(8192, 512, "/m/mmproj.gguf", 100, false, false, "Adreno 750", "fp1")))
        assertTrue(base(e1) != base(com.iris.localai.engine.KvPrefixCache.envTag(16384, 512, null, 0, false, false, "Adreno 750", "fp1")))
        assertTrue(base(e1) != base(com.iris.localai.engine.KvPrefixCache.envTag(16384, 512, "/m/mmproj.gguf", 100, false, false, "Adreno 750", "fp2")))
        assertTrue(base(e1) != base(com.iris.localai.engine.KvPrefixCache.envTag(16384, 512, "/m/mmproj.gguf", 100, false, true, "Adreno 750", "fp1")))
        assertEquals(base(e1), base(com.iris.localai.engine.KvPrefixCache.envTag(16384, 512, "/m/mmproj.gguf", 100, false, false, "Adreno 750", "fp1")))
        assertTrue(src("engine/llama/LlamaEngine.kt").contains("env = KvPrefixCache.envTag("))
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("CacheGuard.Degenerate()") && em.contains("CacheGuard.clearAll(appContext.cacheDir)"))
        assertTrue(src("IrisApp.kt").contains("CacheGuard.stamp("))
    }
}
