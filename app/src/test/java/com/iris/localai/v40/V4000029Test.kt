package com.iris.localai.v40

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.arke.ArkePrompt
import com.iris.localai.engine.arke.ArkeSupport
import com.iris.localai.engine.arke.ArkeTokenizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta5 第 4 包（4000029）：实验性引擎 ARKE Spark 接入；模型设置不再折叠。 */
class V4000029Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    /** stand-in tokenizer: one id per character (offset so they never hit special ids). */
    private val tok: (String) -> IntArray = { s -> s.map { it.code + 1000 }.toIntArray() }
    private fun t(s: String) = tok(s).toList()

    @Test fun versionAndNotes() {
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000029)
        assertTrue(UpdateNotes.RELEASES.first().items.any { it.text.contains("实验性引擎") })
        assertFalse(AppSettings().arkeEngine)   // off by default
    }

    @Test fun templateSingleTurn() {
        val ids = ArkePrompt.build(tok, listOf(PromptMessage("user", "hi")), thinking = false, effortLevel = 0).toList()
        val want = listOf(0, 130972) + t("\nyou are a helpful assistant.") + listOf(1, 0, 130973) + t("hi") + listOf(1, 0, 130976, 4)
        assertEquals(want, ids)
    }

    @Test fun templateThinkingSystemAndHistory() {
        val h = listOf(
            PromptMessage("system", "中文"), PromptMessage("user", "a"),
            PromptMessage("assistant", "<think>xx</think>\n\nB"), PromptMessage("user", "c"),
        )
        val ids = ArkePrompt.build(tok, h, thinking = true, effortLevel = 1).toList()
        val sys = ArkePrompt.systemText(h, true, 1)
        assertTrue(sys.endsWith("`thinking_effort=low`.\n\n中文"))
        val want = listOf(0, 130972) + t(sys) + listOf(1) +
            listOf(0, 130973) + t("a") + listOf(1) +
            listOf(0, 130976, 4) + t("B") + listOf(1) +
            listOf(0, 130973) + t("c") + listOf(1) + listOf(0, 130976, 3)
        assertEquals(want, ids)
        assertEquals("high", ArkePrompt.effort(0)); assertEquals("high", ArkePrompt.effort(2)); assertEquals("low", ArkePrompt.effort(1))
    }

    @Test fun fitDropsOldestTurns() {
        val h = listOf(PromptMessage("system", "s")) + (1..6).flatMap { listOf(PromptMessage("user", "u$it"), PromptMessage("assistant", "a$it")) } + PromptMessage("user", "last")
        val (kept, dropped) = ArkePrompt.fit(h) { it.size <= 4 }!!
        assertEquals("s", kept.first().content); assertEquals("last", kept.last().content); assertEquals(10, dropped)
        assertEquals("user", kept[1].role)
        assertNull(ArkePrompt.fit(h) { false })
    }

    @Test fun commonPrefix() {
        val kv = intArrayOf(1, 2, 3, 4, 9, 9); 
        assertEquals(4, ArkePrompt.common(kv, 4, intArrayOf(1, 2, 3, 4, 5)))
        assertEquals(2, ArkePrompt.common(kv, 6, intArrayOf(1, 2, 7)))
        assertEquals(0, ArkePrompt.common(kv, 0, intArrayOf(1)))
    }

    @Test fun stopTokensAndUtf8() {
        assertTrue(ArkeTokenizer.stop(1)); assertTrue(ArkeTokenizer.stop(130973)); assertTrue(ArkeTokenizer.stop(0))
        assertFalse(ArkeTokenizer.stop(3)); assertFalse(ArkeTokenizer.stop(4)); assertFalse(ArkeTokenizer.stop(130977)); assertFalse(ArkeTokenizer.stop(5000))
        val zh = "中".toByteArray()   // 3 bytes
        assertEquals(0, ArkeTokenizer.completeLength(zh.copyOf(2)))
        assertEquals(3, ArkeTokenizer.completeLength(zh))
        assertEquals(1, ArkeTokenizer.completeLength(byteArrayOf('a'.code.toByte(), zh[0])))
        assertArrayEquals(byteArrayOf(), ByteArray(0))
    }

    @Test fun supportRules() {
        val ok = ArkeTokenizer.Companion.Header("spark2_5", 28, 2048, 131072)
        assertTrue(ArkeSupport.headerOk(ok))
        assertFalse(ArkeSupport.headerOk(ok.copy(blocks = 36)))      // Spark X2.6 4B
        assertFalse(ArkeSupport.headerOk(ok.copy(arch = "qwen3")))
        assertFalse(ArkeSupport.headerOk(null))
        assertEquals(4096, ArkeSupport.capacity(0)); assertEquals(8192, ArkeSupport.capacity(32768)); assertEquals(512, ArkeSupport.capacity(100))
        assertEquals(4, ArkeSupport.threads(0)); assertEquals(8, ArkeSupport.threads(12)); assertEquals(2, ArkeSupport.threads(2))
    }

    @Test fun wiredInAndNotFolded() {
        val em = src("app/src/main/java/com/iris/localai/engine/EngineManager.kt")
        assertTrue(em.contains("ArkeEngine.ENGINE_ARKE") && em.contains("b503_arke_fallback"))
        assertTrue(src("app/src/full/java/com/iris/localai/engine/EngineFactory.kt").contains("ArkeEngine(context)"))
        assertTrue(src("app/src/lite/java/com/iris/localai/engine/EngineFactory.kt").contains("ArkeEngine(context)"))
        val sheet = src("app/src/main/java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertFalse(sheet.contains("SectionFold(\"model-adv-"))
        assertTrue(sheet.contains("b502_vision"))
        val map = src("app/src/main/cpp/arke/exports.map")
        assertTrue(map.contains("Java_com_iris_localai_engine_arke_ArkeNative_*") && map.contains("local: *"))
    }
}
