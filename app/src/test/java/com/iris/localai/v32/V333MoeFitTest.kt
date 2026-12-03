package com.iris.localai.v32

import com.iris.localai.engine.Backend
import com.iris.localai.engine.GgufQuant
import com.iris.localai.engine.KvPrefixCache
import com.iris.localai.engine.MoeLoad
import com.iris.localai.engine.load.MemoryPreflight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.2.5 vc333：MiniCPM5-15B-A2.5B（9.1 GB）在 16 GB 手机上被误判「内存偏紧」→ 自动专家按需加载 → 1 tok/s。
 * KV 改按 GGUF 头真实算、整模型常驻参考总内存；真放不下（12 GB 手机）仍按需加载。
 */
class V333MoeFitTest {
    private val gb = 1L shl 30

    /** 最小 GGUF v3：只有 KV、没有张量。 */
    private fun gguf(kvs: List<Pair<String, Any>>): ByteArray {
        val out = ByteArrayOutputStream()
        fun le(n: Int, f: (ByteBuffer) -> Unit) = out.write(ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).also(f).array())
        fun str(s: String) { val b = s.toByteArray(); le(8) { it.putLong(b.size.toLong()) }; out.write(b) }
        out.write("GGUF".toByteArray()); le(4) { it.putInt(3) }; le(8) { it.putLong(0) }; le(8) { it.putLong(kvs.size.toLong()) }
        for ((k, v) in kvs) {
            str(k)
            when (v) {
                is String -> { le(4) { it.putInt(8) }; str(v) }
                is Int -> { le(4) { it.putInt(4) }; le(4) { it.putInt(v) } }
                is IntArray -> { le(4) { it.putInt(9) }; le(4) { it.putInt(5) }; le(8) { it.putLong(v.size.toLong()) }; v.forEach { x -> le(4) { it.putInt(x) } } }
                is Float -> { le(4) { it.putInt(6) }; le(4) { it.putFloat(v) } }
                else -> error("type")
            }
        }
        return out.toByteArray()
    }

    private val minicpm5 = listOf(
        "general.architecture" to "minicpm5_moe",
        "minicpm5_moe.block_count" to 28,
        "minicpm5_moe.embedding_length" to 2048,
        "minicpm5_moe.attention.head_count" to 32,
        "minicpm5_moe.attention.head_count_kv" to 2,
        "minicpm5_moe.attention.key_length" to 128,
        "minicpm5_moe.attention.value_length" to 128,
        "minicpm5_moe.rope.freq_base" to 5_000_000f,
        "minicpm5_moe.expert_count" to 160,
        "minicpm5_moe.expert_used_count" to 16,
        "minicpm5_moe.leading_dense_block_count" to 1,
    )

    @Test fun kvFromHeader() {
        val info = GgufQuant.scan(gguf(minicpm5).inputStream())!!
        assertTrue(info.moe)
        assertEquals(160, info.expertCount)
        // 28 层 × 2 KV 头 × (128 + 128) × 2 字节 = 28 KB/token（按文件大小估是 ~228 KB）
        assertEquals(28L * 2 * 256 * 2, info.kvBytesPerToken)
        // leading_dense_block_count 不能当成 block_count
        assertEquals(28L * 2 * 256 * 2, GgufQuant.scan(gguf(minicpm5.reversed().sortedBy { it.first != "general.architecture" }).inputStream())!!.kvBytesPerToken)
        // 逐层数组：求和；缺 key_length 时按 embedding / head_count
        val arr = GgufQuant.scan(gguf(listOf("general.architecture" to "x", "x.block_count" to 3, "x.embedding_length" to 1024,
            "x.attention.head_count" to 8, "x.attention.head_count_kv" to intArrayOf(2, 0, 4))).inputStream())!!
        assertEquals(6L * (128 + 128) * 2, arr.kvBytesPerToken)
        // 缺层数：未知（回退旧估算）
        assertEquals(0L, GgufQuant.scan(gguf(listOf("general.architecture" to "y", "y.attention.head_count" to 8)).inputStream())!!.kvBytesPerToken)
    }

    @Test fun residentOn16GbNotOn12Gb() {
        val q4 = 9_115_883_936L
        val q3 = 7_511_274_784L
        val kv = 28L * 2 * 256 * 2
        val need = MemoryPreflight.residentNeed(q4, 8192, kv)
        assertTrue(need < 11L * 1_000_000_000)
        // 16 GB 手机（MemTotal ≈ 15 GiB），此刻空闲只有 6 GiB：按总内存判定。vc334 起 Q4 不常驻（会被系统杀），Q3 常驻
        assertFalse(MemoryPreflight.fitsResident(need, 6 * gb, 15 * gb))
        assertTrue(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q3, 8192, kv), 6 * gb, 15 * gb))
        // 旧算法：KV 按文件大小估，同一台手机要空闲 ≥ ~9.3 GiB 才算 OK
        assertTrue(MemoryPreflight.need(q4, 8192, false) > MemoryPreflight.need(q4, 8192, false, kv) + gb)
        // 12 GB 手机（≈ 11 GiB）：Q4 / Q3 都放不下 → 仍按需加载
        assertFalse(MemoryPreflight.fitsResident(need, 5 * gb, 11 * gb))
        assertFalse(MemoryPreflight.fitsResident(MemoryPreflight.residentNeed(q3, 8192, kv), 5 * gb, 11 * gb))
        // 总内存读不到时按此刻空闲（vc334 起不放宽 25%）
        assertTrue(MemoryPreflight.fitsResident(need, 10 * gb, 0))
        assertFalse(MemoryPreflight.fitsResident(need, 9 * gb, 0))
        assertFalse(MemoryPreflight.fitsResident(0, 9 * gb, 16 * gb))
    }

    @Test fun autoOnDemandOnlyWhenItDoesNotFit() {
        val info = GgufQuant.scan(gguf(minicpm5).inputStream())!!
        assertFalse(MoeLoad.active(null, info, fits = true))
        assertTrue(MoeLoad.active(null, info, fits = false))
        // 用户指定照旧
        assertTrue(MoeLoad.active(true, info, fits = true))
        assertFalse(MoeLoad.active(false, info, fits = false))
        // 旧签名（按预检等级）不变
        assertTrue(MoeLoad.active(null, info, MemoryPreflight.Level.TIGHT))
        assertFalse(MoeLoad.active(null, info, MemoryPreflight.Level.OK))
        // 稠密模型永远不开
        assertFalse(MoeLoad.active(null, GgufQuant.Info(types = emptySet()), fits = false))
    }

    /** OpenCL MoE 内核跑 MiniCPM5 出「*」：minicpm5_moe 不走 GPU，CPU 兜底；别的架构不受影响。 */
    @Test fun minicpm5NeverOnGpu() {
        val info = GgufQuant.scan(gguf(minicpm5).inputStream())!!
        assertEquals("minicpm5_moe", info.arch)
        assertEquals(listOf(Backend.CPU), GgufQuant.chainFor(listOf(Backend.GPU, Backend.CPU), info))
        assertEquals(listOf(Backend.CPU), GgufQuant.chainFor(listOf(Backend.GPU), info))
        assertEquals(listOf(Backend.NPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.NPU, Backend.GPU, Backend.CPU), info))
        val other = GgufQuant.Info(types = emptySet(), arch = "qwen3moe")
        assertEquals(listOf(Backend.GPU, Backend.CPU), GgufQuant.chainFor(listOf(Backend.GPU, Backend.CPU), other))
        assertEquals(listOf(Backend.GPU), GgufQuant.chainFor(listOf(Backend.GPU), null))
    }

    /** 专家按需开 / 关不共用提示缓存。 */
    @Test fun prefixCacheTagHasMoeCpu() {
        val a = KvPrefixCache.tag("/m.gguf", 1L to 2L, 0, true, false, 0, 16, "333")
        assertEquals(a, KvPrefixCache.tag("/m.gguf", 1L to 2L, 0, true, false, 0, 16, "333", moeCpu = false))
        assertFalse(a == KvPrefixCache.tag("/m.gguf", 1L to 2L, 0, true, false, 0, 16, "333", moeCpu = true))
    }
}
