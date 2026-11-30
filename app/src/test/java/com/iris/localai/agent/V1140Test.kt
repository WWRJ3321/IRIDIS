package com.iris.localai.agent

import com.iris.localai.agent.core.*
import com.iris.localai.agent.tools.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*
import com.iris.localai.agent.*
import com.iris.localai.ui.settings.RackInput
import com.iris.localai.ui.settings.RackRules
import com.iris.localai.ui.settings.RackState
import com.iris.localai.util.TokenEstimator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class V1140Test {
    private fun env(store: PlanStore, tools: List<AgentTool> = AgentTools.all): ToolEnv {
        val dir = File(System.getProperty("java.io.tmpdir"), "v1140-" + System.nanoTime()).apply { mkdirs() }
        val sb = WorkspaceSandbox(dir)
        return ToolEnv(sb, UndoStore(File(dir, ".undo")), conversationId = "c1", plans = store, enabledTools = tools)
    }

    @Test fun planSetDoneAndPromptBlock() {
        val store = PlanStore()
        val e = env(store)
        val steps = JsonArray(listOf("搜索新闻", "整理要点", "写总结").map { JsonPrimitive(it) })
        val r = PlanTool.run(JsonObject(mapOf("action" to JsonPrimitive("set"), "steps" to steps, "title" to JsonPrimitive("新闻"))), e)
        assertTrue(r.output, r.output.contains("1. [~] 搜索新闻"))
        assertEquals("0/3 完成", r.summary)
        val d = PlanTool.run(buildJsonObject { put("action", "done"); put("step", 1) }, e)
        assertTrue(d.output, d.output.contains("1. [x] 搜索新闻") && d.output.contains("2. [~] 整理要点"))
        assertEquals(1, store.get("c1")!!.done)
        // 2.3: the plan rides on the newest user turn (re-added every run, so it survives compaction),
        // no longer in the system prompt (a plan update used to force a full re-prefill)
        val p = AgentPrompt.planNote(store.get("c1"))!!
        assertTrue(p.contains("# Current plan — 新闻") && p.contains("Continue with step 2"))
        assertFalse(AgentPrompt.build(listOf(PlanTool)).contains("# Current plan"))
        PlanTool.run(buildJsonObject { put("action", "done") }, e)
        PlanTool.run(buildJsonObject { put("action", "done") }, e)
        assertTrue(store.get("c1")!!.finished)
        assertNull(AgentPrompt.planNote(store.get("c1")))
    }

    @Test fun todoIsAnAliasOfPlan() {
        assertEquals("plan", ToolCallParser.canonicalizeName("todo", AgentTools.all.map { it.name }.toSet()))
        assertNull(AgentTools.byName("todo"))
    }

    @Test fun lazyGroupsAreListedByNameOnly() {
        // 2.2.2 (1a213c5) removed run_command / terminal; the only lazy group left is PHONE
        // (ActivateTool.LAZY), and phone is no longer in AgentTools.all (6e9df34), so add it here
        val tools = AgentTools.all + PhoneTool
        val full = AgentPrompt.build(tools)
        val lazy = AgentPrompt.build(tools, lazy = true)
        assertTrue(full.contains("phone("))
        assertFalse(lazy.contains("phone("))
        assertTrue(lazy, lazy.contains("## More (call activate(group) first)") && lazy.contains("phone: phone"))
        assertFalse("activate is not listed without lazy groups", full.contains("activate("))
        assertTrue(TokenEstimator.estimate(lazy) < TokenEstimator.estimate(full))
        assertTrue("≈ ${TokenEstimator.estimate(lazy)}", TokenEstimator.estimate(lazy) <= 700)
    }

    @Test fun activateReturnsTheGroupsUsage() {
        // terminal / schedule removed in 2.2.2 (1a213c5): use the phone group and the calculator tool
        val e = env(PlanStore(), AgentTools.all + PhoneTool)
        val r = ActivateTool.run(buildJsonObject { put("group", "phone") }, e)
        assertTrue(r.ok); assertTrue(r.output, r.output.contains("phone("))
        val bad = ActivateTool.run(buildJsonObject { put("group", "nope") }, e)
        assertFalse(bad.ok)
        // a tool name works too
        assertTrue(ActivateTool.run(buildJsonObject { put("group", "calculator") }, e).output.contains("calculator("))
    }

    @Test fun planFirstRule() {
        assertTrue(AgentPrompt.build(listOf(PlanTool), planFirst = true).contains("# Plan mode"))
        assertFalse(AgentPrompt.build(listOf(ReadFileTool), planFirst = true).contains("# Plan mode"))
    }

    @Test fun planStorePersists() {
        var saved: String? = null
        val a = PlanStore({ saved }, { saved = it })
        a.put("x", Plan(steps = listOf(PlanStep("one"))))
        val b = PlanStore({ saved }, { saved = it })
        assertEquals("one", b.get("x")!!.steps.single().text)
        b.clear("x"); assertNull(PlanStore({ saved }).get("x"))
    }

    @Test fun rackRules() {
        val m = RackRules.modules(RackInput(modelName = "Gemma", modelState = RackState.RUN, agentMode = true, agentRunning = true, tool = "联网搜索", toolGroup = "WEB", webOn = true))
        assertEquals(7, m.size) // 2.2.2 (1a213c5) removed the SHELL and CRON slots
        assertEquals(RackState.RUN, m[1].state)
        assertEquals(RackState.RUN, m[2].state)
        assertEquals(2, RackRules.autoSelect(m))
        val idle = RackRules.modules(RackInput())
        assertEquals(-1, RackRules.autoSelect(idle))
        assertEquals(RackState.OFF, idle[1].state)
    }

    @Test fun skillCalledAsToolBecomesSkill() {
        // covered in AgentLoop; the parser keeps the name so the loop can map it
        val r = ToolCallParser.parse("<|tool_call>call:daily-news{}<tool_call|>") as ParsedReply.Call
        assertEquals("daily-news", r.call.name)
    }
}
