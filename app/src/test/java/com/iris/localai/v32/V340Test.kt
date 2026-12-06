package com.iris.localai.v32

import android.app.ApplicationExitInfo
import com.iris.localai.R
import com.iris.localai.data.ModelBookmarks
import com.iris.localai.data.ModelLinks
import com.iris.localai.data.UpdateNotes
import com.iris.localai.util.diagnostics.CrashGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.2：前台服务先进前台再停、连续被杀不反复弹窗、收藏 / 下载过、直接使用原文件。 */
class V340Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun src(p: String) = file("app/src/main/java/com/iris/localai/$p").readText()

    @Test fun servicesWatchAfterForeground() {
        for (p in listOf("service/ImageGenJobService.kt", "service/GenerationService.kt")) {
            val s = src(p)
            val onCreate = s.substringAfter("override fun onCreate()").substringBefore("override fun onStartCommand")
            assertFalse(p, onCreate.contains(".collect"))
            val start = s.substringAfter("override fun onStartCommand")
            assertTrue(p, start.indexOf("startForeground(") in 0 until start.indexOf(".collect"))
        }
        val d = src("service/DownloadNotifier.kt").substringAfter("class DownloadService")
        val cmd = d.substringAfter("override fun onStartCommand").substringBefore("override fun onTimeout")
        assertTrue(cmd.indexOf("startForeground(") in 0 until cmd.indexOf("stopNow()"))
        assertTrue(d.contains("if (!foreground) { stopPending = true; return }"))
    }

    @Test fun killStreak() {
        val vis = CrashGate.IMPORTANCE_VISIBLE
        fun e(r: Int, imp: Int = 100) = CrashGate.Exit(r, imp)
        assertEquals(0, CrashGate.killStreak(emptyList()))
        assertEquals(2, CrashGate.killStreak(listOf(e(ApplicationExitInfo.REASON_SIGNALED), e(ApplicationExitInfo.REASON_LOW_MEMORY), e(ApplicationExitInfo.REASON_USER_REQUESTED), e(ApplicationExitInfo.REASON_SIGNALED))))
        assertEquals(1, CrashGate.killStreak(listOf(e(ApplicationExitInfo.REASON_SIGNALED, vis), e(ApplicationExitInfo.REASON_SIGNALED, 400))))
        assertEquals(0, CrashGate.killStreak(listOf(e(ApplicationExitInfo.REASON_CRASH_NATIVE), e(ApplicationExitInfo.REASON_SIGNALED))))
        assertEquals(CrashGate.Verdict.SHOW, CrashGate.foldRepeat(CrashGate.Verdict.SHOW, 1))
        assertEquals(CrashGate.Verdict.LOG, CrashGate.foldRepeat(CrashGate.Verdict.SHOW, 2))
        assertEquals(CrashGate.Verdict.IGNORE, CrashGate.foldRepeat(CrashGate.Verdict.IGNORE, 3))
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("CrashReporter.killStreak(appContext) >= 2") && em.contains("SKIP_REPEATED_KILLS"))
    }

    @Test fun bookmarks() {
        val a = ModelBookmarks.Entry("org/a", "HF", false, 1)
        val b = ModelBookmarks.Entry("org/b", "MS", true, 2)
        val list = ModelBookmarks.toggle(ModelBookmarks.toggle(emptyList(), a), b)
        assertEquals(listOf("org/b", "org/a"), list.map { it.repoId })
        assertEquals(list, ModelBookmarks.decode(ModelBookmarks.encode(list)))
        assertEquals(listOf("org/b"), ModelBookmarks.toggle(list, a.copy(at = 9)).map { it.repoId })
        assertTrue(ModelBookmarks.has(list, "org/a")); assertFalse(ModelBookmarks.has(list, null))
        assertEquals(emptyList<ModelBookmarks.Entry>(), ModelBookmarks.toggle(emptyList(), ModelBookmarks.Entry("noslash")))
        var h = emptyList<ModelBookmarks.Entry>()
        repeat(40) { h = ModelBookmarks.addHistory(h, ModelBookmarks.Entry("o/m$it")) }
        h = ModelBookmarks.addHistory(h, ModelBookmarks.Entry("o/m20"))
        assertEquals(ModelBookmarks.HISTORY_MAX, h.size)
        assertEquals("o/m20", h.first().repoId)
        assertEquals(1, h.count { it.repoId == "o/m20" })
        assertEquals(listOf("x/y"), ModelBookmarks.decode("x/y\tXX\t1\tbad\n\nbad\nx/y").map { it.repoId })
        assertEquals("HF", ModelBookmarks.decode("x/y\tXX").first().site)
    }

    @Test fun links() {
        assertEquals("/storage/emulated/0/Download/a.gguf", ModelLinks.pathFromDocId(ModelLinks.EXTERNAL_AUTHORITY, "primary:Download/a.gguf"))
        assertNull(ModelLinks.pathFromDocId(ModelLinks.EXTERNAL_AUTHORITY, "1234-ABCD:a.gguf"))
        assertNull(ModelLinks.pathFromDocId(ModelLinks.EXTERNAL_AUTHORITY, "primary:../x.gguf"))
        assertEquals("/storage/emulated/0/Download/b.gguf", ModelLinks.pathFromDocId(ModelLinks.DOWNLOADS_AUTHORITY, "raw:/storage/emulated/0/Download/b.gguf"))
        assertNull(ModelLinks.pathFromDocId(ModelLinks.DOWNLOADS_AUTHORITY, "msf:42"))
        assertNull(ModelLinks.pathFromDocId("com.other", "primary:a.gguf"))
        val tmp = kotlin.io.path.createTempDirectory("v340").toFile()
        try {
            val models = File(tmp, "models").apply { mkdirs() }
            val outside = File(tmp, "Download").apply { mkdirs() }
            val g = File(outside, "m.gguf").apply { writeBytes("GGUF0000".toByteArray()) }
            assertTrue(ModelLinks.canLink(g, listOf(models)))
            assertFalse(ModelLinks.canLink(File(models, "x.gguf").apply { writeBytes("GGUF".toByteArray()) }, listOf(models)))
            assertFalse(ModelLinks.canLink(File(outside, "mmproj-m.gguf").apply { writeBytes("GGUF".toByteArray()) }, listOf(models)))
            assertFalse(ModelLinks.canLink(File(outside, "m-00002-of-00003.gguf").apply { writeBytes("GGUF".toByteArray()) }, listOf(models)))
            assertFalse(ModelLinks.canLink(File(outside, "m.mnn").apply { writeBytes("x".toByteArray()) }, listOf(models)))
            assertFalse(ModelLinks.canLink(File(outside, "empty.gguf").apply { writeBytes(ByteArray(0)) }, listOf(models)))
        } finally { tmp.deleteRecursively() }
        assertEquals(listOf("/a/b.gguf", "/c.gguf"), ModelLinks.decode(ModelLinks.encode(listOf("/a/b.gguf", "rel", "/c.gguf", "/a/b.gguf"))))
        assertTrue(ModelLinks.isGgufHeader("GGUF".toByteArray())); assertFalse(ModelLinks.isGgufHeader("GGU".toByteArray()))
        val repo = src("data/ModelRepository.kt")
        // 直接使用的文件只从列表移除
        assertTrue(repo.substringAfter("suspend fun delete(").substringBefore("val f = File(model.path)").contains("saveLinks(linkedPaths() - model.path)"))
    }

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.2" }
        assertEquals("3.3.1", UpdateNotes.RELEASES[UpdateNotes.RELEASES.indexOf(r) + 1].version)
        assertEquals(listOf(R.string.b340_n1, R.string.b340_n2, R.string.b340_n3, R.string.b340_n4, R.string.b340_n5), r.items.map { it.res })
        val all = r.items.joinToString("\n") { it.text }
        for (w in listOf("未测试", "未真机", "Foreground", "GGUF", "SharedPreferences")) assertFalse(w, all.contains(w))
        val cl = file("CHANGELOG.md").readText()
        assertTrue(cl.indexOf("## 3.3.2") in 0 until cl.indexOf("## 3.3.1"))
        val top = cl.substringAfter("## 3.3.2").substringBefore("### 3.3.2 开发记录")
        assertTrue(r.items.all { top.contains(it.text) })
        val g = file("app/build.gradle.kts").readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3030201)
    }

    @Test fun strings() {
        val keys = listOf("v340_dl_tab_fav", "v340_fav_empty", "v340_link_body", "v340_link_remove_msg", "engine_b340_kills", "b340_n5")
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = file("app/src/main/res/$d/strings.xml").readText()
            for (k in keys) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }
}
