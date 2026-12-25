package com.iris.localai.v40

import com.iris.localai.imagegen.ImageDl
import com.iris.localai.ui.imagegen.ImageAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta7 第1包（4000040）：界面细节（Astra 审查报告里不大改的部分）。 */
class V4000040Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()

    @Test fun primaryAction() {
        val K = ImageAction.Kind.values().associateBy { it.name }
        assertEquals(K["STOP"], ImageAction.of(true, true, null, false))
        assertEquals(K["DOWNLOAD"], ImageAction.of(false, false, null, false))
        assertEquals(K["DOWNLOADING"], ImageAction.of(false, false, ImageDl.Downloading(1, 10, "a"), false))
        assertEquals(K["PROMPT"], ImageAction.of(false, true, null, true))
        assertEquals(K["GENERATE"], ImageAction.of(false, true, null, false))
    }

    @Test fun details() {
        val vm = src("app/src/main/java/com/iris/localai/ui/imagegen/ImageGenViewModel.kt")
        assertTrue(vm.contains("if (m.id == _ui.value.modelId) return"))
        assertTrue(vm.contains("fun reuseCheck(") && vm.contains("fun undoSelect("))
        val viewer = src("app/src/main/java/com/iris/localai/ui/imagegen/ImageHistory.kt")
        assertTrue(viewer.contains("R.string.b701_reuse") && viewer.contains("R.string.b701_more") && !viewer.contains("Modifier.width(58.dp)"))
        val tb = src("app/src/main/java/com/iris/localai/ui/toolbox/ToolboxPage.kt")
        assertTrue(tb.contains("ToolboxCatalog.ordered(g, emptyList())"))
        val intro = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt")
        assertTrue(intro.contains("R.string.v4i_h9") && !intro.contains("R.string.v4i_h7"))
        val zh = src("app/src/main/res/values/strings.xml")
        listOf("v4i_h2", "v4i_h4", "v4i_h5", "v4i_h8", "v4i_h9").forEach { k ->
            val v = Regex("<string name=\"$k\">(.*?)</string>").find(zh)!!.groupValues[1]
            assertTrue(k, v.none { it in "：，、。；" })
        }
    }
}
