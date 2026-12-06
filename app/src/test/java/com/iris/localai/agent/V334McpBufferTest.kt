package com.iris.localai.agent

import com.iris.localai.agent.mcp.SseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** 3.3.4：SseParser 单行 / 单事件缓冲超过 4_000_000 字符时抛 IOException。 */
class V334McpBufferTest {

    @Test fun endlessLineThrows() {
        val p = SseParser()
        val chunk = "x".repeat(1_000_000)
        try {
            repeat(5) { p.feed(chunk) }
            fail("expected IOException")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun endlessDataWithoutBlankLineThrows() {
        val p = SseParser()
        val line = "data: " + "y".repeat(999_000) + "\n"
        try {
            repeat(5) { p.feed(line) }
            fail("expected IOException")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun normalLargeEventStillParses() {
        val p = SseParser()
        val big = "z".repeat(1_000_000)
        val ev = p.feed("event: message\ndata: $big\n\n")
        assertEquals(1, ev.size)
        assertEquals(big.length, ev[0].data.length)
    }
}
