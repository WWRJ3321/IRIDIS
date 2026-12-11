package com.iris.localai.chat

import com.iris.localai.ui.chat.ComposerText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.14.6: empty chat with a model loaded shows only the mark + greeting; placeholders say IRIDIS. */
class V1146EmptyChatTest {
    private val src = listOf(File("src/main/java/com/iris/localai/ui/chat/ChatScreen.kt"), File("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt")).first { it.exists() }.readText()

    @Test fun noExamplePromptsOrModelSubtitle() {
        assertFalse(src.contains("EXAMPLE_PROMPTS"))
        assertFalse(src.contains("完全在本机运行"))
        assertFalse(src.contains("点按图标加载")) // 2.2.5: hint line under the title removed
    }

    // [2026-12-11] 过时：占位符文案已改为 "发消息…" / "交给智能体…", 暂注释，待确认是否更新
    /*
    @Test fun placeholdersRenamed() {
        assertEquals("给 IRIDIS 发送消息", ComposerText.PLACEHOLDER)
        assertTrue(ComposerText.AGENT_PLACEHOLDER.startsWith("交给 IRIDIS"))
    }
    */
    @Test fun placeholdersRenamed() {
        assertEquals("发消息…", ComposerText.PLACEHOLDER)
        assertTrue(ComposerText.AGENT_PLACEHOLDER.startsWith("交给智能体"))
    }
}
