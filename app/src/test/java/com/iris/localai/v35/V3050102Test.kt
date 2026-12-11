package com.iris.localai.v35

import com.iris.localai.data.AppSettings
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.DrawerBento
import com.iris.localai.ui.chat.DrawerMonitor
import com.iris.localai.ui.chat.DrawerScrollbar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.1 第 2 包（3050102）：监控卡、左右互换、纯色按钮、开屏开关、「此次更新」延后、聊天记录滚动条。 */
class V3050102Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val drawer get() = src("ui/chat/HistoryDrawer.kt")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        // 3.5.1 第 3 包（3050103）起版本号往上走、更新说明多一条（去掉印地语）
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050102); assertTrue(g.contains("versionName = \"3.5.1\""))
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.5.1", r.version)
        assertTrue(r.items.size in 5..6)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.none { it.text.contains("dp") || it.text.contains("渐变按钮") || it.text.contains("未真机") })
        assertTrue(r.items.any { it.text.contains("监控") } && r.items.any { it.text.contains("开屏动画") } && r.items.any { it.text.contains("滚动条") })
        val keys = listOf("b351_n4", "b351_n5", "mon351_title", "mon351_cpu", "mon351_mem", "mon351_no_model", "mon351_loading",
            "mon351_generating", "mon351_idle", "splash351_title", "splash351_sub")
        for (d in langs) {
            val x = res("$d/strings.xml")
            for (k in keys) assertTrue("$d $k", x.contains("name=\"$k\""))
            assertTrue(d, Regex("name=\"mon351_mem\">[^<]*%1\\\$s[^<]*%2\\\$s").containsMatchIn(x))
            assertFalse("$d 不再提「我」格", Regex("name=\"b351_n2\">[^<]*(「我」|“Me”|„Ich“|«Yo»|「自分」|“मैं”)").containsMatchIn(x))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("3.5.1 第 2 包（3050102）"))
        assertTrue(ch.indexOf("3.5.1 第 2 包（3050102）") < ch.indexOf("3.5.1 第 1 包（3050101）"))
    }

    // ---- 1 监控卡 ----
    @Test fun topRowOrderAndWidths() {
        assertEquals(listOf(DrawerBento.TopCard.MONITOR, DrawerBento.TopCard.SEARCH), DrawerBento.TOP_ORDER)
        assertTrue(DrawerBento.weight(DrawerBento.TopCard.MONITOR) > DrawerBento.weight(DrawerBento.TopCard.SEARCH))
        // 「稍微」放大：比例 1.05–1.3
        val ratio = DrawerBento.MONITOR_WEIGHT / DrawerBento.SEARCH_WEIGHT
        assertTrue(ratio in 1.05f..1.3f)
        val mon = DrawerBento.topWidthDp(DrawerBento.TopCard.MONITOR); val sea = DrawerBento.topWidthDp(DrawerBento.TopCard.SEARCH)
        assertEquals(304f - 3 * DrawerBento.GAP_DP, mon + sea, 0.01f)
        // 右卡里「新对话」条：32 dp 图标 + 边距后还剩 ≥ 48 dp 放文字（3 个汉字 16 sp）；长语言用 FitText 缩字号
        assertTrue(sea - 2 * DrawerBento.INNER_PAD_DP - 6 - 32 - 8 - 12 >= 48)
        assertTrue(drawer.substringAfter("private fun NewChatBar(").substringBefore("\n}").contains("FitText(label"))
        val d = drawer
        assertTrue(d.contains("for (t in DrawerBento.TOP_ORDER) when (t)"))
        assertTrue(d.indexOf("DrawerBento.TopCard.MONITOR -> MonitorCard(") < d.indexOf("DrawerBento.TopCard.SEARCH -> Column("))
        assertTrue(d.contains("Modifier.weight(DrawerBento.weight(t))"))
        assertFalse(d.contains("ProfileCard(")); assertFalse(d.contains("onProfile"))
    }

    @Test fun monitorFormatting() {
        assertEquals("—", DrawerMonitor.cpu(null))
        assertEquals("—", DrawerMonitor.cpu(Float.NaN))
        assertEquals("0%", DrawerMonitor.cpu(0f))
        assertEquals("<1%", DrawerMonitor.cpu(0.4f))
        assertEquals("12%", DrawerMonitor.cpu(12.3f))
        assertEquals("100%", DrawerMonitor.cpu(140f))
        assertEquals("—", DrawerMonitor.bytes(null))
        assertEquals("860M", DrawerMonitor.bytes(860L * 1024 * 1024))
        assertEquals("1.2G", DrawerMonitor.bytes((1.2 * (1L shl 30)).toLong()))
        assertEquals("11.2G", DrawerMonitor.bytes((11.2 * (1L shl 30)).toLong()))
        assertEquals(DrawerMonitor.Model.NONE, DrawerMonitor.model(null, null))
        assertEquals(DrawerMonitor.Model.READY, DrawerMonitor.model("Qwen3-4B", null))
        assertEquals(DrawerMonitor.Model.LOADING, DrawerMonitor.model("Qwen3-4B", "Qwen3-8B"))
        assertEquals(DrawerMonitor.Dot.BUSY, DrawerMonitor.dot(DrawerMonitor.Model.READY, generating = true))
        assertEquals(DrawerMonitor.Dot.BUSY, DrawerMonitor.dot(DrawerMonitor.Model.LOADING, generating = false))
        assertEquals(DrawerMonitor.Dot.OK, DrawerMonitor.dot(DrawerMonitor.Model.READY, generating = false))
        assertEquals(DrawerMonitor.Dot.OFF, DrawerMonitor.dot(DrawerMonitor.Model.NONE, generating = false))
        // 刷新节奏：1–2 秒
        assertTrue(DrawerMonitor.SAMPLE_MS in 1_000L..2_000L)
    }

    @Test fun monitorSamplingOnlyWhileOpen() {
        val d = drawer
        val eff = d.substringAfter("var monitorSnap by remember").substringBefore("// ① 第一行")
        assertTrue(eff.contains("LaunchedEffect(open)") && eff.contains("if (!open) return@LaunchedEffect"))
        assertTrue(eff.contains("Dispatchers.IO") && eff.contains("PerfSampler()") && eff.contains("getMemoryInfo"))
        assertTrue(eff.contains("delay(DrawerMonitor.SAMPLE_MS)"))
        // 点监控卡 → 设置 › 性能与资源；ChatScreen 传模型 / 生成状态
        val cs = src("ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("onMonitor = { leaveViaDrawer(onOpenPerformance) }"))
        assertTrue(cs.contains("monitorReady = ui.readyModel?.displayName") && cs.contains("monitorGenerating = ui.isGenerating"))
        assertTrue(src("ui/MainActivity.kt").contains("onOpenPerformance = { push(Route.PERFORMANCE) }"))
        // 原「我」入口（上下文 · 记忆 · 知识库）仍在设置首页
        val settings = src("ui/settings/SettingsScreens.kt")
        assertTrue(settings.contains("NavItem(ContextMemoryText.NAV, ContextMemoryText.NAV_SUB, IrisIcons.Memory) { onOpen(SettingsPage.MEMORY) }"))
        assertTrue(src("ui/MainActivity.kt").contains("SettingsPage.MEMORY -> Route.MEMORY"))
    }

    // ---- 2 纯色 ----
    @Test fun solidAccents() {
        assertEquals(0xFF5B6FF5L, DrawerBento.accentSolid(0xFF0D84FFL, dark = false))
        assertEquals(DrawerBento.ACCENT_DARK, DrawerBento.accentSolid(0xFF3482FFL, dark = true))
        assertEquals(0xFFC93D72L, DrawerBento.accentSolid(0xFFC93D72L, dark = false))
        // 夜间白字对比度 ≥ 4.5；浅色品牌色 ≥ 3（大字 / 粗体）
        assertTrue(DrawerBento.contrast(0xFFFFFFFFL, DrawerBento.ACCENT_DARK) >= 4.5)
        assertTrue(DrawerBento.contrast(0xFFFFFFFFL, DrawerBento.ACCENT_LIGHT) >= 3.0)
        val bento = src("ui/chat/BentoDrawer.kt")
        assertFalse(bento.contains("Gradient(")); assertFalse(bento.contains("Brush"))
        assertFalse(drawer.contains("Gradient("))
        // 悬浮球 / 档位滑条 / 文件卡片 不再渐变
        val fl = src("floating/FloatingService.kt")
        assertFalse(fl.contains("GRADIENT_START")); assertTrue(fl.contains("setColor(com.iris.localai.ui.splash.IridisBrand.MARK.toInt())"))
        assertFalse(src("ui/components/TierSlider.kt").contains("horizontalGradient"))
        assertFalse(src("ui/files/CardStackFileView.kt").contains("linearGradient"))
        // 品牌标志本身保留渐变
        assertTrue(res("drawable/ic_iris_mark_lm.xml").contains("#FF1FA8E8"))
        assertTrue(res("drawable/iridis_wordmark_accent.xml").contains("#FF1FA8E8"))
        assertTrue(src("ui/splash/IridisSplash.kt").contains("Brush.linearGradient"))
    }

    // ---- 3 开屏开关 ----
    @Test fun splashSwitch() {
        assertTrue(AppSettings().splashAnimation)
        assertFalse(UpdateNotes.playSplash(settingOn = false, freshStart = true) { error("关掉时不该占用开屏名额") })
        assertFalse(UpdateNotes.playSplash(settingOn = true, freshStart = false) { error("非冷启动不占") })
        assertTrue(UpdateNotes.playSplash(settingOn = true, freshStart = true) { true })
        assertFalse(UpdateNotes.playSplash(settingOn = true, freshStart = true) { false })
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("UpdateNotes.playSplash(container.settings.current.splashAnimation, savedInstanceState == null)"))
        val settings = src("ui/settings/SettingsScreens.kt")
        assertTrue(settings.contains("R.string.splash351_title") && settings.contains("it.copy(splashAnimation = on)"))
    }

    // ---- 4 此次更新延后 ----
    @Test fun notesWaitForSplash() {
        assertTrue(UpdateNotes.AFTER_SPLASH_MS in 300L..500L)
        assertTrue(UpdateNotes.NO_SPLASH_MS >= UpdateNotes.AFTER_SPLASH_MS)
        assertEquals(UpdateNotes.AFTER_SPLASH_MS, UpdateNotes.notesDelayMs(true))
        assertEquals(UpdateNotes.NO_SPLASH_MS, UpdateNotes.notesDelayMs(false))
        assertFalse(UpdateNotes.notesMayCountdown(notesUp = true, splashShowing = true))
        assertTrue(UpdateNotes.notesMayCountdown(notesUp = true, splashShowing = false))
        assertFalse(UpdateNotes.notesMayCountdown(notesUp = false, splashShowing = false))
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("if (notesUp && notesGate)"))
        assertTrue(main.contains("val splashShowing = splash && !reduceMotion"))
        // 「此次更新」不再挡住开屏飞入
        assertTrue(main.contains("SplashHandoff.blocked = tourUp || crashText != null"))
        assertFalse(main.contains("tourUp || notesUp || crashText"))
    }

    // ---- 补充：聊天记录可滚动 + 滚动条 ----
    @Test fun historyScrollbar() {
        // 内容不超过视口不画
        assertNull(DrawerScrollbar.thumb(0, 0, 5, 300, 5, 600, 60f))
        // 100 行 × 60 px，视口 600：滑块 = 600 × 600 / 6000 = 60
        val top = DrawerScrollbar.thumb(0, 0, 10, 600, 100, 600, 28f)!!
        assertEquals(0f, top.top, 0.01f); assertEquals(60f, top.height, 0.01f)
        val end = DrawerScrollbar.thumb(90, 0, 10, 600, 100, 600, 28f)!!
        assertEquals(540f, end.top + 0f, 0.01f); assertEquals(600f, end.top + end.height, 0.01f)
        val mid = DrawerScrollbar.thumb(45, 0, 10, 600, 100, 600, 28f)!!
        assertEquals(270f, mid.top, 0.5f)
        // 很多行：滑块不小于最小值
        assertEquals(28f, DrawerScrollbar.thumb(0, 0, 10, 600, 10_000, 600, 28f)!!.height, 0.01f)
        // 拖滑条：顶 → 第 0 行，底 → 最后一行
        assertEquals(0, DrawerScrollbar.indexFor(0f, 600, 60f, 100))
        assertEquals(99, DrawerScrollbar.indexFor(600f, 600, 60f, 100))
        assertEquals(50, DrawerScrollbar.indexFor(300f, 600, 60f, 101))
        assertTrue(DrawerScrollbar.IDLE_ALPHA >= 0.5f && DrawerScrollbar.ACTIVE_ALPHA > DrawerScrollbar.IDLE_ALPHA)
        val d = drawer
        // 受限高度、裁边、嵌套滚动吃掉剩余位移、画滚动条（跟强调色）
        val box = d.substringAfter("val absorbLeftover").substringBefore("// 手指位置记在列表视口坐标里")
        assertTrue(box.contains(".weight(1f)") && box.contains(".clipToBounds()") && box.contains(".nestedScroll(absorbLeftover)"))
        assertTrue(box.contains("onPostScroll") && box.contains("onPostFling"))
        assertTrue(box.contains("val barColor = bento.accent"))
        assertTrue(d.contains("DrawerScrollbar.thumb(") && d.contains("drawRoundRect(\n                            barColor.copy(alpha = barAlpha)"))
        assertTrue(d.contains("LazyColumn(state = listState"))
    }
}
