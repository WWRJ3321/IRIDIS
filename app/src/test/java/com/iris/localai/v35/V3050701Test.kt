package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.GlitchInput
import com.iris.localai.ui.chat.MenuCapsule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.7 第 1 包（3050701）：故障输入卡住修复 + 下拉式侧边栏（右滑历史、下滑工具）。 */
class V3050701Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050701)
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.7" }
        assertEquals(2, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b357_n1", "b357_n2")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.7\n") in 0 until ch.indexOf("## 3.5.6\n"))
    }

    @Test fun glitchProgressClamps() {
        assertEquals(0f, GlitchInput.progress(1000, 2000), 0f) // 时钟回拨
        assertEquals(0.5f, GlitchInput.progress(1000 + GlitchInput.DURATION_MS / 2, 1000), 0.01f)
        assertEquals(1f, GlitchInput.progress(1000 + GlitchInput.DURATION_MS * 3, 1000), 0f)
    }

    @Test fun glitchLoopNeverStalls() {
        val s = src("ui/chat/ComposerGlitch.kt")
        assertFalse("帧循环不能再按 active() 当 key", s.contains("LaunchedEffect(g.active())"))
        assertTrue(s.contains("LaunchedEffect(Unit)") && s.contains("snapshotFlow"))
        assertTrue(s.contains("fun live()"))
        // 藏字和叠层都只认没过期的段
        assertTrue(s.contains("val live = g.live()"))
        assertTrue(s.indexOf("val live = g.live()") != s.lastIndexOf("val live = g.live()"))
        // 3.6.2：只最新一段画光标 / 细线
        assertTrue(s.contains("if (burst !== newest || p >= 1f) continue"))
        // 自己改字时收掉
        assertTrue(src("ui/chat/Composer.kt").contains("if (glitch.active()) glitch.reset()"))
    }

    @Test fun pullDownHasToolsThenActions() {
        val all = MenuCapsule.all(hasCurrent = true, incognito = false, busy = false)
        assertEquals(
            listOf(MenuCapsule.Kind.IMAGE_GEN, MenuCapsule.Kind.TOOLBOX, MenuCapsule.Kind.FILES, MenuCapsule.Kind.SETTINGS,
                MenuCapsule.Kind.INCOGNITO, MenuCapsule.Kind.EXPORT, MenuCapsule.Kind.CHAT_FILES, MenuCapsule.Kind.RENAME, MenuCapsule.Kind.DELETE), // 3.7.0 加「本对话的文件」
            all.map { it.kind },
        )
        assertTrue(all.take(4).all { it.enabled && it.kind.isTool })
        // 空对话时工具照常可用，对话操作置灰
        val empty = MenuCapsule.all(hasCurrent = false, incognito = false, busy = false)
        assertTrue(empty.take(4).all { it.enabled })
        assertFalse(empty[5].enabled)
        // 分隔只在工具段和对话段之间
        assertEquals(listOf(4), all.indices.filter { MenuCapsule.dividerBefore(all, it) })
        // entries()：3.5.5 的四个 + 3.7.0「本对话的文件」
        assertEquals(5, MenuCapsule.entries(true, false, false).size)
    }

    @Test fun pullRightOpensHistory() {
        val slop = 8f
        assertTrue(MenuCapsule.opensHistory(20f, 3f, slop))
        assertFalse(MenuCapsule.opensHistory(-20f, 3f, slop)) // 往左不算
        assertFalse(MenuCapsule.opensHistory(10f, 12f, slop)) // 以向下为主
        assertFalse(MenuCapsule.opensHistory(5f, 0f, slop))
        val ui = src("ui/chat/MenuCapsule.kt")
        assertTrue(ui.contains("MenuCapsule.opensHistory(d.x, d.y, slop)"))
        val cs = src("ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("MenuCapsule.all("))
        for (k in listOf("IMAGE_GEN -> onOpenImageGen()", "TOOLBOX -> onOpenToolbox()", "FILES -> onOpenFiles()", "SETTINGS -> onOpenSettings()")) assertTrue(k, cs.contains(k))
    }
}
