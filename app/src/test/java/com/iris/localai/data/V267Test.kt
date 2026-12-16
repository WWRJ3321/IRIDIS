package com.iris.localai.data

import com.iris.localai.agent.core.AgentPrompt
import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.data.AppSettings
import com.iris.localai.data.DownloadSource.*
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.ModelDirs
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.ThinkLevel
import com.iris.localai.ui.agent.ImageGenLive
import com.iris.localai.ui.chat.PerfTone
import com.iris.localai.ui.chat.ThinkFold
import com.iris.localai.util.io.ProgressThrottle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** 2.6.7: 下载卡顿/测速收敛、模型位置误判、生图混色、思考自动收起、先问清楚、过热暂停。 */
class V267Test {
    private fun file(p: String) = listOf("app/$p", p).map { File(it) }.first { it.exists() }
    private fun src(p: String) = file(p).readText()
    private fun root(p: String) = listOf(p, "../$p").map { File(it) }.first { it.exists() }


    // ---- 1 下载卡顿
    @Test fun throttleAtMostEvery200ms() {
        var now = 1000L
        val t = ProgressThrottle(now = { now })
        assertTrue(t.ready())
        now += 50; assertFalse(t.ready())
        now += 149; assertFalse(t.ready())
        now += 1; assertTrue(t.ready())
        assertFalse(t.ready())
        assertEquals(200L, ProgressThrottle.MIN_MS)
    }


    // ---- 2 测速收敛
    private val url = "https://huggingface.co/lmstudio-community/Qwen3-4B-GGUF/resolve/main/"

    @Test fun probeOncePerSourceAndRepoSharedInFlight() = runBlocking<Unit> {
        DownloadSources.clearProbes()
        val calls = AtomicInteger()
        val probe: (String) -> Long? = { u -> calls.incrementAndGet(); Thread.sleep(50); if ("huggingface.co" in u) null else if ("hf-mirror" in u) 300L else 100L }
        val order = listOf(MODELSCOPE, HF_MIRROR, HUGGING_FACE)
        // 5 files of one repo start together (like shards / mmproj)
        val r = (1..5).map { i -> async { DownloadSources.probeOrder(DownloadSources.candidates(url + "f$i.gguf", order), probe) } }.awaitAll()
        assertEquals(3, calls.get())
        assertEquals(3, DownloadSources.probesSent)
        r.forEach { assertEquals(listOf(MODELSCOPE, HF_MIRROR, HUGGING_FACE), it.map { c -> c.source }) }
        // later files: reachable ones reused, the unreachable one not re-probed within 10 min either
        DownloadSources.probeOrder(DownloadSources.candidates(url + "g.gguf", order), probe)
        assertEquals(3, calls.get())
        assertTrue(DownloadSources.lastSpeed!!.contains("100 ms"))
        assertTrue(DownloadSources.lastSpeed!!.contains("×"))
    }

    @Test fun failedProbeRetriedAfterTtlSuccessKeptForRun() = runBlocking<Unit> {
        DownloadSources.clearProbes()
        val c = DownloadSources.candidates(url + "x.gguf", listOf(HF_MIRROR)).single()
        var n = 0
        assertNull(DownloadSources.latency(c, { n++; null }, now = 0L))
        assertNull(DownloadSources.latency(c, { n++; null }, now = DownloadSources.FAIL_TTL - 1))
        assertEquals(1, n)
        assertEquals(200L, DownloadSources.latency(c, { n++; 200L }, now = DownloadSources.FAIL_TTL + 1))
        assertEquals(200L, DownloadSources.latency(c, { n++; 999L }, now = 100L * DownloadSources.FAIL_TTL))
        assertEquals(2, n)
    }

    @Test fun listingLatencyRememberedNoSecondProbe() = runBlocking<Unit> {
        DownloadSources.clearProbes()
        val repo = "lmstudio-community/Qwen3-4B-GGUF"
        DownloadSources.remember(MODELSCOPE, repo, 120L)
        DownloadSources.remember(HF_MIRROR, repo, 400L)
        DownloadSources.remember(HUGGING_FACE, repo, null)
        val r = DownloadSources.probeOrder(DownloadSources.candidates(url + "y.gguf", listOf(MODELSCOPE, HF_MIRROR, HUGGING_FACE))) { fail("no probe"); null }
        assertEquals(MODELSCOPE, r.first().source)
        assertEquals(0, DownloadSources.probesSent)
        val line = DownloadSources.speedLine(listOf(MODELSCOPE, HUGGING_FACE), mapOf(MODELSCOPE to 120L, HUGGING_FACE to null))
        assertTrue(line.endsWith("120 ms · HuggingFace ×"))
        assertEquals("测速", DownloadSources.SPEED); assertEquals("下载", DownloadSources.GET)
    }

    // ---- 3 模型位置误判
    @Test fun followsRequestedLocationNotTransientFallback() {
        val dl = File("/storage/emulated/0/Download")
        // workspace fell back to private at startup, but the setting is 下载 → still Download/IRIDIS
        assertTrue(ModelDirs.followsStorage(File("/data/user/0/com.iris.localai/files/iridis"), dl, requestedShared = true))
        assertFalse(ModelDirs.followsStorage(File("/data/user/0/com.iris.localai/files/iridis"), dl, requestedShared = false))
        assertFalse(ModelDirs.followsStorage(null, null, requestedShared = true))
        assertTrue(ModelDirs.followsStorage(File("/sdcard/Download/IRIDIS/"), dl))
        assertTrue(ModelDirs.followsStorage(File("/storage/self/primary/Download/IRIDIS"), dl))
    }

    @Test fun pathAliases() {
        assertTrue(ModelDirs.samePath(File("/sdcard/Download/IRIDIS/models"), File("/storage/emulated/0/Download/IRIDIS/models/")))
        assertTrue(ModelDirs.samePath(File("/storage/emulated/0/Download/./IRIDIS"), File("/mnt/user/0/primary/Download/IRIDIS")))
        assertFalse(ModelDirs.samePath(File("/sdcardx/Download"), File("/storage/emulated/0/Download")))
        assertTrue(ModelDirs.isShared(File("/sdcard/Download/IRIDIS/models"), File("/storage/emulated/0/Download")))
        assertFalse(ModelDirs.isShared(File("/storage/emulated/0/Android/data/x/files/models"), File("/storage/emulated/0/Download")))
    }

    @Test fun resolveUsesSharedWithoutAllFilesWhenRequested() {
        val tmp = kotlin.io.path.createTempDirectory("v267").toFile()
        val dl = File(tmp, "Download"); val priv = File(tmp, "priv")
        val loc = ModelDirs.resolve(false, "mounted", dl, priv, usable = { true },
            followStorage = ModelDirs.followsStorage(File(tmp, "files/iridis"), dl, requestedShared = true))
        assertTrue(loc.shared); assertEquals(File(File(dl, "IRIDIS"), "models"), loc.dir)
        tmp.deleteRecursively()
    }

    @Test fun probeUsesFreshFileName() {
        val tmp = kotlin.io.path.createTempDirectory("v267p").toFile()
        File(tmp, ".iris-probe").apply { writeText("x"); setReadOnly() } // left by an older install
        assertTrue(com.iris.localai.agent.workspace.WorkspaceResolver.probe(tmp))
        assertEquals(listOf(".iris-probe"), tmp.list()!!.toList())
        tmp.deleteRecursively()
    }




    // ---- 7 过热暂停 + 少算：3.7.0（RJ 12-16）整套删除（CoolDown、coolPauseC / coolStopNow、cool267_* 文案），测试随之去掉；
    // 发热只留 限速温度 / 终止温度 两根滑块（V3070001Test.thermalSliders）。

    @Test fun perfTone() {
        // 3.7.0：按限速温度标色，差 2°C 内橙（原「少算」区间）
        assertEquals(0, PerfTone.of(40f, 45)); assertEquals(1, PerfTone.of(43.5f, 45)); assertEquals(2, PerfTone.of(45f, 45))
        assertEquals(2, PerfTone.of(42f, 0)); assertEquals(0, PerfTone.of(Float.NaN, 45))
    }


    @Test fun stringsInSevenLanguages() {
        val keys = listOf("dl267_speed", "s267_fold", "s267_fold_sub", "s267_ask", "s267_ask_sub") // 3.7.0：cool267_* 随「过热暂停」删除
        listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es").forEach { d ->
            val x = src("src/main/res/$d/strings.xml")
            keys.forEach { k -> assertTrue("$d $k", x.contains("name=\"$k\"")) }
        }
    }
}
