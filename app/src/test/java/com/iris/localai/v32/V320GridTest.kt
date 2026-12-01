package com.iris.localai.v32

import com.iris.localai.ui.chat.ComposerPillStyle
import com.iris.localai.ui.chat.VoiceCapsule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.2.0 主页栅格统一 + 速度按钮改长按档位条。 */
class V320GridTest {
    private fun src(p: String): String = listOf(File("app/src/main/$p"), File("src/main/$p")).first { it.exists() }.readText()
    private val grid = setOf(4f, 8f, 12f, 16f, 24f, 32f, 40f, 48f, 72f)

    @Test fun pillsShareOneSizeOnTheGrid() {
        assertEquals(ComposerPillStyle.PILL_HEIGHT_DP, ComposerPillStyle.COMPACT_HEIGHT_DP)
        assertEquals(ComposerPillStyle.PILL_MIN_WIDTH_DP, ComposerPillStyle.COMPACT_MIN_WIDTH_DP)
        assertEquals(ComposerPillStyle.PILL_H_PADDING_DP, ComposerPillStyle.COMPACT_H_PADDING_DP)
        for (v in listOf(ComposerPillStyle.PILL_HEIGHT_DP, ComposerPillStyle.PILL_MIN_WIDTH_DP, ComposerPillStyle.PLUS_SIZE_DP, VoiceCapsule.WIDTH_DP, VoiceCapsule.HEIGHT_DP))
            assertTrue("$v on grid", v in grid)
        assertEquals(ComposerPillStyle.PILL_HEIGHT_DP, ComposerPillStyle.PLUS_SIZE_DP)
    }

    @Test fun speedTintGoesWhiteToBlue() {
        assertTrue(ComposerPillStyle.SPEED_MID_MIX > 0f && ComposerPillStyle.SPEED_MID_MIX < 1f)
        val c = src("java/com/iris/localai/ui/chat/ComposerControls.kt")
        assertTrue(c.contains("0 -> off") && c.contains("else -> accent"))
    }

    @Test fun speedHasNoArrowNorCard() {
        val c = src("java/com/iris/localai/ui/chat/Composer.kt")
        val chip = c.substring(c.indexOf("private fun SpeedChip("), c.indexOf("internal class AbovePopupPosition"))
        assertTrue(chip.contains("LevelPill("))
        assertFalse(chip.contains("KeyboardArrowDown"))
        assertFalse(c.contains("ResourceCard("))
        assertTrue(src("java/com/iris/localai/ui/chat/ChatScreen.kt").contains("horizontal = IrisDimens.screenMargin, vertical = IrisDimens.space8"))
        assertTrue(src("res/values/strings.xml").contains("交给 IRIDIS 智能体（可调用工具）"))
    }
}
