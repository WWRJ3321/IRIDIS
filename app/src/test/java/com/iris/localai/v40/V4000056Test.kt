package com.iris.localai.v40

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 正式版第3包（4000056，RJ 12-31）：发布前关掉设置页「重看 V4 开屏」。开屏本身照常按版本弹一次。 */
class V4000056Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()

    @Test fun replayEntryGone() {
        assertFalse(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("v4i_replay"))
        listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es").forEach { l ->
            assertFalse(l, src("app/src/main/res/$l/strings.xml").contains("name=\"v4i_replay"))
        }
        // 新手引导重看仍在；开屏仍按 notesSeen 弹
        assertTrue(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("tour253_replay"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("rememberSaveable(settings.notesSeen)"))
    }
}
