package com.iris.localai.v40

import com.iris.localai.agent.core.OpenThinkCall
import com.iris.localai.knowledge.KbPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 4.0.3 第2包（4000302）：知识库上限 5 条；思考末尾的工具调用照常执行。 */
class V4000302Test {
    @Test fun kbCap() {
        assertEquals(5, KbPrompt.INJECT_SNIPPETS)
        assertEquals(2400, KbPrompt.INJECT_CHARS)
    }

    @Test fun callAtEndOfOpenThink() {
        val raw = "<think>先查一下天气。\n<tool_call>\n{\"name\": \"web_search\", \"arguments\": {\"query\": \"上海天气\"}}\n</tool_call>"
        assertNotNull(OpenThinkCall.from(raw))
        assertEquals("web_search", OpenThinkCall.from(raw)!!.call.name)
    }

    @Test fun notWhenThinkClosedOrCallNotAtEnd() {
        assertNull(OpenThinkCall.from("<think>想好了</think>\n答案"))
        assertNull(OpenThinkCall.from("<think>也许调 <tool_call>{\"name\":\"web_search\",\"arguments\":{\"query\":\"x\"}}</tool_call> 算了，再想想"))
        assertNull(OpenThinkCall.from("没有思考标签"))
    }
}
