package com.iris.localai.v40

import com.iris.localai.agent.mcp.McpCap
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.tools.KbSearchTool
import com.iris.localai.agent.tools.KnowledgeSearch
import com.iris.localai.agent.tools.PhoneQuick
import com.iris.localai.agent.tools.ToolEnv
import com.iris.localai.agent.workspace.IridisLayout
import com.iris.localai.agent.workspace.UndoStore
import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.data.UpdateNotes
import com.iris.localai.knowledge.KbHit
import com.iris.localai.knowledge.KbPrompt
import com.iris.localai.ui.components.DividerSpec
import com.iris.localai.ui.components.SoftTopFadeSpec
import com.iris.localai.ui.components.TagSpec
import com.iris.localai.ui.markdown.InlineCodeSpec
import com.iris.localai.ui.markdown.LiteSyntax
import com.iris.localai.ui.markdown.TableFade
import com.iris.localai.ui.theme.AccentFill
import com.iris.localai.ui.theme.MdScale
import com.iris.localai.ui.theme.SoftNeutral
import com.iris.localai.ui.theme.TintedNeutral
import com.iris.localai.util.io.Backup
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream

/** 4.0.0 Beta6 第 1 包（4000032）：外观精修（U1 U2 U3 U4 U8）+ 知识库混合检索 / 备份（M4-a M8-a）+ 手机指令 / MCP 上限 / 内置技能（A2-a）。 */
class V4000032Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun ui(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)

    // ---- 8 版本与更新说明
    @Test fun release() {
        val vs = UpdateNotes.RELEASES.map { it.version } // Beta8 起按相对顺序查
        assertEquals(vs.indexOf("4.0.0 Beta7") + 1, vs.indexOf("4.0.0 Beta6"))
        assertEquals(vs.indexOf("4.0.0 Beta6") + 1, vs.indexOf("4.0.0 Beta5"))
        val g = src("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000032)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta\\d+)?\"").containsMatchIn(g))
        val r = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta6" }
        assertEquals(8, r.of(UpdateNotes.Tag.FEATURE).size)
        assertEquals(4, r.of(UpdateNotes.Tag.FIX).size)
        assertFalse(r.items.any { it.text.contains("未测试") })
        // b503_n3 归到 Bug 修复
        assertTrue(UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta5" }.of(UpdateNotes.Tag.FIX).any { it.text.contains("测试版能正常收到正式版更新") })
        val keys = (1..12).map { "b601_n$it" } + listOf("b601_quick_ok", "b601_quick_fail")
        for (k in keys) LANGS.forEach { l -> assertFalse("$l $k", value(l, k).isNullOrBlank()) }
        LANGS.forEach { l -> assertTrue(l, value(l, "b601_quick_fail")!!.contains("%1\$s")) }
    }

    // ---- 1 U1 Tinted Neutral + 表面层级 + 主按钮对比度
    private val accents = listOf(0xFF0D84FFL, 0xFFC93D72L, 0xFF0F8A63L, 0xFF7656C6L, 0xFF3482FFL, 0xFFD9568AL)

    @Test fun tintedNeutralDiffersPerPalette() {
        val pages = accents.map { TintedNeutral.mix(SoftNeutral.LIGHT_PAGE, it, TintedNeutral.PAGE) }
        assertEquals(accents.size, pages.toSet().size) // 每套配色的柔光底色都不一样
        assertTrue(pages.none { it == SoftNeutral.LIGHT_PAGE }) // 2–3 % 很淡，有的配色只差几个色阶
        // 比例：页面 2–3 %、卡片 0–1 %、气泡 5–7 %
        assertTrue(TintedNeutral.PAGE in 0.02f..0.03f)
        assertTrue(TintedNeutral.CARD in 0f..0.01f)
        assertTrue(TintedNeutral.BUBBLE in 0.05f..0.07f)
        // 混入后仍很接近原灰（每通道差 ≤ 12）
        for (a in accents) {
            val m = TintedNeutral.mix(SoftNeutral.DARK_PAGE, a, TintedNeutral.PAGE)
            for (s in listOf(16, 8, 0)) assertTrue(kotlin.math.abs(((m shr s) and 0xFF) - ((SoftNeutral.DARK_PAGE shr s) and 0xFF)) <= 12)
        }
        assertEquals(SoftNeutral.LIGHT_PAGE, TintedNeutral.mix(SoftNeutral.LIGHT_PAGE, 0xFFFF0000L, 0f))
        assertEquals(0xFFFF0000L, TintedNeutral.mix(SoftNeutral.LIGHT_PAGE, 0xFFFF0000L, 1f))
        assertFalse(ui("ui/theme/Theme.kt").contains("background = Color(SoftNeutral.DARK_PAGE)"))
    }

    private fun lum(c: Long) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)

    @Test fun surfaceTiers() {
        assertEquals(0xFF0D0E11L, SoftNeutral.DARK_PAGE)
        assertEquals(0xFF17191EL, SoftNeutral.DARK_SURFACE)
        assertEquals(0xFF22252CL, SoftNeutral.DARK_CARD)
        assertEquals(0xFF2C3039L, SoftNeutral.DARK_VARIANT)
        assertTrue(lum(SoftNeutral.DARK_PAGE) < lum(SoftNeutral.DARK_SURFACE) && lum(SoftNeutral.DARK_SURFACE) < lum(SoftNeutral.DARK_CARD) && lum(SoftNeutral.DARK_CARD) < lum(SoftNeutral.DARK_VARIANT))
        assertNotEquals(0xFF000000L, SoftNeutral.DARK_PAGE) // 没有 OLED 开关：不用纯黑
        assertEquals(0xFFF4F5F7L, SoftNeutral.LIGHT_PAGE)
        assertEquals(0xFFECEEF2L, SoftNeutral.LIGHT_VARIANT)
        val t = ui("ui/theme/Theme.kt")
        assertTrue(t.contains("surface = surface,") && t.contains("surfaceElevated = card,")) // 夜间 surface ≠ surfaceElevated
        assertTrue(t.contains("surfaceContainerHighest = c.surfaceVariant"))
    }

    @Test fun primaryTextContrast() {
        for (a in accents + listOf(0xFF1B9A70L, 0xFF5AC8FAL, 0xFFFFCC00L)) {
            assertTrue(AccentFill.contrast(0xFFFFFFFFL, AccentFill.onWhite(a)) >= 4.5)
        }
        assertTrue(AccentFill.contrast(0xFFFFFFFFL, 0xFF0D84FFL) < 4.5) // 默认蓝直接压白字不够
        assertTrue(ui("ui/components/Buttons.kt").contains("IrisButtonStyle.Primary -> c.accentFill to c.onAccent"))
        assertTrue(ui("ui/chat/ComposerControls.kt").contains("ComposerPillStyle.background(on, dark, Iris.colors.accentFill"))
        assertTrue(ui("ui/models/DownloadModelsScreen.kt").contains("if (on) Iris.colors.accentFill"))
    }

    // ---- 2 U3 描边令牌、徽章 / 芯片、分割线
    @Test fun strokesBadgesDividers() {
        val tok = ui("ui/theme/Tokens.kt")
        assertTrue(tok.contains("object IrisStroke") && tok.contains("val Hairline = 0.5.dp") && tok.contains("val Medium = 2.dp") && tok.contains("val Ring = 2.dp"))
        assertTrue(ui("ui/agent/PlanCard.kt").contains("IrisStroke.Ring.toPx()"))
        assertTrue(ui("ui/chat/MessageItem.kt").contains("IrisStroke.Medium.toPx() // Beta6（U3）：竖线"))
        assertTrue(ui("ui/components/Buttons.kt").contains("Stroke(com.iris.localai.ui.theme.IrisStroke.Medium.toPx()))"))
        // 描边不再借用 4 dp 间距
        for (f in listOf("ui/agent/PlanCard.kt", "ui/chat/MessageItem.kt", "ui/components/Buttons.kt", "ui/chat/ComposerVoiceSkills.kt", "ui/settings/AppearanceTheme.kt"))
            assertFalse(f, ui(f).contains("IrisDimens.space2.toPx()") || ui(f).contains(".border(IrisDimens.space2"))
        assertEquals(6, TagSpec.BADGE_CORNER_DP)
        assertEquals(44, TagSpec.TOUCH_DP)
        assertTrue(TagSpec.CHIP_HEIGHT_DP < TagSpec.TOUCH_DP)
        val tags = ui("ui/components/Tags.kt")
        assertTrue(tags.contains("fun IrisBadge(") && tags.contains("fun IrisChip("))
        assertTrue(ui("ui/models/DownloadModelsScreen.kt").contains("com.iris.localai.ui.components.IrisBadge(text, tone = tone)"))
        assertTrue(ui("ui/models/ModelsScreen.kt").contains("com.iris.localai.ui.components.IrisBadge("))
        assertTrue(ui("ui/imagegen/ImageGenScreen.kt").contains("com.iris.localai.ui.components.IrisChip(text, selected = selected, onClick = onClick)"))
        assertTrue(ui("ui/imagegen/ImageGenScreen.kt").contains("com.iris.localai.ui.components.IrisChip(tagLabel(t)"))
        assertTrue(ui("ui/settings/SettingsScreens.kt").contains("IrisBadge(stage.uppercase(), tone = c.accent)"))
        val lists = ui("ui/components/Lists.kt")
        assertFalse(lists.contains("fun Divider(modifier: Modifier = Modifier, start: Dp = IrisDimens.rowPadding) = Unit"))
        assertTrue(lists.contains("IrisStroke.Hairline") && DividerSpec.ALPHA in 0.3f..0.6f)
    }

    // ---- 3 U4 Markdown
    @Test fun markdownScale() {
        assertTrue(MdScale.H1_SP > MdScale.H2_SP && MdScale.H2_SP > MdScale.H3_SP && MdScale.H3_SP > MdScale.BODY_SP)
        assertEquals(22f, MdScale.H1_SP, 0f); assertEquals(19f, MdScale.H2_SP, 0f); assertEquals(17f, MdScale.H3_SP, 0f)
        assertTrue(MdScale.BLOCK_GAP_DP > 8f)
        assertTrue(InlineCodeSpec.RADIUS_DP > 0f)
        assertEquals(20f, TableFade.WIDTH_DP, 0f)
        val md = ui("ui/markdown/MarkdownView.kt")
        assertTrue(md.contains("LiteSyntax.spans(code, language)"))
        assertTrue(md.contains("scroll.canScrollForward"))
        assertTrue(md.contains("pushStringAnnotation(INLINE_CODE_TAG"))
        assertFalse(md.contains("background = c.surfaceVariant),")) // 行内代码不再是直角 SpanStyle 背景
        // 不引入重依赖
        assertFalse(src("app/build.gradle.kts").contains("highlight") || src("gradle/libs.versions.toml").contains("prism"))
    }

    private fun spans(code: String, lang: String) = LiteSyntax.spans(code, lang).map { it.kind to code.substring(it.start, it.end) }

    @Test fun syntaxHighlighter() {
        val k = spans("fun main() {\n  val x = 42 // hi\n  println(\"a\\\"b\")\n}", "kotlin")
        assertTrue(LiteSyntax.Kind.KEYWORD to "fun" in k && LiteSyntax.Kind.KEYWORD to "val" in k)
        assertTrue(LiteSyntax.Kind.NUMBER to "42" in k)
        assertTrue(LiteSyntax.Kind.COMMENT to "// hi" in k)
        assertTrue(LiteSyntax.Kind.STRING to "\"a\\\"b\"" in k)
        assertFalse(k.any { it.second == "main" || it.second == "println" })
        val p = spans("def f(x):\n    \"\"\"doc # not comment\"\"\"\n    return x * 3.5  # c", "Python")
        assertTrue(LiteSyntax.Kind.STRING to "\"\"\"doc # not comment\"\"\"" in p)
        assertTrue(LiteSyntax.Kind.COMMENT to "# c" in p && LiteSyntax.Kind.NUMBER to "3.5" in p && LiteSyntax.Kind.KEYWORD to "return" in p)
        val q = spans("SELECT name FROM t WHERE id = 7 -- c", "sql")
        assertTrue(LiteSyntax.Kind.KEYWORD to "SELECT" in q && LiteSyntax.Kind.COMMENT to "-- c" in q)
        val j = spans("{\"a\": 1, \"b\": true}", "json")
        assertTrue(LiteSyntax.Kind.STRING to "\"a\"" in j && LiteSyntax.Kind.KEYWORD to "true" in j)
        assertTrue(spans("x1 = 2", "js").none { it.second == "1" }) // 标识符里的数字不着色
        assertTrue(LiteSyntax.spans("val x = 1", "brainfuck").isEmpty())
        assertTrue(LiteSyntax.spans("a".repeat(LiteSyntax.MAX_CHARS + 1), "kotlin").isEmpty())
        // 区间有序、不重叠
        val all = LiteSyntax.spans("/* a */ val s = \"x\" + 'y' // z\n0x1F", "kotlin")
        all.zipWithNext().forEach { (a, b) -> assertTrue(a.end <= b.start) }
        assertTrue(LiteSyntax.supports("TypeScript") && !LiteSyntax.supports(""))
    }

    // ---- 4 U2 硬编码色、顶部羽化、重复描边
    @Test fun themeDerivedColours() {
        val island = ui("ui/island/DynamicIsland.kt")
        assertFalse(island.contains("Color(0xFF6EAAFF)") || island.contains("Color(0xFF9CC2FF)") || island.contains("val ink = Color(0xFF0E0F13)"))
        assertTrue(island.contains("IslandTone.ink(c.accent)") && island.contains("IslandTone.DARK_RIM_ALPHA"))
        val about = ui("ui/settings/SettingsScreens.kt")
        assertFalse(about.contains("Color(0xFF3A4BD8)") || about.contains("Color(0xFF7C83FF)"))
        assertTrue(about.contains("AboutFlow.tone(accent, it.hue, dark)"))
        // 主页星空灰阶（RJ 3.6.7）与 V4 介绍页品牌色、纯白卡片（RJ 12-20）保持 RJ 定的样子，不跟随配色
        assertTrue(ui("ui/components/HomeSolar.kt").contains("Color(0xFFE6E6E6)"))
        assertFalse(ui("ui/imagegen/ImageHistory.kt").contains("val PANEL = Color(0xFF16171A)"))
        assertFalse(ui("ui/chat/SelectionMenu.kt").contains("Color(0xF2232326)"))
        // 顶部羽化：只在柔光、只盖状态栏 + 24 dp
        assertTrue(ui("ui/components/Kit.kt").contains("if (softStyle()) SoftTopFade(c.background)"))
        assertEquals(24, SoftTopFadeSpec.EXTRA_DP)
        // 玻璃面板不再在柔光下叠第二道描边；玻璃管线仍在
        assertTrue(ui("ui/chat/Composer.kt").contains("if (com.iris.localai.ui.components.softStyle()) Modifier else Modifier.border("))
        assertTrue(ui("ui/components/Dialogs.kt").contains("if (outlined && !softStyle())"))
        assertTrue(File(root, "app/src/main/java/com/iris/localai/ui/glass/Glass.kt").isFile && File(root, "app/src/main/java/com/iris/localai/ui/components/GlassSurface.kt").isFile)
    }

    // ---- 5 U8 输入框
    @Test fun composer() {
        assertTrue(com.iris.localai.ui.chat.ComposerPillStyle.TOUCH_DP >= 44f)
        // 第2包（RJ「有点宽了」）：间距扣掉透明可点区，看得见的圆钮之间仍 8 dp
        assertTrue(ui("ui/chat/Composer.kt").contains("spacedBy(IrisSpace.S - (ComposerInline.TOUCH_OVERHANG_DP * 2).dp)"))
        val c = ui("ui/chat/Composer.kt")
        assertFalse(c.contains("modern: Boolean = false") || c.contains("if (modern") || c.contains("LayoutRow("))
        assertFalse(c.contains("showText = state.webSearch") || c.contains("showText = state.agentMode")) // RJ 3.6.5：不展开文字
        val p = ui("ui/chat/ComposerControls.kt")
        assertTrue(p.contains(".heightIn(min = ComposerPillStyle.TOUCH_DP.dp)") && p.contains(".widthIn(min = ComposerPillStyle.TOUCH_DP.dp)"))
        assertFalse(ui("ui/chat/ChatScreen.kt").contains("modern = true"))
    }

    // ---- 6 M4-a 智能体混合检索 + KbMerge；M8-a 备份
    @Test fun agentKnowledgeHybridAndMerge() {
        val chunks = listOf("第一段：租房合同的双方。", "第二段：每月租金 3500 元，押金两个月。", "第三段：押金在退租后七日内退还。")
        var bm25Used = false
        val kb = object : KnowledgeSearch {
            override fun search(query: String, limit: Int): List<KbHit> { bm25Used = true; return emptyList() }
            override fun hybrid(query: String, limit: Int) = listOf(KbHit("合同.md", chunks[1], 0.9, 1))
            override fun chunks(file: String) = if (file == "合同.md") chunks else emptyList()
        }
        val tmp = Files.createTempDirectory("kb32").toFile()
        val env = ToolEnv(WorkspaceSandbox(tmp), UndoStore(Files.createTempDirectory("u32").toFile()), knowledge = kb)
        val r = KbSearchTool.run(buildJsonObject { put("query", "押金怎么退") }, env)
        assertTrue(r.ok)
        assertFalse(bm25Used) // 有混合检索结果就不再退回纯关键词
        assertTrue(r.output.contains("七日内退还") && r.output.contains("租房合同的双方")) // 相邻段拼上了
        assertTrue(KbPrompt.TOOL_MERGE_CHARS >= 600)
        // 没有混合检索（null）→ 照旧关键词
        val kb2 = KnowledgeSearch { _, _ -> listOf(KbHit("a.txt", "每月租金", 1.0)) }
        assertTrue(KbSearchTool.run(buildJsonObject { put("query", "租金") }, ToolEnv(WorkspaceSandbox(tmp), UndoStore(Files.createTempDirectory("u32b").toFile()), knowledge = kb2)).output.contains("每月租金"))
        assertTrue(ui("agent/core/AgentSettings.kt").contains("override fun hybrid(query: String, limit: Int) = knowledge.searchHybrid(query, limit)"))
    }

    private fun entries(bytes: ByteArray): Set<String> = ZipInputStream(bytes.inputStream()).use { z ->
        generateSequence { z.nextEntry }.map { it.name }.toSet()
    }

    @Test fun backupCarriesConfigData() {
        val data = Files.createTempDirectory("d32").toFile().apply { File(this, "files/conversations").mkdirs(); File(this, "files/conversations/a.json").writeText("{}") }
        val app = Files.createTempDirectory("a32").toFile()
        File(app, IridisLayout.MARKER).writeText("") // 第三版布局
        val cfg = IridisLayout.configRoot(app)
        File(cfg, "skills/s").mkdirs(); File(cfg, "skills/s/SKILL.md").writeText("# s")
        File(cfg, "knowledge/sub").mkdirs(); File(cfg, "knowledge/sub/合同.md").writeText("租金")
        File(cfg, "knowledge/.trash").mkdirs(); File(cfg, "knowledge/.trash/old.md").writeText("x")
        File(cfg, "characters").mkdirs(); File(cfg, "characters/c.json").writeText("{}")
        val mem = IridisLayout.sharedMemoryDir(app).apply { mkdirs() }
        File(mem, "memory.json").writeText("{\"items\":[]}")
        val out = ByteArrayOutputStream()
        val n = Backup.export(data, out, "4.0.0 Beta6", workspace = app, memoryDir = mem)
        val e = entries(out.toByteArray())
        assertTrue(Backup.SKILLS_PREFIX + "s/SKILL.md" in e) // v3 的技能在 config/skills
        assertTrue("config/knowledge/sub/合同.md" in e)
        assertFalse(e.any { it.contains(".trash") })
        assertTrue("config/characters/c.json" in e)
        assertTrue("config/memory/memory.json" in e)
        assertEquals(5, n)
        // 恢复到另一台（同样第三版布局）
        val data2 = Files.createTempDirectory("d32b").toFile(); val app2 = Files.createTempDirectory("a32b").toFile()
        File(app2, IridisLayout.MARKER).writeText("")
        val mem2 = File(data2, "files/memory")
        assertEquals(5, Backup.restore(data2, out.toByteArray().inputStream(), workspace = app2, memoryDir = mem2))
        assertEquals("租金", File(IridisLayout.configRoot(app2), "knowledge/sub/合同.md").readText())
        assertEquals("{}", File(IridisLayout.configRoot(app2), "characters/c.json").readText())
        assertEquals("# s", File(IridisLayout.configRoot(app2), "skills/s/SKILL.md").readText())
        assertEquals("{\"items\":[]}", File(mem2, "memory.json").readText())
        // 记忆在私有目录时不重复带一份
        val priv = File(data, "files/memory").apply { mkdirs() }
        val e2 = entries(ByteArrayOutputStream().also { Backup.export(data, it, "x", workspace = app, memoryDir = priv) }.toByteArray())
        assertFalse(e2.any { it.startsWith(Backup.MEMORY_PREFIX) })
    }

    // ---- 7 A2-a 手机快捷指令、内置技能、MCP 上限
    @Test fun phoneQuickAndTools() {
        assertTrue(PhoneQuick.parse("打开手电筒") is PhoneQuick.Act.Torch)
        // 一次性 phone 回合不再被过滤成空
        val t = AgentTools.forTurn(emptyList(), setOf("phone"))
        assertEquals(listOf("phone"), t.map { it.name })
        assertTrue(AgentTools.forTurn(emptyList(), null).isEmpty())
        val vm = ui("ui/chat/ChatViewModel.kt")
        assertTrue(vm.contains("PhoneQuick.parse(trimmed)?.let { act -> if (phoneQuickCommand(trimmed, act)) return true }"))
        assertTrue(ui("ui/chat/ChatViewModelAgent.kt").contains("AgentTools.forTurn(AgentTools.enabled("))
    }

    @Test fun builtinSkillsUseCurrentTools() {
        val old = Regex("\\b(web_search|read_file|write_file|edit_file|search_local|list_dir|web_fetch)\\b")
        val dir = File(root, "app/src/main/assets/skills")
        val files = dir.walkTopDown().filter { it.name == "SKILL.md" }.toList()
        assertEquals(2, files.size)
        files.forEach { assertFalse(it.path, old.containsMatchIn(it.readText())) }
        val news = File(dir, "daily-news/SKILL.md").readText()
        assertTrue(news.contains("Call web with query"))
        val notes = File(dir, "note-taking/SKILL.md").readText()
        assertTrue(notes.contains("edit") && notes.contains("write") && notes.contains("read"))
    }

    @Test fun mcpCapByContext() {
        assertEquals(6, McpCap.forContext(4096))
        assertEquals(6, McpCap.forContext(8192))
        assertEquals(10, McpCap.forContext(16384))
        assertEquals(16, McpCap.forContext(32768))
        assertEquals(6, McpCap.forContext(0))
        assertEquals(6, McpCap.select((1..30).toList(), McpCap.forContext(4096)).injected.size)
        assertTrue(ui("agent/tools/Tools.kt").contains("McpCap.select(runCatching { mcp() }.getOrDefault(emptyList()), mcpCap).injected"))
        assertTrue(ui("ui/chat/ChatViewModelMemory.kt").contains("agentMcpCap()"))
    }

    // 第3包（RJ 12-24）：模型列表去掉加载时长 / 缓存一行；标签行只在「·」后换行
    @Test fun modelListTidy() {
        val ms = ui("ui/models/ModelsScreen.kt")
        assertFalse(ms.contains("LoadTelemetry::summary"))
        assertEquals("GenieX\u00A0· NPU\u00A0· 990\u00A0MB", com.iris.localai.ui.models.ModelsText.tidyMeta("GenieX · NPU · 990 MB"))
    }

    // 第4包：智能体 / 手机操作提示词精简
    @Test fun promptsTrimmed() {
        val mem = com.iris.localai.agent.tools.ToolGroup.MEMORY.hint
        assertFalse(mem.contains("recall"))
        val p = com.iris.localai.agent.core.AgentPrompt.build(AgentTools.all)
        assertFalse(p.contains("recall"))
        assertFalse(p.contains("\"system\" 不是工具"))
        val glm = com.iris.localai.agent.gui.GuiPrompt.system(com.iris.localai.agent.gui.GuiProfile.AUTOGLM)
        assertTrue(glm.contains("不要支付、发送、删除"))
        // 规则在动作表前面
        assertTrue(glm.indexOf("规则：") < glm.indexOf("do(action=\"Launch\""))
        val mu = com.iris.localai.agent.gui.GuiPrompt.system(com.iris.localai.agent.gui.GuiProfile.QWEN_VL)
        assertTrue(mu.indexOf("Rules:") < mu.indexOf("Actions:"))
        val loop = com.iris.localai.agent.gui.LoopGuard.hint(3)
        assertTrue(loop.contains("3 次"))
        assertFalse(Regex("[A-Za-z]{4,}").containsMatchIn(loop))
        val cjk = Regex("[\\u4e00-\\u9fff]")
        for (h in listOf(
            com.iris.localai.agent.core.AgentPrompt.retryHint("x"),
            com.iris.localai.agent.core.AgentPrompt.FAKE_LOG_HINT,
            com.iris.localai.agent.core.AgentPrompt.unknownToolHint("foo", setOf("list")),
            com.iris.localai.agent.core.AgentPrompt.STEP_LIMIT,
            com.iris.localai.agent.core.AgentPrompt.mustCall("screen"),
            com.iris.localai.agent.core.AgentPrompt.mustCall("web"),
            com.iris.localai.agent.core.AgentPrompt.ANSWER_NOW,
            com.iris.localai.agent.core.AgentPrompt.ELIDED,
        )) {
            assertTrue(h, cjk.containsMatchIn(h))
            assertFalse(h, h.contains("Error:") || h.contains("The user") || h.contains("Your last"))
        }
    }

    // 第5包：压缩后不再提示模型用不存在的 recall
    @Test fun noRecallHintAfterCompaction() {
        assertFalse(ui("ui/chat/ChatViewModelReply.kt").contains("isEnabled(RecallTool)),"))
        assertTrue(ui("ui/chat/ChatViewModelReply.kt").contains("lead = ContextAssembly.lead(compaction),"))
    }

    // 第6包：生成中尾字按各自年龄淡入、不再反复变灰；跟随出字时不闪「回到底部」
    @Test fun streamFadeNoFlicker() {
        val sf = com.iris.localai.ui.markdown.StreamFade
        assertEquals(sf.MIN_ALPHA, sf.ageAlpha(0), 1e-4f)
        assertEquals(1f, sf.ageAlpha(sf.SETTLE_MS.toLong()), 1e-4f)
        assertTrue(sf.ageAlpha(100) < sf.ageAlpha(200))
        val m = ui("ui/markdown/MarkdownView.kt")
        assertFalse(m.contains("prog.snapTo(0f)"))
        assertTrue(m.contains("StreamFade.applyAged("))
        assertTrue(ui("ui/chat/ChatScreen.kt").contains("visible = !atBottom && !follow && messages.isNotEmpty(),"))
    }

    @Test fun holdSendToDictate() {
        assertTrue(com.iris.localai.ui.chat.VoiceCapsule.canDictate(com.iris.localai.ui.chat.ComposerAction.SEND))
        assertFalse(com.iris.localai.ui.chat.VoiceCapsule.canDictate(com.iris.localai.ui.chat.ComposerAction.STOP))
    }

    @Test fun streamTailNoMarkdownFlash() {
        val T = com.iris.localai.ui.markdown.StreamTail
        assertEquals("你好\n\n**请注意：我是**", T.tidy("你好\n\n**请注意：我是"))
        assertEquals("a\n", T.tidy("a\n**"))
        assertEquals("a\n", T.tidy("a\n- "))
        assertEquals("看 **粗体** 和 ", T.tidy("看 **粗体** 和 "))
        assertEquals("用 `ls", T.tidy("用 `ls").dropLast(1))
        assertEquals("```kt\nval a = \"**\"", T.tidy("```kt\nval a = \"**\""))
        assertEquals("结尾 ", T.tidy("结尾 **"))
    }
}
