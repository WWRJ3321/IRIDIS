package com.iris.localai.v35

import com.iris.localai.data.Format
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.DrawerBento
import com.iris.localai.ui.chat.DrawerDates
import com.iris.localai.ui.chat.DrawerMonitor
import com.iris.localai.ui.theme.AccentFill
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/**
 * 3.5.1 第 4 包（3050104）：I-044 标题旁日期跳字、I-045 回收站原地切换、I-046 监控卡紧凑 + 右卡一行、
 * I-047 按钮 / 卡片跟当前主题主色、I-049 侧栏打开 / 滑动不卡。
 */
class V3050104Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val drawer get() = src("ui/chat/HistoryDrawer.kt")
    private fun str(dir: String, key: String): String =
        Regex("name=\"$key\">([^<]*)<").find(res("$dir/strings.xml"))!!.groupValues[1]
    private val hk = ZoneId.of("Asia/Hong_Kong")
    private fun ts(y: Int, m: Int, d: Int, h: Int = 12) =
        java.time.LocalDateTime.of(y, m, d, h, 0).atZone(hk).toInstant().toEpochMilli()

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050104); assertTrue(Regex("versionName = \"(3\\.[567]\\.[0-9]|4\\.0\\.[0-9])").containsMatchIn(g)) // 3.5.2 起版本往上走
        // 3.5.2 拆分：第 4 包的白话条目挪到 3.5.2（侧栏减负并进 b352_n2）
        val r = UpdateNotes.RELEASES.first { it.version == "3.5.2" }
        assertEquals(5, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        val n = r.items.joinToString("\n") { it.text }
        assertTrue(n.contains("日期") && n.contains("回收站") && n.contains("主题") && n.contains("侧边栏"))
        assertFalse(n.contains("未真机") || n.contains("dp") || n.contains("重组") || n.contains("derivedState"))
        for (d in langs) for (k in listOf("b351_n7", "b351_n8", "b352_n2", "drawer352_search", "drawer352_new", "trash352_back", "trash352_on"))
            assertTrue("$d $k", res("$d/strings.xml").contains("name=\"$k\""))
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("3.5.1 第 4 包（3050104）"))
        assertTrue(ch.indexOf("3.5.1 第 4 包（3050104）") < ch.indexOf("3.5.1 第 3 包（3050103）"))
    }

    // ---- I-044 标题旁日期 ----
    @Test fun dayKeysAndLookup() {
        assertEquals(20261211, DrawerDates.dayKey(ts(2026, 12, 11), hk))
        assertEquals(20261211, DrawerDates.dayKey(ts(2026, 12, 11, 0), hk))
        // 标题行（0）取它下面那条；末尾的搜索命中（0）取前面那条
        val stamps = longArrayOf(0L, ts(2026, 12, 11), ts(2026, 12, 11), 0L, ts(2026, 12, 10), 0L, 0L)
        val k = DrawerDates.keysFor(stamps, hk)
        assertArrayEquals(intArrayOf(20261211, 20261211, 20261211, 20261210, 20261210, 20261210, 20261210), k)
        assertEquals(20261211, DrawerDates.topKey(k, 0))   // 列表在最顶：显示第一条的日期
        assertEquals(20261210, DrawerDates.topKey(k, 3))
        assertEquals(20261210, DrawerDates.topKey(k, 99))  // 越界夹住
        // 没有记录：不显示
        assertNull(DrawerDates.topKey(IntArray(0), 0))
        assertNull(DrawerDates.topKey(DrawerDates.keysFor(longArrayOf(0L), hk), 0))
        // 跨年
        assertEquals(20251231, DrawerDates.dayKey(ts(2025, 12, 31, 23), hk))
    }

    @Test fun dateFormatsPerLanguage() {
        assertEquals("12月11日", DrawerDates.format(20261211, "zh-CN", 2026))
        assertEquals("2025年12月11日", DrawerDates.format(20251211, "zh-CN", 2026))
        assertEquals("2025年12月11日", DrawerDates.format(20251211, "zh-TW", 2026))
        assertEquals("2025年12月11日", DrawerDates.format(20251211, "ja", 2026))
        assertEquals("Dec 11", DrawerDates.format(20261211, "en", 2026))
        assertEquals("Dec 11, 2025", DrawerDates.format(20251211, "en", 2026))
        val de = DrawerDates.format(20251211, "de", 2026)
        assertTrue(de, de.startsWith("11. ") && de.endsWith("2025"))
        val es = DrawerDates.format(20261211, "es", 2026)
        assertTrue(es, es.startsWith("11 ") && !es.contains("2026"))
        // 同一天的日期，只有变了的数字会滚：12月11日 → 12月10日 只有末位不同
        val a = DrawerDates.format(20261211, "zh-CN", 2026); val b = DrawerDates.format(20261210, "zh-CN", 2026)
        assertEquals(a.length, b.length); assertEquals(1, a.indices.count { a[it] != b[it] })
        // 6 种语言都有写法
        for (l in listOf("zh-CN", "zh-TW", "en", "ja", "de", "es")) assertTrue(l, DrawerDates.format(20251211, l, 2026).contains("2025"))
    }

    @Test fun headerShowsDateTicker() {
        val d = drawer
        val header = d.substringAfter("private fun HistoryHeader(").substringBefore("\n}\n")
        // 位置：标题 → 日期 → 回收站按钮
        assertTrue(header.indexOf("R.string.b351_history") < header.indexOf("date()"))
        assertTrue(header.indexOf("date()") < header.indexOf("IrisIcons.Trash"))
        val ticker = d.substringAfter("private fun DrawerDateTicker(").substringBefore("\n}\n")
        assertTrue(ticker.contains("derivedStateOf") && ticker.contains("DrawerDates.topKey(days, state.firstVisibleItemIndex)"))
        assertTrue(ticker.contains("val k = key ?: return"))           // 没记录不显示
        assertTrue(ticker.contains("RollingText(text"))                // 跳字
        // 回收站模式同样显示
        assertTrue(d.contains("if (trashMode) DrawerDateTicker(trashListState, trashDays) else DrawerDateTicker(listState, entryDays)"))
        // 不做竖胶囊 / 拖动跳转
        assertFalse(d.contains("DateCapsule") || d.contains("dateRail"))
    }

    // ---- I-045 回收站原地切换 ----
    @Test fun trashInPlace() {
        val d = drawer
        assertFalse(file("app/src/main/java/com/iris/localai/ui/chat/TrashSheet.kt").exists())
        assertFalse(d.contains("TrashSheet(") || d.contains("IrisSheet("))
        assertTrue(d.contains("onTrash = { trashMode = !trashMode }"))
        assertTrue(d.contains("if (trashMode) {\n                TrashList("))
        val list = d.substringAfter("private fun TrashList(").substringBefore("\n}\n")
        assertTrue(list.contains("onRestore(e.id)") && list.contains("onPurge(e.id)") && list.contains("R.string.chat_288f0c"))
        assertTrue(list.contains("R.string.chat_2b9512") && list.contains("R.string.chat_4a409f") && list.contains("TrashPolicy.daysLeft"))
        assertTrue(list.contains("key = { _, e -> \"t-\" + e.id }"))
        // 清空要确认
        assertTrue(d.contains("if (confirmEmpty) {") && d.contains("onConfirm = { onEmptyTrash() }"))
        // 按钮选中态：主题主色底、白图标；标题变「回收站」；返回键切回
        val header = d.substringAfter("private fun HistoryHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("if (trashMode) accent else tile") && header.contains("if (trashMode) Color.White"))
        assertTrue(header.contains("if (trashMode) I18n.s(R.string.chat_2896bd) else I18n.s(R.string.b351_history)"))
        assertTrue(d.contains("BackHandler(enabled = trashMode && !selecting) { trashMode = false }"))
        assertTrue(d.contains("LaunchedEffect(trashMode) { if (trashMode) selected = emptySet() }"))
    }

    // ---- I-046 监控卡紧凑、右卡一行 ----
    /** 粗估文字宽度（dp）：中日文 1 em，其余 0.62 em（偏保守）。 */
    private fun widthDp(text: String, sp: Float): Float = text.sumOf { ch -> if (ch.code >= 0x2E80) 1.0 else 0.62 }.toFloat() * sp

    @Test fun topRowFitsOneLine() {
        assertTrue(DrawerBento.MONITOR_WEIGHT < DrawerBento.SEARCH_WEIGHT)
        val sea = DrawerBento.topWidthDp(DrawerBento.TopCard.SEARCH)
        val mon = DrawerBento.topWidthDp(DrawerBento.TopCard.MONITOR)
        assertTrue(sea >= 140f && mon >= 110f)
        val inner = sea - 2 * DrawerBento.INNER_PAD_DP
        val newRoom = inner - DrawerBento.NEW_START_DP - DrawerBento.NEW_ICON_DP - 8 - 8
        val searchRoom = inner - DrawerBento.SEARCH_START_DP - DrawerBento.SEARCH_ICON_DP - 8 - 4
        for (d in langs) {
            val nw = widthDp(str(d, "drawer352_new"), 16f); val sw = widthDp(str(d, "drawer352_search"), 16f)
            assertTrue("$d 新对话 $nw > $newRoom", nw <= newRoom)
            assertTrue("$d 搜索 $sw > $searchRoom", sw <= searchRoom)
        }
        val d = drawer
        assertTrue(d.contains("FitText(short, style = IrisType.rowStrong"))
        assertTrue(d.contains("if (value.isEmpty()) com.iris.localai.ui.components.FitText(placeholder"))
        assertTrue(d.contains("placeholder = I18n.s(R.string.drawer352_search)"))
        // 读屏仍念完整「新对话」
        assertTrue(d.substringAfter("private fun NewChatBar(").substringBefore("\n}\n").contains("drawerTap(interaction, label"))
    }

    @Test fun monitorCompact() {
        val card = drawer.substringAfter("private fun MonitorCard(").substringBefore("\n}\n")
        val body = card.substringAfter("verticalArrangement = Arrangement.spacedBy(2.dp)")
        // 标题行之下只剩 3 行：CPU、内存、模型（「空闲 / 生成中」并入状态点与模型行）
        val lines = Regex("\n        (com\\.iris\\.localai\\.ui\\.components\\.FitText|Text)\\(").findAll(body).count()
        // 3.5.4（I-051）：去字，改两条进度条
        assertEquals(0, lines)
        assertEquals(2, Regex("MonitorBar\\(").findAll(body).count())
        assertFalse(body.contains("FitText(state"))
        assertTrue(card.contains("\$title · \$cpu · \$mem · \$modelLine · \$state")) // 读屏仍是完整读数
        assertTrue(DrawerMonitor.PAD_H_DP in 8..12)
    }

    // ---- I-047 跟当前主题主色 ----
    private fun paletteAccents(): List<Long> {
        val p = src("ui/theme/Palettes.kt") + src("ui/theme/Theme.kt")
        val hex = Regex("accent = (?:Color\\()?0x([0-9A-Fa-f]{8})").findAll(p).map { it.groupValues[1].toLong(16) }.toMutableList()
        Regex("HyperBlue(?:Light|Dark) = Color\\(0x([0-9A-Fa-f]{8})\\)").findAll(p).forEach { hex += it.groupValues[1].toLong(16) }
        return hex
    }

    /** HSB 色相（0..1），与 java.awt.Color.RGBtoHSB(...)[0] 同算法。 */
    private fun hue01(r: Int, g: Int, b: Int): Float {
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        if (max == 0 || max == min) return 0f
        val d = (max - min).toFloat()
        val rc = (max - r) / d; val gc = (max - g) / d; val bc = (max - b) / d
        var h = when (max) { r -> bc - gc; g -> 2f + rc - bc; else -> 4f + gc - rc } / 6f
        if (h < 0f) h += 1f
        return h
    }

    @Test fun accentFollowsTheme() {
        val accents = paletteAccents()
        assertTrue(accents.size >= 12)
        for (a in accents) {
            val f = AccentFill.onWhite(a)
            assertTrue(java.lang.Long.toHexString(a), AccentFill.contrast(0xFFFFFFFFL, f) >= 4.5)
            // 已够深的主色原样用；不够深的只同色相压深（各通道同比例），不换成别的颜色
            if (AccentFill.contrast(0xFFFFFFFFL, a) >= 4.5) assertEquals(a or 0xFF000000L, f)
            else {
                // 3.5.6：不用 java.awt.Color（Gradle 单测按 android.jar 编译，没有 java.awt；CI 报 Unresolved reference 'Color'）
                fun hue(c: Long) = hue01(((c shr 16) and 0xFF).toInt(), ((c shr 8) and 0xFF).toInt(), (c and 0xFF).toInt())
                val dh = kotlin.math.abs(hue(f) - hue(a)).let { minOf(it, 1f - it) }
                assertTrue(java.lang.Long.toHexString(a) + " hue " + dh, dh < 0.02f)
                assertTrue(AccentFill.contrast(0xFFFFFFFFL, AccentFill.darken(a, 0.0)) < 4.5)
            }
            assertEquals(f, DrawerBento.accentSolid(a, dark = false))
        }
        // 默认配色不再换成品牌色
        assertTrue(DrawerBento.accentSolid(0xFF0D84FFL, false) != 0xFF5B6FF5L)
        val bento = src("ui/chat/BentoDrawer.kt")
        assertFalse(bento.contains("IridisBrand") || bento.contains("ACCENT_LIGHT") || bento.contains("DEFAULT_ACCENTS"))
        assertTrue(bento.contains("accent = Color(DrawerBento.accentSolid(ac, dark))") && bento.contains("val ac = c.accent.toArgb()"))
        // 悬浮球跟主题主色、换配色即时生效
        val fl = src("floating/FloatingService.kt")
        assertTrue(fl.contains("AccentFill.onWhite(look().accent") && fl.contains("(b.background as? GradientDrawable)?.setColor(bubbleFill())"))
        assertFalse(fl.contains("IridisBrand.MARK"))
        // 档位滑条、文件卡片本来就取主题色
        assertTrue(src("ui/components/TierSlider.kt").contains("TierSliderStyle.fill(dark, c.accent)"))
        // 4.0.0 Beta1：卡片视图已删
        // 品牌色只留在开屏 / 标志里
        val main = File(file("app/src/main/java").path)
        val leaks = main.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") && !it.invariantSeparatorsPath.contains("/ui/splash/") && !it.invariantSeparatorsPath.contains("/ui/v4/") /* 4.0.0：V4 开屏也是品牌场景 */ }
            .filter { f -> f.readText().let { it.contains("IridisBrand.MARK") || it.contains("0xFF5B6FF5") } }.map { it.name }.toList()
        assertEquals(emptyList<String>(), leaks)
    }

    // ---- I-049 侧栏打开 / 滑动 ----
    @Test fun groupingBatchMatchesAndIsFast() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val stamps = LongArray(5000) { now - it * (day / 7) - 1000 }
        val g = Format.dateGrouper(now)
        for (t in stamps.toList().shuffled(java.util.Random(1)).take(400)) assertEquals(Format.dateGroup(t, now), g(t))
        // 基准（JVM，非真机）：5000 条的分组 + 每行日期一次算完；滑动时每帧只查表
        val t0 = System.nanoTime()
        repeat(3) { val gg = Format.dateGrouper(now); stamps.forEach { gg(it) }; DrawerDates.keysFor(stamps) }
        val build = (System.nanoTime() - t0) / 3 / 1_000_000.0
        val keys = DrawerDates.keysFor(stamps)
        val t1 = System.nanoTime()
        var sink = 0
        for (i in 0 until 200_000) sink += DrawerDates.topKey(keys, i % 5000) ?: 0
        val lookupNs = (System.nanoTime() - t1) / 200_000.0
        println("I-049 bench: build 5000 rows ${"%.1f".format(build)} ms, top-date lookup ${"%.0f".format(lookupNs)} ns/frame (sink $sink)")
        assertTrue("build $build ms", build < 1500)
        assertTrue("lookup $lookupNs ns", lookupNs < 20_000)
    }

    @Test fun drawerDoesLessWork() {
        val d = drawer
        val top = d.substringAfter("fun HistoryDrawer(").substringBefore("\n/** export format names")
        // 监控读数不再放在侧栏顶层（每 1.5 s 重组整个侧栏）；采样等抽屉停稳再开始
        assertFalse(top.contains("monitorSnap") || top.contains("PerfSampler"))
        val card = d.substringAfter("private fun MonitorCard(").substringBefore("val title = I18n.s(R.string.mon351_title)")
        assertTrue(card.indexOf("delay(DrawerMonitor.SETTLE_MS)") in 0 until card.indexOf("PerfSampler()"))
        assertTrue(DrawerMonitor.SETTLE_MS in 250L..500L)
        // 滚动中状态只在滚动条小组件里读；侧栏顶层不读 isScrollInProgress
        assertFalse(top.contains("isScrollInProgress"))
        assertTrue(d.substringAfter("private fun DrawerScrollbarOverlay(").contains("state.isScrollInProgress"))
        // 分组 / 每行日期只在数据变化时算（remember 的 key），用批量分组
        assertTrue(top.contains("val entries = remember(shown, query, hits)") && top.contains("val group = Format.dateGrouper()"))
        assertTrue(top.contains("val entryDays = remember(entries)"))
        assertFalse(top.contains("Format.dateGroup(it.updatedAt)"))
        // 稳定 key + contentType
        assertTrue(top.contains("key = { _, it -> it.key }") && top.contains("contentType = { _, it ->"))
        // 预加载：对话索引在 App 启动时读（不等打开侧栏）；侧栏直接用已在内存里的 StateFlow
        assertTrue(src("IrisApp.kt").contains("container.conversations.init()"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("val summaries by vm.summaries.collectAsStateWithLifecycle()"))
    }
}
