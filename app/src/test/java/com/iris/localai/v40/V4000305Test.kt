package com.iris.localai.v40

import com.iris.localai.ui.chat.ThinkPeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V4000305Test {
    private fun src(p: String): String {
        val f = listOf("src/main/java/com/iris/localai/$p", "app/src/main/java/com/iris/localai/$p").map(::File).first { it.exists() }
        return f.readText()
    }

    @Test fun islandRemoved() {
        assertFalse(src("ui/MainActivity.kt").contains("ui.island.DynamicIsland("))
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("s.dynamicIsland"))
    }

    @Test fun thinkPeek() {
        assertEquals(4, ThinkPeek.LINES)
        assertTrue(ThinkPeek.active(streaming = true, thinking = true, full = false))
        assertFalse(ThinkPeek.active(streaming = true, thinking = true, full = true))
        assertFalse(ThinkPeek.active(streaming = false, thinking = true, full = false))
        assertFalse(ThinkPeek.active(streaming = true, thinking = false, full = false))
        assertTrue(src("ui/chat/MessageItem.kt").contains("ThinkPeek.active(streaming, thinking, full)"))
    }
}
