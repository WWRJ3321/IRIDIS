package com.iris.localai.chat

import com.iris.localai.ui.chat.ImageEditMath
import com.iris.localai.ui.chat.QueuedMessage
import com.iris.localai.ui.chat.SendQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3.3.4：审计修复的纯逻辑部分（编辑历史封顶、排队消息按会话保留）。 */
class V334Test {

    // ---- #5 ImageEditor 历史封顶，原图保留

    @Test fun historyCappedKeepsOriginal() {
        val h = mutableListOf("orig")
        for (i in 1..10) ImageEditMath.pushHistory(h, "e$i")
        assertEquals(ImageEditMath.HISTORY_MAX, h.size)
        assertEquals("orig", h.first())
        assertEquals(listOf("orig", "e6", "e7", "e8", "e9", "e10"), h)
    }

    @Test fun historyUnderCapUntouched() {
        val h = mutableListOf("orig")
        for (i in 1..5) ImageEditMath.pushHistory(h, "e$i")
        assertEquals(listOf("orig", "e1", "e2", "e3", "e4", "e5"), h)
    }

    @Test fun undoAfterCapEndsAtOriginal() {
        val h = mutableListOf("orig")
        for (i in 1..9) ImageEditMath.pushHistory(h, "e$i")
        while (h.size > 1) h.removeAt(h.lastIndex)
        assertEquals(listOf("orig"), h)
    }

    // ---- #4 排队消息：不再丢其他会话的；只取当前会话的

    @Test fun nextOnlyTakesCurrentConversation() {
        val q = SendQueue()
        val a1 = QueuedMessage(convId = "A", text = "a1")
        val b1 = QueuedMessage(convId = "B", text = "b1")
        val a2 = QueuedMessage(convId = "A", text = "a2")
        q.add(a1); q.add(b1); q.add(a2)
        // 在 B 里 drain：只拿到 B 的，A 的仍在
        assertEquals(b1, q.next("B"))
        assertNull(q.next("B"))
        assertEquals(listOf(a1, a2), q.all)
        // 回到 A：按顺序发
        assertEquals(a1, q.next("A"))
        assertEquals(a2, q.next("A"))
        assertNull(q.next("A"))
    }

    @Test fun deletingConversationRemovesItsQueued() {
        val q = SendQueue()
        val a = QueuedMessage(convId = "A", text = "a")
        val b = QueuedMessage(convId = "B", text = "b")
        q.add(a); q.add(b)
        // 与 ChatViewModel.delete 同样的移除方式
        q.all.filter { it.convId == "A" }.forEach { q.cancel(it.id) }
        assertEquals(listOf(b), q.all)
        assertNull(q.next("A"))
    }
}
