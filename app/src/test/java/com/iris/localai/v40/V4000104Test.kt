package com.iris.localai.v40

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.1 第4包（4000104）：小游戏改名小应用，手柄图标换四格（RJ 01-01：计算器也给了个游戏按钮）。 */
class V4000104Test {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/build.gradle.kts").isFile }
    private fun src(p: String) = File(root, p).readText()

    @Test fun renamedInEveryLanguage() {
        val want = mapOf("values" to "小应用", "values-zh-rTW" to "小應用", "values-en" to "Mini apps", "values-ja" to "ミニアプリ", "values-de" to "Mini-Apps", "values-es" to "Miniapps")
        want.forEach { (l, name) ->
            val s = src("app/src/main/res/$l/strings.xml")
            assertTrue(l, Regex("name=\"b404_mg\">$name<").containsMatchIn(s))
            val save = Regex("name=\"b704_game\">([^<]*)<").find(s)!!.groupValues[1].lowercase()
            listOf("游戏", "遊戲", "game", "ゲーム", "spiel", "juego").forEach { old -> assertFalse("$l $save", save.contains(old)) }
            assertTrue(l, Regex("name=\"r401_n3\">[^<]+<").containsMatchIn(s))
        }
    }

    @Test fun appsIconOnSaveButtons() {
        listOf("app/src/main/java/com/iris/localai/ui/chat/ChatFilesSheet.kt", "app/src/main/java/com/iris/localai/ui/markdown/RichViews.kt", "app/src/main/java/com/iris/localai/ui/v4/Workshop.kt").forEach {
            val s = src(it)
            assertTrue(it, s.contains("IrisIcons.Apps"))
            assertFalse(it, s.contains("IrisIcons.Game"))
        }
        assertTrue(src("app/src/main/java/com/iris/localai/ui/icons/IrisIcons.kt").contains("val Apps: ImageVector"))
    }
}
