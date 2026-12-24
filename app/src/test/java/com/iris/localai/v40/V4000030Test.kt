package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta5 第 5 包（4000030）：撤下实验性引擎 ARKE Spark；模型设置不再折叠、识图单独一组保留。 */
class V4000030Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()

    @Test fun versionAndNotes() {
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000030)
        val items = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta5" }.items // Beta6 起不再是首位
        assertFalse(items.any { it.text.contains("实验性引擎") })
        assertTrue(items.any { it.text.contains("不再折叠") })
    }

    @Test fun engineRemoved() {
        assertFalse(File(root, "app/src/main/cpp/arke").exists())
        assertFalse(File(root, "app/src/main/java/com/iris/localai/engine/arke").exists())
        assertFalse(src("app/src/main/java/com/iris/localai/engine/EngineManager.kt").contains("Arke"))
        assertFalse(src("app/src/full/java/com/iris/localai/engine/EngineFactory.kt").contains("Arke"))
        assertFalse(src("app/src/lite/java/com/iris/localai/engine/EngineFactory.kt").contains("Arke"))
        assertFalse(src("app/src/main/java/com/iris/localai/data/Models.kt").contains("arkeEngine"))
        assertFalse(src("app/src/main/res/values/strings.xml").contains("b503_arke"))
    }

    @Test fun modelSheetNotFolded() {
        val sheet = src("app/src/main/java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertFalse(sheet.contains("SectionFold(\"model-adv-"))
        assertTrue(sheet.contains("b502_vision"))
    }
}
