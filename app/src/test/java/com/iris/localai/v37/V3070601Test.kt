package com.iris.localai.v37

import com.iris.localai.agent.core.AgentPrompt
import com.iris.localai.agent.core.PromptSkeleton
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.data.UpdateNotes
import com.iris.localai.memory.MemoryPrompt
import com.iris.localai.ui.chat.ComposerFold
import com.iris.localai.ui.chat.TurnAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/** 3.7.6（3070601，RJ 12-19 15:49 / 16:00 / 16:04–16:07）：提示词统一骨架；联网精简；输入框收起与 ＋ 菜单修正。 */
class V3070601Test {
    private fun file(rel: String) = listOf(File(rel), File("app/$rel")).first { it.exists() }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val now = ZonedDateTime.of(2026, 12, 19, 16, 0, 0, 0, ZoneId.of("Asia/Hong_Kong"))

    @Test fun agentPromptFollowsSkeletonOrder() {
        val p = AgentPrompt.build(AgentTools.all, "简短", memory = MemoryPrompt.frozen("【用户偏好】\n- 喜欢简短", 4096), today = now)
        val order = listOf(PromptSkeleton.AGENT_IDENTITY, PromptSkeleton.RULES, PromptSkeleton.CALL, PromptSkeleton.TOOLS, PromptSkeleton.TODAY, PromptSkeleton.USER, PromptSkeleton.MEMORY)
        val idx = order.map { p.indexOf(it) }
        assertTrue("$idx\n$p", idx.all { it >= 0 } && idx == idx.sorted())
        assertFalse(p, p.contains("# Rules") || p.contains("# Tools") || p.contains("You are IRIS") || p.contains("Today:"))
        assertTrue(p.contains("## 用户偏好") && !p.contains("【用户偏好】"))
    }

    @Test fun webOnlyPromptIsSlim() {
        val p = AgentPrompt.buildWebOnly("你是一个助手", memory = MemoryPrompt.frozen("【用户偏好】\n- 喜欢简短", 4096), today = now)
        assertTrue(p.startsWith("你是一个助手\n\n" + PromptSkeleton.WEB))
        assertTrue(p.contains("\"tool\": \"web\"") && p.contains(PromptSkeleton.TODAY) && p.contains(PromptSkeleton.MEMORY))
        assertFalse(p.contains(PromptSkeleton.RULES) || p.contains("list / read") || p.contains("工作区"))
        val full = AgentPrompt.build(listOf(com.iris.localai.agent.tools.WebTool), "你是一个助手", today = now)
        assertTrue("${p.length} vs ${full.length}", p.length * 2 < full.length + 200)
        assertTrue(AgentPrompt.buildWebOnly("", style = AgentPrompt.CallStyle.QWEN, today = null).contains("<tool_call>"))
        assertTrue(TurnAgent.webOnly(false, listOf("web")))
        assertFalse(TurnAgent.webOnly(true, listOf("web")))
        assertFalse(TurnAgent.webOnly(false, listOf("phone", "web")))
        assertTrue(src("ui/chat/ChatViewModel.kt").contains("AgentPrompt.buildWebOnly("))
    }

    @Test fun memoryHeadingsInSystemPrompt() {
        val m = MemoryPrompt.frozen("【关于用户】\n- 叫阿伟\n【用户偏好】\n- 喜欢简短", 4096)
        assertEquals(PromptSkeleton.MEMORY + "\n## 关于用户\n- 叫阿伟\n## 用户偏好\n- 喜欢简短", m)
        assertEquals("- 【1】 不是标题", MemoryPrompt.headings("- 【1】 不是标题"))
        // 太长时从末尾整行去掉，不留孤零零的小标题
        val cut = MemoryPrompt.frozen("【关于用户】\n- " + "很长".repeat(400) + "\n【用户偏好】\n- 喜欢简短", 60)
        assertFalse(cut, cut.trimEnd().endsWith("## 用户偏好"))
    }

    @Test fun cardUsesSameHeadings() {
        val c = src("character/CardPrompt.kt")
        assertTrue(c.contains("\"# 场景\\n") && c.contains("\"【世界设定】\\n") && !c.contains("[Scenario]"))
    }

    @Test fun composerFixes() {
        assertTrue(ComposerFold.mayReopen(closedAt = 0L, now = 1000L))
        assertFalse(ComposerFold.mayReopen(closedAt = 1000L, now = 1100L))
        val c = src("ui/chat/Composer.kt")
        assertTrue(c.contains("WindowInsets.imeAnimationTarget"))
        assertTrue(c.contains("Alignment.BottomStart") && c.contains("Alignment.BottomEnd") && c.contains("padding(start = fieldStart.coerceAtLeast(0.dp), end = fieldEnd.coerceAtLeast(0.dp))") && c.contains("IrisMotion.Smooth.spec(androidx.compose.ui.unit.Dp.VisibilityThreshold)"))
        // 第 4 包：＋ 菜单从 ＋ 里滴出来；键盘收起时失焦（收起状态不闪光标）
        assertTrue(c.contains("AttachDropMenu(attachMenu") && c.contains("composerFocus.clearFocus()"))
        assertTrue(ComposerFold.dropFocus(modern = true, imeOpen = false, focused = true))
        assertFalse(ComposerFold.dropFocus(modern = true, imeOpen = true, focused = true))
        val G = com.iris.localai.ui.chat.DropMenuGeometry
        val f0 = G.frame(0f, 40f, 40f, 176f, 144f, 192f, 20f)
        assertEquals(152f, f0.top, 0.01f); assertEquals(40f, f0.width, 0.01f); assertEquals(40f, f0.height, 0.01f); assertEquals(20f, f0.corner, 0.01f)
        val f1 = G.frame(1f, 40f, 40f, 176f, 144f, 192f, 20f)
        assertEquals(0f, f1.top, 0.01f); assertEquals(176f, f1.width, 0.01f); assertEquals(144f, f1.height, 0.01f)
        val over = G.frame(1.15f, 40f, 40f, 176f, 144f, 192f, 20f)
        assertTrue(over.top >= 0f && over.width > 0f && over.height > 0f)
        val under = G.frame(-0.2f, 40f, 40f, 176f, 144f, 192f, 20f)
        assertTrue(under.width >= 1f && under.height >= 1f && under.corner >= 0f)
        // 第 5 包：不抢焦点；收起末段先淡掉
        assertEquals(0f, G.bodyAlpha(0.1f), 0.001f); assertEquals(1f, G.bodyAlpha(0.5f), 0.001f); assertEquals(0f, G.itemsAlpha(0.45f), 0.001f)
        val d = src("ui/chat/ComposerAttachDrop.kt")
        assertTrue(d.contains("focusable = false, dismissOnClickOutside = true") && d.contains("BackHandler(enabled = expanded)"))
        // 第 3 包：外框不再整块 animateContentSize，工具排自己 expand/shrink
        assertTrue(c.contains("if (reduce || modern) Modifier else Modifier.animateContentSize") && c.contains("expandVertically(IrisMotion.Smooth.size(), expandFrom = Alignment.Top)"))
        assertTrue(src("ui/components/Dialogs.kt").contains("outlined: Boolean = false"))
    }

    @Test fun stringsAndNotes() {
        for (l in LANGS) for (k in listOf("b376_n1", "b376_n2", "b376_n3")) assertTrue("$l $k", res("$l/strings.xml").contains("name=\"$k\""))
        assertEquals("3.7.6", UpdateNotes.RELEASES.first().version)
        assertEquals(3, UpdateNotes.RELEASES.first().items.size)
    }
}
