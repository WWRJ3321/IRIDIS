package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.load.MnnCacheGuard
import com.iris.localai.engine.load.MnnCacheGuard.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.1 第1包（4000101，issue #45）：MNN 权重缓存不完整时整份重建；卸载模型先确认。 */
class V4000101Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun tmp() = Files.createTempDirectory("mnncache").toFile()
    private fun File.put(name: String, bytes: Int) = File(this, name).writeBytes(ByteArray(bytes))

    @Test fun emptyDirIsLeftAlone() {
        val d = tmp()
        assertEquals(Verdict.EMPTY, MnnCacheGuard.check(d))
        assertFalse(MnnCacheGuard.beforeLoad(d))
        assertTrue(d.isDirectory)
    }

    @Test fun goodCacheSurvivesAndMarkerIsReset() {
        val d = tmp()
        d.put("0_0_0_0_0.static", 100); d.put("0_0_0_0_1.static", 50)
        MnnCacheGuard.afterLoad(d)
        assertEquals(Verdict.OK, MnnCacheGuard.check(d))
        // 之后才写的 sync 标记不算坏
        d.put("0_0_0_0_sync.static", 0)
        assertEquals(Verdict.OK, MnnCacheGuard.check(d))
        assertFalse(MnnCacheGuard.beforeLoad(d))
        assertTrue(File(d, "0_0_0_0_0.static").isFile)
        // 加载中：标记已删，这时闪退 → 下次整份清
        assertFalse(File(d, MnnCacheGuard.MARKER).exists())
        assertEquals(Verdict.UNFINISHED, MnnCacheGuard.check(d))
    }

    @Test fun unfinishedLoadIsWiped() {
        val d = tmp()
        d.put("0_0_0_0_0.static", 100); d.put("0_0_0_0_sync.static", 0)
        assertEquals(Verdict.UNFINISHED, MnnCacheGuard.check(d))
        assertTrue(MnnCacheGuard.beforeLoad(d))
        assertTrue(d.isDirectory)
        assertEquals(0, d.listFiles()!!.size)
    }

    @Test fun truncatedOrDeletedIsWiped() {
        val d = tmp()
        d.put("0_0_0_0_0.static", 100); d.put("0_0_0_0_1.static", 50); d.put("0_0_0_0_sync.static", 0)
        MnnCacheGuard.afterLoad(d)
        File(d, "0_0_0_0_0.static").writeBytes(ByteArray(10)) // 变短
        assertEquals(Verdict.DAMAGED, MnnCacheGuard.check(d))
        assertTrue(MnnCacheGuard.beforeLoad(d))
        assertEquals(0, d.listFiles()!!.size)

        val e = tmp()
        e.put("0_0_0_0_0.static", 100); e.put("0_0_0_0_sync.static", 0)
        MnnCacheGuard.afterLoad(e)
        File(e, "0_0_0_0_0.static").delete() // 系统清掉了权重，标记还在
        assertEquals(Verdict.DAMAGED, MnnCacheGuard.check(e))
        assertTrue(MnnCacheGuard.beforeLoad(e))
        assertEquals(0, e.listFiles()!!.size)
    }

    @Test fun badMarkerIsDamaged() {
        val d = tmp()
        d.put("a.static", 1)
        File(d, MnnCacheGuard.MARKER).writeText("garbage")
        assertEquals(Verdict.DAMAGED, MnnCacheGuard.check(d))
        assertEquals(mapOf("x" to 3L), MnnCacheGuard.parse("v1\n3\tx\n"))
    }

    @Test fun engineUsesGuard() {
        val e = src("app/src/full/java/com/iris/localai/engine/mnn/MnnEngine.kt")
        val before = e.indexOf("MnnCacheGuard.beforeLoad(cacheDir)")
        val load = e.indexOf("MnnNative.nativeLoad(")
        val after = e.indexOf("MnnCacheGuard.afterLoad(cacheDir)")
        assertTrue(before in 0 until load)
        assertTrue(after > load)
    }

    /** 4000102：从内存卸载模型不再确认（RJ 01-01：不删文件，没必要）。 */
    @Test fun unloadIsDirect() {
        val chat = src("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("onUnload = { modelMenu = false; vm.unloadModel() }"))
        assertFalse(chat.contains("confirmUnload"))
        val models = src("app/src/main/java/com/iris/localai/ui/models/ModelsScreen.kt")
        assertTrue(models.contains("onClick = { vm.unload() })"))
        assertFalse(models.contains("confirmUnload"))
        listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es").forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            assertFalse(l, s.contains("r401_unload_"))
            listOf("r401_n1", "r401_n2").forEach { k ->
                assertTrue("$l $k", Regex("name=\"$k\">[^<]+<").containsMatchIn(s))
            }
        }
    }

    @Test fun versionAndNotes() {
        val g = src("app/build.gradle.kts")
        assertTrue(g.contains("versionName = \"4.0.1\""))
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000101)
        assertEquals("4.0.1", UpdateNotes.RELEASES.first().version)
        // 4000103：第 2 条换成智能体网页试运行（新功能）
        assertEquals(1, UpdateNotes.RELEASES.first().of(UpdateNotes.Tag.FIX).size)
        assertEquals(1, UpdateNotes.RELEASES.first().of(UpdateNotes.Tag.FEATURE).size)
        assertTrue(UpdateNotes.shouldShow(true, true, "4.0.0-full", "4.0.1-full"))
    }
}
