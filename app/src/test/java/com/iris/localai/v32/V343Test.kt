package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.GgufSearch
import com.iris.localai.data.GgufSearch.HitKind
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.ReloadSettle
import com.iris.localai.task.TaskProgress
import com.iris.localai.ui.island.IslandLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.1 vc343：对话页灵动岛小圆点、在线列表默认过滤、重载不被面板取消 + 等内存回收。 */
class V343Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(344 <= Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt())
        assertTrue(Regex("versionName = \"(?:3\\.[34567]|4\\.0)\\.[0-9]( Beta\\d+)?\"").containsMatchIn(g))
    }

    @Test fun release() {
        val i = UpdateNotes.RELEASES.indexOfFirst { it.version == "3.3.1" }
        val r = UpdateNotes.RELEASES[i]
        assertEquals("3.3.0", UpdateNotes.RELEASES[i + 1].version)
        assertEquals(listOf(R.string.b331_n1, R.string.b331_n2, R.string.b331_n3, R.string.b331_n4, R.string.b331_n5, R.string.b331_n6, R.string.b331_n7), r.items.map { it.res })
        val all = r.items.joinToString("\n") { it.text }
        for (w in listOf("未测试", "未真机", "vc3", "GGUF", "scope", "availMem")) assertFalse(w, all.contains(w))
        val cl = root("CHANGELOG.md")
        assertTrue(cl.indexOf("## 3.3.1") < cl.indexOf("## 3.3.0"))
        val top = cl.substringAfter("## 3.3.1").substringBefore("### 3.3.1 开发记录")
        assertTrue(r.items.all { top.contains(it.text) })
    }

    @Test fun strings() {
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b331_n1", "b331_n2", "b331_n3", "v331_dl_hidden", "v331_dl_all_on", "v331_dl_show_all"))
                assertTrue("$d $k", x.contains("name=\"$k\""))
            assertTrue(d, Regex("name=\"v331_dl_hidden\">[^<]*%1\\\$d").containsMatchIn(x))
        }
    }

    @Test fun kind() {
        assertEquals(HitKind.TEXT, GgufSearch.kindOf("unsloth/Qwen3-4B-GGUF", listOf("gguf", "text-generation")))
        assertEquals(HitKind.TEXT, GgufSearch.kindOf("openbmb/MiniCPM5-15B-A2.5B-GGUF"))
        assertEquals(HitKind.TEXT, GgufSearch.kindOf("GSAI-ML/LLaDA-8B-Instruct-GGUF"))
        assertEquals(HitKind.VOICE, GgufSearch.kindOf("ggerganov/whisper.cpp"))
        assertEquals(HitKind.VOICE, GgufSearch.kindOf("OuteAI/OuteTTS-1.0-0.6B-GGUF"))
        assertEquals(HitKind.VOICE, GgufSearch.kindOf("x/some-model-GGUF", listOf("gguf", "text-to-speech")))
        assertEquals(HitKind.IMAGE, GgufSearch.kindOf("city96/FLUX.1-dev-gguf"))
        assertEquals(HitKind.IMAGE, GgufSearch.kindOf("QuantStack/Wan2.2-T2V-A14B-GGUF"))
        assertEquals(HitKind.IMAGE, GgufSearch.kindOf("x/y-GGUF", listOf("gguf", "text-to-image")))
        assertEquals(HitKind.IMAGE, GgufSearch.kindOf("x/y-GGUF", null, "flux"))
    }

    @Test fun listed() {
        val t = GgufSearch.RepoHit("a/Qwen3-4B-GGUF", GgufSearch.Site.HF)
        assertTrue(GgufSearch.listed(t, false))
        assertFalse(GgufSearch.listed(t.copy(gated = true), false))
        assertFalse(GgufSearch.listed(t.copy(kind = HitKind.VOICE), false))
        assertFalse(GgufSearch.listed(t.copy(kind = HitKind.IMAGE), false))
        assertTrue(GgufSearch.listed(t.copy(gated = true, kind = HitKind.IMAGE), true))
    }

    @Test fun parseKeepsKind() {
        val body = """[{"id":"a/OuteTTS-GGUF","tags":["gguf"],"downloads":1},{"id":"b/Qwen3-GGUF","tags":["gguf"],"pipeline_tag":"text-to-image"},{"id":"c/Qwen3-8B-GGUF","tags":["gguf"]}]"""
        val hits = GgufSearch.parseHfSearch(body)
        assertEquals(listOf(HitKind.VOICE, HitKind.IMAGE, HitKind.TEXT), hits.map { it.kind })
    }

    @Test fun settle() {
        val mb = 1024L * 1024
        assertFalse(ReloadSettle.settled(-1, 4000 * mb))
        assertFalse(ReloadSettle.settled(3000 * mb, 4000 * mb))
        assertTrue(ReloadSettle.settled(4000 * mb, 4010 * mb))
        assertTrue(ReloadSettle.settled(4000 * mb, 3900 * mb))
        assertTrue(ReloadSettle.STEP_MS * ReloadSettle.MAX_POLLS <= 3000)
    }

    @Test fun reloadScope() {
        val sheet = root("app/src/main/java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertTrue(sheet.contains("container.scope.launch { engine.reload() }"))
        assertFalse(sheet.contains("{ scope.launch { engine.reload() } }"))
        val em = root("app/src/main/java/com/iris/localai/engine/EngineManager.kt")
        val body = em.substringAfter("suspend fun reload()").substringBefore("/** Loads the last used model")
        assertTrue(body.indexOf("unload(") < body.indexOf("awaitMemorySettled()") && body.indexOf("awaitMemorySettled()") < body.indexOf("load(m"))
    }

    @Test fun islandDot() {
        val run = TaskProgress.Task("d", TaskProgress.Kind.DOWNLOAD, "下载")
        assertTrue(IslandLogic.dot(true, run))
        assertFalse(IslandLogic.dot(false, run))
        val img = TaskProgress.Task("g", TaskProgress.Kind.IMAGE_GEN, "生图", phase = TaskProgress.Phase.DONE, result = "/x.png")
        assertFalse(IslandLogic.dot(true, img))
        assertTrue(IslandLogic.GROW_FROM in 0.1f..0.9f)
        val main = root("app/src/main/java/com/iris/localai/ui/MainActivity.kt")
        assertTrue(!main.contains("ui.island.DynamicIsland(")) // 4.0.3 灵动岛已去掉
    }
}
