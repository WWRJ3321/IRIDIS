package com.iris.localai.v35

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.DrawerBento
import com.iris.localai.ui.splash.SplashSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.1（3050101）：侧边栏便当格、I-029 开屏→主页落点与 LM 渐变统一。测试 classpath 没有 Compose：查纯函数与源码结构 / 接线。 */
class V3050101Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val drawer get() = src("ui/chat/HistoryDrawer.kt")
    private val bento get() = src("ui/chat/BentoDrawer.kt")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        // 3.5.1 第 2 包（3050102）起版本号往上走、更新说明多了两条
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050101); assertTrue(Regex("versionName = \"(?:3\\.[567]|4\\.0)\\.[0-9]( Beta\\d+)?\"").containsMatchIn(g)) // 3.5.2 起版本往上走
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.1" }
        assertEquals("3.5.1", r.version)
        assertTrue(r.items.size in 2..5) // 3.5.2 起每版 ≤ 5 条
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.none { it.text.contains("Bento") || it.text.contains("dp") || it.text.contains("未测试") || it.text.contains("未真机") })
        for (d in langs) {
            val x = res("$d/strings.xml")
            for (k in listOf("b351_n1", "b351_n2", "b351_n11", "b351_history", "b351_me", "b351_me_sub")) assertTrue("$d $k", x.contains("name=\"$k\""))
            // 引导文案：API 改在设置里
            val t = Regex("name=\"tour253_drawer_b\">([^<]*)<").find(x)!!.groupValues[1]
            assertTrue(d, t.contains("API"))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.1") in 0 until ch.indexOf("## 3.5.0"))
        assertTrue(ch.contains("3.5.1 第 1 包（3050101）"))
    }

    // ---- A 便当格：尺寸与颜色规则 ----
    @Test fun bentoGeometry() {
        assertEquals(24, DrawerBento.OUTER_RADIUS_DP)
        // 内部条 / 方块与外卡同心：16 = 24 − 8，落在 RJ 要的 14–16
        assertEquals(DrawerBento.OUTER_RADIUS_DP - DrawerBento.INNER_PAD_DP, DrawerBento.INNER_RADIUS_DP)
        assertTrue(DrawerBento.INNER_RADIUS_DP in 14..16)
        assertTrue(DrawerBento.GAP_DP in 12..16)
        assertEquals(DrawerBento.INNER_PAD_DP * 2 + DrawerBento.BAR_HEIGHT_DP * 2 + DrawerBento.BAR_GAP_DP, DrawerBento.TOP_ROW_DP)
        assertTrue(DrawerBento.BAR_HEIGHT_DP >= 44) // 触控目标
        assertEquals(0, DrawerBento.concentric(8, 12))
        // 304 dp 抽屉里 4 个方块都 ≥ 48 dp
        val inner = 304 - 2 * DrawerBento.GAP_DP - 2 * DrawerBento.INNER_PAD_DP - 3 * DrawerBento.INNER_PAD_DP
        assertTrue(inner / DrawerBento.TOOL_COUNT >= 48)
        // 3.5.1 第 2 包：右上「我」窄卡换成左侧略宽的「监控」卡（V3050102Test.topRowOrderAndWidths）
    }

    @Test fun bentoColorsFollowTheme() {
        // 默认配色（中性灰底）浅色：#F4F4F5 底、白卡
        assertEquals(0xFFF4F4F5L, DrawerBento.pageArgb(false, 0xFFF5F5F7L))
        assertEquals(0xFFF4F4F5L, DrawerBento.pageArgb(false, 0xFFF7F7F7L)) // 经典
        assertEquals(0xFFFFFFFFL, DrawerBento.cardArgb(false, 0xFFF5F5F7L, 0xFFFFFFFFL))
        // 夜间：用风格自己的深色底与深灰卡（简约 / 经典）
        assertEquals(0xFF111214L, DrawerBento.pageArgb(true, 0xFF111214L))
        assertEquals(0xFF1E1F23L, DrawerBento.cardArgb(true, 0xFF111214L, 0xFF1E1F23L))
        assertEquals(0xFF000000L, DrawerBento.pageArgb(true, 0xFF000000L))
        // 带色配色（樱花）沿用自己的底色，卡片不透明
        assertEquals(0xFFF9F1F4L, DrawerBento.pageArgb(false, 0xFFF9F1F4L))
        assertEquals(0xFFFFFFFFL, DrawerBento.cardArgb(false, 0xFFF9F1F4L, 0x00FFFFFFL))
        // 强调：3.5.1 第 2 包起一律纯色；第 4 包（I-047）起取当前主题主色（白字不够深时同色相压深），不再换成品牌色
        assertTrue(DrawerBento.contrast(0xFFFFFFFFL, DrawerBento.accentSolid(0xFF0D84FFL, false)) >= 4.5)
        assertTrue(DrawerBento.contrast(0xFFFFFFFFL, DrawerBento.accentSolid(0xFF3482FFL, true)) >= 4.5)
        // 与主题里的默认强调色一致（Theme.kt HyperBlue）
        val theme = src("ui/theme/Theme.kt")
        assertTrue(theme.contains("HyperBlueLight = Color(0xFF0D84FF)") && theme.contains("HyperBlueDark = Color(0xFF3482FF)"))
        assertEquals(0xFFC93D72L, DrawerBento.accentSolid(0xFFC93D72L, false))
        assertEquals(0xFFFFFFFFL, DrawerBento.mixWhite(0xFF000000L, 1f))
        assertEquals(0xFF000000L, DrawerBento.mixWhite(0xFF000000L, 0f))
    }

    // ---- A 入口回调仍触发 ----
    @Test fun toolActionsFireTheirCallbacks() {
        assertEquals(DrawerBento.TOOL_COUNT, DrawerBento.TOOLS.size)
        assertEquals(listOf(DrawerBento.Tool.IMAGEGEN, DrawerBento.Tool.TOOLBOX, DrawerBento.Tool.FILES, DrawerBento.Tool.SETTINGS), DrawerBento.TOOLS)
        val hits = mutableListOf<String>()
        for (t in DrawerBento.TOOLS) DrawerBento.action(t, { hits += "img" }, { hits += "box" }, { hits += "files" }, { hits += "settings" })()
        assertEquals(listOf("img", "box", "files", "settings"), hits)
        // API 运行状态挂在设置方块
        assertTrue(DrawerBento.badge(DrawerBento.Tool.SETTINGS, true))
        assertFalse(DrawerBento.badge(DrawerBento.Tool.SETTINGS, false))
        assertTrue(DrawerBento.TOOLS.filter { it != DrawerBento.Tool.SETTINGS }.none { DrawerBento.badge(it, true) })
    }

    @Test fun selectActionsRules() {
        assertEquals(listOf(DrawerBento.Select.PIN, DrawerBento.Select.SHARE, DrawerBento.Select.RENAME, DrawerBento.Select.DELETE), DrawerBento.SELECTS)
        assertEquals(DrawerBento.TOOL_COUNT, DrawerBento.SELECTS.size) // 与工具方块占同一位置
        for (a in DrawerBento.SELECTS) assertFalse(DrawerBento.enabled(a, 0))
        assertTrue(DrawerBento.enabled(DrawerBento.Select.RENAME, 1)); assertFalse(DrawerBento.enabled(DrawerBento.Select.RENAME, 2))
        assertTrue(DrawerBento.enabled(DrawerBento.Select.DELETE, 3)); assertTrue(DrawerBento.enabled(DrawerBento.Select.SHARE, 2)); assertTrue(DrawerBento.enabled(DrawerBento.Select.PIN, 2))
    }

    @Test fun drawerStructure() {
        val d = drawer
        // 三层结构 + 每格圆角卡片
        for (s in listOf("// ① 第一行", "// ② 聊天记录大卡", "// ③ 工具底卡")) assertTrue(s, d.contains(s))
        assertTrue(d.indexOf("// ① 第一行") < d.indexOf("// ② 聊天记录大卡") && d.indexOf("// ② 聊天记录大卡") < d.indexOf("// ③ 工具底卡"))
        assertTrue(Regex("\\.bentoCard\\(bento").findAll(d).count() >= 3)
        assertTrue(d.contains(".background(bento.page)"))
        assertTrue(d.contains("SearchField(query") && d.contains("NewChatBar(bento, onNewChat)") && d.contains("MonitorCard("))
        assertTrue(d.contains("HistoryHeader(") && d.contains("onTrash = { trashMode = !trashMode }"))
        assertTrue(d.contains("tourTarget(TourId.DRAWER_NAV).bentoCard(bento)"))
        assertTrue(d.contains("for (t in DrawerBento.TOOLS)") && d.contains("DrawerBento.action(t, onImageGen, onToolbox, onFiles, onSettings)"))
        assertTrue(d.contains("for (a in DrawerBento.SELECTS)"))
        // 内部圆角都用同心的 16 dp
        assertTrue(bento.contains("val BentoInnerShape = RoundedCornerShape(DrawerBento.INNER_RADIUS_DP.dp)"))
        assertTrue(bento.contains("val BentoOuterShape = RoundedCornerShape(DrawerBento.OUTER_RADIUS_DP.dp)"))
        val conv = d.substringAfter("private fun ConversationItem(")
        assertTrue(conv.contains(".clip(BentoInnerShape)")); assertFalse(conv.contains("IrisRadius.largeShape"))
        // 无描边：便当格里不画 border
        assertFalse(bento.substringAfter("internal fun Modifier.bentoCard(").substringBefore("\n}").contains("border("))
        // 浅色才有阴影
        assertTrue(bento.contains("shadow = !dark"))
        // 长容器不 clip(smoothShape)
        assertFalse(d.contains("clip(SmoothRoundedShape"))
    }

    /** 3.5.0 侧栏里的每个功能都还在、还接着原来的回调。 */
    @Test fun noFeatureLost() {
        val d = drawer
        for (s in listOf(
            "onOpen(s.id)", "latestOpen(s.id)", "onOpenAt(e.hit.conversationId, e.hit.messageId)", // 点开 / 搜索命中
            "onPin(it.id, !allPinned)", "onExport(chosen.map { it.id }.toSet(), f)", "renaming = chosen.first()", "deletingMany = true", // 多选操作
            "selected.forEach(onDelete)", "onRename(s.id, it.trim())", "latestReorder(next.map { it.id })", // 删除确认 / 重命名 / 拖动排序
            "TrashList(trashShown", "onRestore(e.id)", "onPurge(e.id)", "onEmptyTrash()", "R.string.chat_2896bd", "R.string.chat_e25eb2", // 回收站（3.5.1 第 4 包起原地切换）
            "onSearchMessages(q)", "R.string.drawer352_search", "R.string.chat_1ac07a", // 搜索 / 新对话
            "R.string.chat_1e06ae", "R.string.chat_66eeac", "R.string.chat_101195", // 多选栏
            "HistoryPress.beforeLongPress", "HistoryPress.afterLongPress", "pinnable?.pin()", // 长按 / 拖动手势
        )) assertTrue(s, d.contains(s))
        // ChatScreen 的接线：所有入口都还连着，新增个人格
        val cs = src("ui/chat/ChatScreen.kt")
        for (s in listOf(
            "onNewChat = { vm.newChat()", "onOpen = { vm.open(it)", "onRename = vm::rename", "onPin = vm::togglePin", "onDelete = vm::delete",
            "onReorder = vm::reorderChats", "onSettings = { leaveViaDrawer(onOpenSettings) }", "onApi = { leaveViaDrawer(onOpenApi) }",
            "onFiles = { leaveViaDrawer(onOpenFiles) }", "onImageGen = { leaveViaDrawer(onOpenImageGen) }", "onToolbox = { leaveViaDrawer(onOpenToolbox) }",
            "onMonitor = { leaveViaDrawer(onOpenPerformance) }", "onRestore = vm::restoreChat", "onPurge = vm::purgeChat", "onEmptyTrash = vm::emptyTrash",
            "onSearchMessages = vm::searchMessages", "onExport = vm::exportChats",
        )) assertTrue(s, cs.contains(s))
        assertTrue(src("ui/MainActivity.kt").contains("SettingsPage.MEMORY -> Route.MEMORY"))
        // 本地 API：侧栏不再单独一格，设置首页仍有入口（带运行状态）；运行时设置方块挂点
        val settings = src("ui/settings/SettingsScreens.kt")
        assertTrue(settings.contains("onOpen(SettingsPage.API)") || settings.contains("SettingsPage.API)"))
        assertTrue(src("ui/MainActivity.kt").contains("SettingsPage.API -> Route.API"))
        assertTrue(d.contains("badge = DrawerBento.badge(t, apiRunning)"))
        // 点按判定：工具方块 / 新对话 / 个人 都走 drawerTap（Initial 阶段）
        assertTrue(Regex("\\.drawerTap\\(interaction").findAll(d).count() >= 3)
        // 多选时第一行与工具方块点不到
        assertTrue(d.contains("enabled = !selecting"))
        assertTrue(d.contains("if (selecting) Box(Modifier.matchParentSize().pointerInput(Unit)"))
    }

    // ---- B I-029 ----
    @Test fun splashEndsInLmGradient() {
        assertEquals(0xFF5B6FF5L, SplashSpec.LM_START); assertEquals(0xFF1FA8E8L, SplashSpec.LM_END)
        assertEquals(0f, SplashSpec.lmMix(SplashSpec.COLOR_SETTLE_START_MS), 1e-4f)
        assertEquals(1f, SplashSpec.lmMix(SplashSpec.TOTAL_MS.toFloat()), 1e-4f)
        // 收尾渐变与桌面图标前景同一组端点
        val fg = res("drawable/ic_launcher_foreground.xml")
        assertTrue(fg.contains("startX=\"32\" android:startY=\"33\" android:endX=\"76\" android:endY=\"75\""))
        assertEquals(32f, SplashSpec.LM_X0); assertEquals(33f, SplashSpec.LM_Y0); assertEquals(76f, SplashSpec.LM_X1); assertEquals(75f, SplashSpec.LM_Y1)
        assertEquals(SplashSpec.LM_START, SplashSpec.lmColorAt(0f, 0f)); assertEquals(SplashSpec.LM_END, SplashSpec.lmColorAt(108f, 108f))
        val splash = src("ui/splash/IridisSplash.kt")
        assertTrue(splash.contains("SplashSpec.lmMix(ms)") && splash.contains("BlendMode.SrcAtop"))
    }

    @Test fun inAppMarkUsesLmGradient() {
        val lm = res("drawable/ic_iris_mark_lm.xml")
        assertTrue(lm.contains("#FF5B6FF5") && lm.contains("#FF1FA8E8"))
        // 同一形状
        val d = Regex("pathData=\"([^\"]+)\"")
        assertEquals(d.find(res("drawable/ic_iris_mark.xml"))!!.groupValues[1], d.find(lm)!!.groupValues[1])
        assertTrue(lm.contains("viewportWidth=\"65.73\"") && lm.contains("translateY=\"1.560\""))
        // 渐变端点 = 桌面图标 (32,33)→(76,75) 换算到标志视口（组内坐标）
        fun attr(n: String) = Regex("android:$n=\"(-?[0-9.]+)\"").find(lm)!!.groupValues[1].toFloat()
        assertEquals(SplashSpec.MARK_KX * 32f + SplashSpec.MARK_TX, attr("startX"), 0.01f)
        assertEquals(SplashSpec.MARK_KY * 33f + SplashSpec.MARK_TY - 1.56f, attr("startY"), 0.01f)
        assertEquals(SplashSpec.MARK_KX * 76f + SplashSpec.MARK_TX, attr("endX"), 0.01f)
        assertEquals(SplashSpec.MARK_KY * 75f + SplashSpec.MARK_TY - 1.56f, attr("endY"), 0.01f)
        // 主页与欢迎页用 LM，不再着单色
        val parts = src("ui/chat/ChatScreenParts.kt")
        assertTrue(parts.contains("R.drawable.ic_iris_mark_lm")); assertFalse(parts.contains("IridisBrand.MARK"))
        val welcome = src("ui/welcome/WelcomeScreen.kt")
        assertTrue(welcome.contains("R.drawable.ic_iris_mark_lm")); assertFalse(welcome.contains("IridisBrand.MARK"))
        // 字标彩色 I 同一渐变
        val wm = res("drawable/iridis_wordmark_accent.xml")
        assertTrue(wm.contains("#FF5B6FF5") && wm.contains("#FF1FA8E8")); assertFalse(wm.contains("5660F0"))
    }

    @Test fun handoffTracksLiveTarget() {
        val splash = src("ui/splash/IridisSplash.kt")
        assertTrue(splash.contains("fun liveTarget(): Rect?"))
        // 每帧现读落点（不在起飞时定死）
        val layer = splash.substringAfter("val f = SplashSpec.fly(ms)").substringBefore("// 背后一层很淡的同色光晕")
        assertTrue(layer.contains("SplashHandoff.liveTarget()"))
        assertTrue(layer.contains("handoffScaleX(d.width") && layer.contains("handoffScaleY(d.height") && layer.contains("d.height * SplashSpec.handoffCenterY"))
        assertTrue(src("ui/chat/ChatScreenParts.kt").contains("SplashHandoff.targetCoords = null"))
        // 横纵缩放：62 dp 标志、330 dp 画布（3x）
        val px = 3f; val side = 62 * px; val canvas = SplashSpec.BOX_UNITS * SplashSpec.UNIT_DP * px
        val sx = SplashSpec.handoffScaleX(side, canvas); val sy = SplashSpec.handoffScaleY(side, canvas)
        // 开屏 108 视口 1 单位在落位后 = 标志里 K 个视口单位
        assertEquals(SplashSpec.MARK_KX / SplashSpec.MARK_VIEWPORT * side, sx * canvas / SplashSpec.BOX_UNITS, 1e-3f)
        assertEquals(SplashSpec.MARK_KY / SplashSpec.MARK_VIEWPORT * side, sy * canvas / SplashSpec.BOX_UNITS, 1e-3f)
        assertEquals(SplashSpec.handoffScale(side, canvas), (sx + sy) / 2f, 1e-4f)
        // 落位最后一帧：飞入进度 1、白底 0、主页上移归零
        val end = (SplashSpec.TOTAL_MS + SplashSpec.FLY_MS).toFloat()
        assertEquals(1f, SplashSpec.fly(end), 1e-6f); assertEquals(1f, SplashSpec.homeEnter(end), 1e-6f)
        assertEquals(0f, SplashSpec.haloAlpha(end), 1e-4f)
    }

    /** RJ 12-11：空状态彩蛋那句改回「鸢尾花」，6 种语言都有。 */
    @Test fun irisMeansFlower() {
        val q = src("ui/quips/IdleQuips.kt")
        assertFalse(q.contains("虹膜")); assertTrue(q.contains("R.string.b351_iris_flower"))
        val want = mapOf("values" to "鸢尾花", "values-zh-rTW" to "鳶尾花", "values-en" to "flower", "values-ja" to "花", "values-de" to "Blume", "values-es" to "flor")
        for ((d, w) in want) {
            val x = res("$d/strings.xml")
            val t = Regex("name=\"b351_iris_flower\">([^<]*)<").find(x)!!.groupValues[1]
            assertTrue("$d $t", t.startsWith("IRIDIS") && t.contains(w))
            assertFalse(d, x.contains("虹膜"))
        }
    }
}
