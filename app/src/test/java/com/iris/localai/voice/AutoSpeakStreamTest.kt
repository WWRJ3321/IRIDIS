package com.iris.localai.voice

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.6：auto-read speaks while the reply streams; top-bar button in the customizable layout. */
class AutoSpeakStreamTest {

    // ---------------------------------------------------------------- streaming

    @Test fun firstSentenceIsReleasedLongBeforeTheReplyEnds() {
        val text = "今天北京晴，二十度左右。适合跑步，记得带水。晚上会降温。"
        val s = AutoSpeakStream()
        val out = ArrayList<String>()
        var firstAt = -1
        for ((i, ch) in text.withIndex()) {
            val got = s.push(ch.toString())
            if (got.isNotEmpty() && firstAt < 0) firstAt = i
            out += got
        }
        // The first sentence came out at its full stop, far from the last char.
        assertEquals(text.indexOf('。'), firstAt)
        assertTrue(firstAt < text.lastIndex)
        out += s.finish()
        assertEquals(text, out.joinToString(""))
        // The tail is spoken exactly once.
        assertEquals(emptyList<String>(), s.finish())
    }

    @Test fun disabledDropsDeltasAndMidTurnEnableReadsOnlyWhatFollows() {
        val s = AutoSpeakStream(enabledInitially = false)
        assertEquals(emptyList<String>(), s.push("今天北京晴，二十度左右。"))
        s.setEnabled(true)
        assertEquals(listOf("适合跑步，记得带水。"), s.push("适合跑步，记得带水。"))
        assertEquals(emptyList<String>(), s.push(""))
    }

    @Test fun disablingDiscardsTheBufferedFragment() {
        val s = AutoSpeakStream()
        // No full stop yet: nothing released, the fragment sits in the splitter.
        assertEquals(emptyList<String>(), s.push("今天北京晴，二十"))
        s.setEnabled(false)
        s.setEnabled(true)
        val out = s.push("度左右。适合跑步。")
        assertEquals("度左右。适合跑步。", out.joinToString(""))
        assertFalse(out.joinToString("").contains("今天"))
    }

    @Test fun finishFlushesTheTailOnceAndBlocksLaterDeltas() {
        val s = AutoSpeakStream()
        assertEquals(emptyList<String>(), s.push("晚上会降温"))
        assertEquals(listOf("晚上会降温"), s.finish())
        assertEquals(emptyList<String>(), s.finish())
        assertEquals(emptyList<String>(), s.push("明天继续。"))
    }

    @Test fun discardDropsTheTailFragment() {
        val s = AutoSpeakStream()
        assertEquals(emptyList<String>(), s.push("适合跑步，记得带水"))
        s.discard()
        assertEquals(emptyList<String>(), s.finish())
        assertEquals(emptyList<String>(), s.push("。"))
    }

    @Test fun codeBlockContentIsNeverReleased() {
        val s = AutoSpeakStream()
        val out = s.push("可以这样写。\n```kotlin\nval x = 1\nprintln(x)\n```\n就这么简单。") + s.finish()
        val joined = out.joinToString("")
        assertTrue(joined.contains("可以这样写。"))
        assertTrue(joined.contains("就这么简单。"))
        assertFalse(joined.contains("println"))
        assertFalse(joined.contains("val x"))
        assertFalse(joined.contains("```"))
    }

    // ---------------------------------------------------------------- top-bar layout

    @Test fun autoSpeakSitsInTheDefaultTopBarRightSide() {
        assertEquals(
            listOf(HomeItem.AUTO_SPEAK, HomeItem.NEW_CHAT),
            HomeLayout.DEFAULT.end(HomeLayout.Row.TOP),
        )
    }

    @Test fun oldSavedLayoutWithoutAutoSpeakGainsItAtItsDefaultPlace() {
        // A layout saved before 3.5 has no AUTO_SPEAK in it.
        val old = "v2|TOP:MENU.MODEL.CHARACTER/NEW_CHAT" +
            "|UPPER:AGENT.SKILLS.ATTACH|LOWER:THINK.SPEED/VOICE"
        val parsed = HomeLayout.parse(old)
        val top = parsed.start(HomeLayout.Row.TOP) + parsed.end(HomeLayout.Row.TOP)
        assertEquals(1, top.count { it == HomeItem.AUTO_SPEAK })
        assertEquals(HomeLayout.Place(HomeLayout.Row.TOP, true, 0), parsed.placeOf(HomeItem.AUTO_SPEAK))
    }

    @Test fun autoSpeakMovesInsideTheTopBarOnly() {
        val moved = HomeLayout.DEFAULT.move(HomeItem.AUTO_SPEAK, HomeLayout.Row.TOP, false, 0)
        assertEquals(HomeLayout.Place(HomeLayout.Row.TOP, false, 0), moved.placeOf(HomeItem.AUTO_SPEAK))
        // The composer rows are a different group: the move is refused unchanged.
        assertEquals(HomeLayout.DEFAULT, HomeLayout.DEFAULT.move(HomeItem.AUTO_SPEAK, HomeLayout.Row.UPPER, false, 0))
    }
}
