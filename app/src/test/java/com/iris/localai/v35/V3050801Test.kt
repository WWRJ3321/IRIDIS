package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.task.LoadIsland
import com.iris.localai.task.TaskProgress
import com.iris.localai.ui.components.TitleLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.8 第 1 包（3050801）：灵动岛整理——生图 / 下载进度进标题胶囊。 */
class V3050801Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050801)
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.8" }
        assertTrue(r.items.isNotEmpty() && r.items.all { it.res != 0 })
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b358_n1", "b358_done", "b358_fail")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.8\n") in 0 until ch.indexOf("## 3.5.7\n"))
    }

    private fun t(id: String, kind: TaskProgress.Kind, at: Long, phase: TaskProgress.Phase = TaskProgress.Phase.RUNNING) =
        TaskProgress.Task(id = id, kind = kind, title = id, startedAt = at, phase = phase)

    @Test fun pickOrder() {
        val gen = t("gen", TaskProgress.Kind.IMAGE_GEN, 2)
        val dl = t("dl", TaskProgress.Kind.DOWNLOAD, 1)
        val load = t(LoadIsland.ID, TaskProgress.Kind.OTHER, 3)
        // 加载优先，其次生图，再下载
        assertEquals(LoadIsland.ID, TitleLoad.pick(listOf(dl, gen, load), emptySet()))
        assertEquals("gen", TitleLoad.pick(listOf(dl, gen), emptySet()))
        // 页面自己显示的种类不进标题胶囊
        assertEquals("dl", TitleLoad.pick(listOf(dl, gen), setOf(TaskProgress.Kind.IMAGE_GEN)))
        assertNull(TitleLoad.pick(listOf(dl, gen), setOf(TaskProgress.Kind.IMAGE_GEN, TaskProgress.Kind.DOWNLOAD)))
        // 结束的、其他种类的不算
        assertNull(TitleLoad.pick(listOf(t("x", TaskProgress.Kind.VOICE, 1), t("g2", TaskProgress.Kind.IMAGE_GEN, 1, TaskProgress.Phase.DONE)), emptySet()))
        assertTrue(TitleLoad.isLoad(LoadIsland.ID))
    }

    @Test fun islandYieldsToTitlePill() {
        val m = src("ui/MainActivity.kt")
        assertTrue(m.contains("TitlePillHost.hidden = pageOwn"))
        assertTrue(m.contains("if (titlePill) addAll(com.iris.localai.ui.components.TitleLoad.SHOWN)"))
        val p = src("ui/components/TitleLoadPill.kt")
        assertTrue(p.contains("object TitlePillHost"))
        assertTrue(p.contains("TaskProgress.requestStop(id)"))
        assertTrue(p.contains("TitlePillHost.shown++") && p.contains("TitlePillHost.shown--"))
    }
}
