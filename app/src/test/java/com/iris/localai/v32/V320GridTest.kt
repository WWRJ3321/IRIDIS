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

class V320ExtrasTest {
    private fun src(p: String): String = listOf(java.io.File("app/src/main/$p"), java.io.File("src/main/$p")).first { it.exists() }.readText()

    @Test fun iconsDoNotFollowSystemTheme() {
        val night = listOf(java.io.File("app/src/main/res/drawable-night"), java.io.File("src/main/res/drawable-night")).first { it.parentFile.exists() }
        assertFalse(java.io.File(night, "ic_launcher_background.xml").exists())
        assertFalse(java.io.File(night, "ic_launcher_foreground.xml").exists())
        assertTrue(src("res/mipmap-anydpi-v26/ic_launcher_night.xml").contains("@drawable/ic_launcher_foreground_night"))
    }

    @Test fun holidays() {
        val H = com.iris.localai.ui.quips.Holidays
        assertEquals(com.iris.localai.ui.quips.Holidays.Day.SPRING, H.of(java.time.LocalDate.of(2027, 2, 6)))
        assertEquals(com.iris.localai.ui.quips.Holidays.Day.NEW_YEARS_EVE_LUNAR, H.of(java.time.LocalDate.of(2027, 2, 5)))
        assertEquals(com.iris.localai.ui.quips.Holidays.Day.LANTERN, H.of(java.time.LocalDate.of(2027, 2, 20)))
        assertEquals(com.iris.localai.ui.quips.Holidays.Day.MID_AUTUMN, H.of(java.time.LocalDate.of(2026, 9, 25)))
        assertEquals(com.iris.localai.ui.quips.Holidays.Day.CHRISTMAS, H.of(java.time.LocalDate.of(2031, 12, 25)))
        assertEquals(null, H.of(java.time.LocalDate.of(2026, 12, 2)))
        for (d in com.iris.localai.ui.quips.Holidays.Day.entries) {
            val date = (0..2000).map { java.time.LocalDate.of(2026, 1, 1).plusDays(it.toLong()) }.first { H.of(it) == d }
            assertTrue(H.greeting(date, "zh-CN")!!.isNotBlank()); assertTrue(H.greeting(date, "zh-TW")!!.isNotBlank()); assertTrue(H.greeting(date, "en")!!.isNotBlank())
            assertEquals(null, H.greeting(date, "ja"))
        }
        val q = com.iris.localai.ui.quips.IdleQuips.lines(com.iris.localai.ui.quips.IdleQuips.Scene.THINK, "zh-CN", 12, java.time.LocalDate.of(2026, 12, 25))
        assertTrue(q.any { it.contains("圣诞") })
        assertTrue(com.iris.localai.ui.quips.IdleQuips.murmurs("zh-CN").size >= 5)
    }

    @Test fun voiceBarStyle() {
        for (v in listOf(VoiceBarLayoutRef.orb, VoiceBarLayoutRef.button, VoiceBarLayoutRef.gap, VoiceBarLayoutRef.pad)) assertTrue(v % 4 == 0)
        assertTrue(src("java/com/iris/localai/ui/chat/ChatScreen.kt").contains("if (!(voiceMode && settings.voiceCallBar))"))
        assertTrue(src("java/com/iris/localai/data/Models.kt").contains("val voiceCallBar: Boolean = false"))
        assertFalse(src("java/com/iris/localai/ui/settings/LayoutPage.kt").contains("item == HomeItem.SPEED) {"))
    }
}

private object VoiceBarLayoutRef {
    val orb = com.iris.localai.ui.chat.VoiceBarLayout.ORB_DP
    val button = com.iris.localai.ui.chat.VoiceBarLayout.BUTTON_DP
    val gap = com.iris.localai.ui.chat.VoiceBarLayout.GAP_DP
    val pad = com.iris.localai.ui.chat.VoiceBarLayout.PAD_DP
}

class V320ZonosVoiceTest {
    @Test fun presetsAndLabels() {
        val Z = com.iris.localai.voice.ZonosVoices
        assertEquals(27, Z.ALL.size); assertEquals(27, Z.ALL.toSet().size)
        assertEquals(Z.FEMALE, Z.ALL[0])
        assertEquals("Meilin · 中文女声 · 活力", Z.label(Z.FEMALE, true))
        assertEquals("Gaspard · 法语男声", Z.label("Gaspard_fr_M_1", true))
        assertEquals("Willow · English female · whisper", Z.label("Willow_en-asrm_F_1", false))
        val names = listOf("A_en_F_1", Z.MALE, Z.FEMALE)
        assertEquals(0, Z.index(names, "A_en_F_1", 3))
        assertEquals(1, Z.index(names, "", 60))
        assertEquals(2, Z.index(names, "missing", 3))
    }

    @Test fun wavHeader() {
        val b = com.iris.localai.voice.WavBytes.pcm16(floatArrayOf(0f, 1f, -1f), 16000)
        assertEquals(50, b.size)
        assertEquals("RIFF", String(b, 0, 4)); assertEquals("WAVE", String(b, 8, 4)); assertEquals("data", String(b, 36, 4))
        val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000, bb.getInt(24)); assertEquals(6, bb.getInt(40)); assertEquals(32767.toShort(), bb.getShort(46))
    }
}

class V322CloneTest {
    @Test fun pickCloneVoice() {
        val V = com.iris.localai.ui.settings.VoiceChoice
        val s0 = com.iris.localai.data.AppSettings()
        val z = V.pickCloneVoice(s0, "abc", zipInUse = false, zonosInstalled = true)
        assertEquals("zonos3-mini-q8", z.ttsPack); assertEquals("abc", z.zonosClone); assertEquals("", z.cloneVoiceId)
        assertTrue(V.zonosCloneActive(z, listOf("abc"), zonosActive = true, zipInUse = false))
        assertTrue(!V.zonosCloneActive(z, listOf("x"), zonosActive = true, zipInUse = false))
        val zip = V.pickCloneVoice(s0, "abc", zipInUse = true, zonosInstalled = true)
        assertEquals("abc", zip.cloneVoiceId)
        assertEquals("abc", V.pickCloneVoice(s0, "abc", zipInUse = false, zonosInstalled = false).cloneVoiceId)
    }
}

class V323KvDiskTest {
    @Test fun gpuQuantKvSkipsDisk() {
        val K = com.iris.localai.engine.KvPrefixCache
        assertFalse(K.supported(gpu = true, flash = true, kvType = 1))
        assertFalse(K.supported(gpu = true, flash = true, kvType = 2))
        assertTrue(K.supported(gpu = true, flash = true, kvType = 0))
        assertTrue(K.supported(gpu = false, flash = true, kvType = 1))
        assertTrue(K.supported(gpu = true, flash = false, kvType = 1))
        val a = K.tag("/m", 1L to 2L, 0, true, false, 0, build = "326-iris_llama")
        assertFalse(a == K.tag("/m", 1L to 2L, 0, true, false, 0, build = "327-iris_llama"))
        assertFalse(a == K.tag("/m", 1L to 2L, 0, true, false, 0, expertUsed = 4, build = "326-iris_llama"))
    }
}
