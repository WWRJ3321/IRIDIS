package com.iris.localai.v32

import com.iris.localai.engine.load.MemoryPreflight
import com.iris.localai.util.diagnostics.PerfSampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.2.5 vc334：MiniCPM5 Q4 在 16 GB 手机上 CPU 常驻约 10 GB 匿名内存，生成中被系统杀；
 * 浮窗内存只读 VmRSS，权重被换出后只显示几百 MB。
 */
class V334MemTest {
    private val gb = 1L shl 30
    private val kv = 28L * 2 * 256 * 2 // MiniCPM5：28 KB/token
    private val q4 = 9_115_883_936L
    private val q3 = 7_511_274_784L

    @Test fun q4NotResidentOn16GbQ3Is() {
        assertEquals(60, MemoryPreflight.RESIDENT_TOTAL_PCT)
        // 16 GB 手机 MemTotal 约 14.9–15.5 GiB
        for (total in listOf(14.9, 15.0, 15.5)) {
            val t = (total * gb).toLong()
            assertFalse(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q4, 8192, kv), 12 * gb, t))
            assertTrue(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q3, 8192, kv), 2 * gb, t))
            // Q3 + 32k 上下文仍常驻
            assertTrue(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q3, 32768, kv), 2 * gb, t))
        }
        // 此刻空闲很多也不再放行 Q4（原先 avail × 1.25 会放行）
        assertFalse(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q4, 8192, kv), 9 * gb, 15 * gb))
        // 24 GB 手机：Q4 常驻
        assertTrue(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q4, 8192, kv), 2 * gb, (22.5 * gb).toLong()))
        // 总内存读不到：按此刻空闲，不放宽
        assertFalse(MemoryPreflight.fitsResident(10 * gb, 9 * gb, 0))
        assertTrue(MemoryPreflight.fitsResident(9 * gb, 9 * gb, 0))
        assertFalse(MemoryPreflight.fitsResident(1, 0, 0))
    }

    @Test fun footprintCountsSwap() {
        val st = "Name:\tcom.iris.localai\nVmRSS:\t  242688 kB\nRssAnon:\t  180000 kB\nRssFile:\t   60000 kB\nRssShmem:\t 2688 kB\nVmSwap:\t 9437184 kB\n"
        assertEquals((242_688L + 9_437_184L) * 1024, PerfSampler.parseFootprint(st))
        assertEquals(242_688L * 1024, PerfSampler.parseVmRss(st))
        assertEquals(180_000L * 1024, PerfSampler.parseStatusBytes(st, "RssAnon:"))
        assertEquals(60_000L * 1024, PerfSampler.parseStatusBytes(st, "RssFile:"))
        // 没有 VmSwap 行（无 swap 的内核）：等于 VmRSS
        assertEquals(1024L * 1024, PerfSampler.parseFootprint("VmRSS:\t 1024 kB\n"))
        assertNull(PerfSampler.parseFootprint("Name: x\nVmSwap: 5 kB\n"))
        assertNull(PerfSampler.parseStatusBytes(st, "VmPTE:"))
    }

    @Test fun samplerUsesFootprint() {
        val st = "VmRSS:\t 1000 kB\nRssAnon:\t 600 kB\nRssFile:\t 400 kB\nVmSwap:\t 3000 kB\n"
        val s = PerfSampler(cores = 8, cpuTimeMs = { 0L }, readText = { p -> if (p == "/proc/self/status") st else null })
        val r = s.sample(nowMs = 1_000)
        assertEquals(4000L * 1024, r.rssBytes)
        assertEquals(600L * 1024, r.anonBytes)
        assertEquals(400L * 1024, r.fileBytes)
        assertEquals(3000L * 1024, r.swapBytes)
        assertNull(r.gpuPercent)
    }
}
