package com.iris.localai.v35

import com.iris.localai.data.ConversationSummary
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.DrawerListMotion
import com.iris.localai.ui.chat.IncognitoRule
import com.iris.localai.ui.chat.MenuCapsule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.5.2 第 1 包（3050201）：A 更新说明拆分（3.5.1 / 3.5.2 各 ≤ 5 条）、B I-048 ☰ 下拉胶囊 + 无痕模式、
 * C I-049 续 侧栏聊天记录快速滑动时不再淡入 / 空白。测试 classpath 没有 Compose：查纯函数与源码接线。
 */
class V3050201Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun res(p: String) = root("app/src/main/res/$p")
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private val drawer get() = src("ui/chat/HistoryDrawer.kt")
    private fun s(id: String, t: Long, title: String = id) = ConversationSummary(id, title, t)

    // ---- A 版本号与更新说明拆分 ----
    @Test fun version() {
        val g = root("app/build.gradle.kts")
        // 3.5.3 起版本号继续往上走（V3050301Test 管当前版本）
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3050201)
        val v = UpdateNotes.RELEASES.map { it.version }
        assertEquals(v.indexOf("3.5.2") + 1, v.indexOf("3.5.1"))
        assertEquals("3.5.2", UpdateNotes.find("3.5.2-full")!!.version)
    }

    @Test fun notesSplit() {
        val n352 = UpdateNotes.RELEASES.first { it.version == "3.5.2" }
        val n351 = UpdateNotes.RELEASES.first { it.version == "3.5.1" }
        // 白话每版不超过 5 条，全部有 6 语言资源
        assertTrue(n352.items.size in 1..5); assertTrue(n351.items.size in 1..5)
        assertTrue((n352.items + n351.items).all { it.res != 0 })
        val t352 = n352.items.joinToString("\n") { it.text }
        val t351 = n351.items.joinToString("\n") { it.text }
        // 3.5.2：6 种语言、日期跳字、回收站原地切换、监控卡变窄、按钮跟主题色、侧栏（滑动）、胶囊 + 无痕
        for (w in listOf("6 种语言", "日期", "回收站", "更小巧", "主题配色", "侧边栏", "快速滑动", "无痕", "胶囊")) assertTrue(w, t352.contains(w))
        // 3.5.1：便当格、标志渐变、鸢尾花、监控卡、开屏开关、更新弹窗延后、滚动条
        for (w in listOf("圆角卡片", "渐变", "鸢尾花", "监控", "关掉开屏动画", "此次更新", "滚动条")) assertTrue(w, t351.contains(w))
        // 挪走的不再留在 3.5.1
        for (w in listOf("印地语", "数字会跟着跳", "回收站不再", "主题配色", "不再卡", "纯色")) assertFalse(w, t351.contains(w))
        // 同一条不在两版里重复
        assertTrue(n352.items.map { it.res }.intersect(n351.items.map { it.res }.toSet()).isEmpty())
        for (t in listOf(t352, t351)) assertFalse(t.contains("未真机") || t.contains("未测试") || t.contains("dp") || t.contains("animateItem"))
        for (d in langs) for (k in listOf("b352_n1", "b352_n2", "b351_n10", "b351_n11"))
            assertTrue("$d $k", res("$d/strings.xml").contains("name=\"$k\""))
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.5.2") in 0 until ch.indexOf("## 3.5.1"))
        assertTrue(ch.contains("3.5.2 第 1 包（3050201）"))
        val head352 = ch.substringAfter("## 3.5.2\n").substringBefore("###")
        val head351 = ch.substringAfter("## 3.5.1\n").substringBefore("###")
        assertEquals(5, head352.lines().count { it.startsWith("- ") })
        assertEquals(5, head351.lines().count { it.startsWith("- ") })
    }

    // ---- B 胶囊：纯逻辑 ----
    @Test fun recentThree() {
        val list = listOf(s("a", 10), s("b", 50), s("cur", 99), s("c", 30), s("d", 40), s("e", 5))
        assertEquals(listOf("b", "d", "c"), MenuCapsule.recent(list, "cur").map { it.id })
        assertEquals(listOf("b", "d"), MenuCapsule.recent(list.take(2) + s("d", 40), null).map { it.id }.take(2))
        assertTrue(MenuCapsule.recent(listOf(s("cur", 1)), "cur").isEmpty())
        assertEquals(3, MenuCapsule.MAX_RECENT)
    }

    @Test fun entriesAndGreyOut() {
        val r = listOf(s("x", 2, "X"), s("y", 1, "Y"))
        val e = MenuCapsule.entries(r, hasCurrent = true, incognito = false, busy = false)
        assertEquals(
            listOf(MenuCapsule.Kind.RECENT, MenuCapsule.Kind.RECENT, MenuCapsule.Kind.INCOGNITO, MenuCapsule.Kind.EXPORT, MenuCapsule.Kind.RENAME, MenuCapsule.Kind.DELETE),
            e.map { it.kind },
        )
        assertTrue(e.all { it.enabled })
        assertEquals("x", e[0].id)
        // 没有当前对话：③④⑤ 置灰，① ② 照常
        val none = MenuCapsule.entries(r, hasCurrent = false, incognito = false, busy = false)
        assertEquals(listOf(true, true, true, false, false, false), none.map { it.enabled })
        // 回复进行中不能新开无痕；已在无痕时随时能关
        assertFalse(MenuCapsule.entries(emptyList(), true, incognito = false, busy = true).first { it.kind == MenuCapsule.Kind.INCOGNITO }.enabled)
        assertTrue(MenuCapsule.entries(emptyList(), true, incognito = true, busy = true).first { it.kind == MenuCapsule.Kind.INCOGNITO }.enabled)
    }

    @Test fun gestureRules() {
        val slop = 8f
        // 往下拖出胶囊：竖向超 slop 且以向下为主
        assertTrue(MenuCapsule.opensByDrag(2f, 12f, slop))
        assertFalse(MenuCapsule.opensByDrag(20f, 12f, slop))
        assertFalse(MenuCapsule.opensByDrag(0f, 5f, slop))
        assertFalse(MenuCapsule.opensByDrag(0f, -20f, slop))
        // 横向 / 向上：放弃；没动：继续等（点按或长按）
        assertTrue(MenuCapsule.abandons(20f, 2f, slop)); assertTrue(MenuCapsule.abandons(0f, -12f, slop))
        assertFalse(MenuCapsule.abandons(1f, 1f, slop)); assertFalse(MenuCapsule.abandons(1f, 12f, slop))
        // 滑过哪行：可用行返回下标，置灰行 / 行外 / 胶囊外返回 -1
        val tops = floatArrayOf(100f, 148f, 196f); val bottoms = floatArrayOf(148f, 196f, 244f)
        val en = booleanArrayOf(true, false, true)
        assertEquals(0, MenuCapsule.hit(50f, 120f, 10f, 246f, tops, bottoms, en))
        assertEquals(-1, MenuCapsule.hit(50f, 150f, 10f, 246f, tops, bottoms, en))
        assertEquals(2, MenuCapsule.hit(50f, 243f, 10f, 246f, tops, bottoms, en))
        assertEquals(-1, MenuCapsule.hit(50f, 300f, 10f, 246f, tops, bottoms, en))
        assertEquals(-1, MenuCapsule.hit(5f, 120f, 10f, 246f, tops, bottoms, en))
        // 松手：在行上执行；从没碰过行 → 留着变点选；碰过又移开 → 收起
        assertEquals(MenuCapsule.Release.EXECUTE, MenuCapsule.onRelease(1, true))
        assertEquals(MenuCapsule.Release.STAY_OPEN, MenuCapsule.onRelease(-1, false))
        assertEquals(MenuCapsule.Release.CLOSE, MenuCapsule.onRelease(-1, true))
        // 竖向胶囊：两头半圆
        assertEquals(MenuCapsule.PAD_DP + MenuCapsule.ROW_DP / 2, MenuCapsule.RADIUS_DP)
        assertTrue(MenuCapsule.START_SCALE_Y < 1f && MenuCapsule.DIM_DARK > MenuCapsule.DIM_LIGHT)
    }

    @Test fun incognitoRule() {
        assertTrue(IncognitoRule.blocksSave("a", "a"))
        assertFalse(IncognitoRule.blocksSave("a", "b")); assertFalse(IncognitoRule.blocksSave("a", null))
        assertTrue(IncognitoRule.isOn("a", "a")); assertFalse(IncognitoRule.isOn(null, "a")); assertFalse(IncognitoRule.isOn("a", "b"))
    }

    // ---- B 胶囊：源码接线 ----
    @Test fun capsuleWiring() {
        val chat = src("ui/chat/ChatScreen.kt")
        val ui = src("ui/chat/MenuCapsule.kt")
        val vm = src("ui/chat/ChatViewModel.kt")
        // ☰：点一下仍开侧栏，长按 / 下拖开胶囊
        assertFalse(chat.contains("HomeItem.MENU -> FloatingIconButton"))
        val menu = chat.substringAfter("HomeItem.MENU -> MenuCapsuleButton(").substringBefore("HomeItem.MODEL ->")
        assertTrue(menu.contains("onTap = { hideKeyboard(); scope.launch { drawer.open() } }"))
        assertTrue(menu.contains("onPick = pickCapsule") && menu.contains("TourId.MENU"))
        for (k in listOf("vm.open(it)", "vm.startIncognito()", "vm.stopIncognito()", "vm.exportCurrent()", "capsuleRename = true", "capsuleDelete = true")) assertTrue(k, chat.contains(k))
        assertTrue(chat.contains("MenuCapsuleOverlay(capsule, capsuleEntries, incognito, onPick = pickCapsule)"))
        assertTrue(chat.contains("MenuCapsule.recent(summaries, ui.conversation.id)"))
        assertTrue(chat.contains("hasCurrent = ui.conversation.messages.isNotEmpty()"))
        assertTrue(chat.contains("IncognitoBadge(") && chat.contains("R.string.cap352_delete_msg") && chat.contains("onConfirm = { vm.delete(conv.id) }"))
        // 手势：长按超时 / 下拖 → 震动 + 打开；滑过高亮轻震；松手按 onRelease
        assertTrue(ui.contains("viewConfiguration.longPressTimeoutMillis") && ui.contains("MenuCapsule.opensByDrag("))
        assertTrue(ui.contains("FeedbackEvent.LONG_PRESS") && ui.contains("FeedbackEvent.TICK"))
        assertTrue(ui.contains("MenuCapsule.onRelease("))
        // 浮层：压暗、点外面收起、返回键收起、关动画直接出现、弹性展开、跟主题色
        assertTrue(ui.contains("MenuCapsule.DIM_DARK") && ui.contains("state.close()"))
        assertTrue(ui.contains("BackHandler(enabled = state.open)"))
        assertTrue(ui.contains("if (reduce) p.snapTo(target)") && ui.contains("IrisMotion.Bouncy.float()"))
        assertTrue(ui.contains("bentoColors()") && ui.contains("AccentFill.onWhite("))
        assertFalse(ui.contains("tween(") || ui.contains("durationMillis"))
        // 无痕：两道保存口都挡；切走 / 新对话 / 删除先丢弃；有内容时提示
        assertEquals(2, Regex("IncognitoRule\\.blocksSave\\(").findAll(vm).count())
        assertTrue(vm.contains("if (leaveIncognito { newChat() }) return"))
        assertTrue(vm.contains("if (id != incognitoId.value && leaveIncognito { open(id) }) return"))
        assertTrue(vm.contains("if (id == incognitoId.value) { leaveIncognito(quiet = true) {}; return@launch }"))
        assertTrue(vm.contains("R.string.cap352_incog_dropped") && vm.contains("R.string.cap352_incog_started"))
        assertTrue(vm.contains("fun exportCurrent("))
        for (d in langs) {
            val x = res("$d/strings.xml")
            for (k in listOf("cap352_title", "cap352_incog_on", "cap352_incog_off", "cap352_export", "cap352_rename", "cap352_delete",
                "cap352_delete_title", "cap352_delete_msg", "cap352_delete_incog_msg", "cap352_badge", "cap352_incog_started",
                "cap352_incog_dropped", "cap352_close_title", "cap352_close_msg", "cap352_close")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }

    // ---- C 滑动中的行不带透明度动画 ----
    @Test fun listRowsHaveNoAlphaAnimationWhileScrolling() {
        assertFalse(DrawerListMotion.FADE_ITEMS)
        assertTrue(DrawerListMotion.PLACEMENT)
        val d = drawer
        // 聊天记录与回收站两个列表的 animateItem 都关掉淡入 / 淡出，只留位移
        val calls = Regex("animateItem\\(([^)]*\\([^)]*\\)[^)]*)*[^)]*\\)").findAll(d).map { it.value }.toList()
        assertEquals(2, calls.size)
        for (c in calls) {
            assertTrue(c, Regex("fadeInSpec\\s*=\\s*null").containsMatchIn(c))
            assertTrue(c, Regex("fadeOutSpec\\s*=\\s*null").containsMatchIn(c))
            assertTrue(c, c.contains("placementSpec = IrisMotion.Gentle.offset()"))
        }
        // 每行（对话行 / 分组标题 / 回收站行）里没有出现动画、没有按滚动改透明度
        val item = d.substringAfter("private fun ConversationItem(").substringBefore("/** 3.5.1 多选操作方块")
        assertFalse(item.contains("animateFloatAsState"))
        // 行里唯一的 AnimatedVisibility 是多选单选圈（selecting 切换时才动，滑动不触发）
        assertEquals(1, Regex("AnimatedVisibility\\(").findAll(item).count())
        assertTrue(Regex("AnimatedVisibility\\(\\s*selecting,").containsMatchIn(item))
        val list = d.substringAfter("LazyColumn(state = listState").substringBefore("// 拖动浮层")
        assertFalse(list.contains("AnimatedVisibility"))
        // 列表里唯一的透明度：拖动中的原行留空位（与滚动无关）
        assertEquals(listOf("alpha = if (dragging) 0f else 1f"), Regex("alpha = [^\\n]*").findAll(list).map { it.value.trim() }.toList())
        assertFalse(list.contains("isScrollInProgress"))
        val trash = d.substringAfter("private fun TrashList(")
        assertFalse(trash.contains("AnimatedVisibility") || trash.contains("fadeInSpec = IrisMotion"))
        // 分组标题同步直接画：普通 Text，不异步、不延迟
        val header = list.substringAfter("is DrawerEntry.Header -> Text(").substringBefore("is DrawerEntry.Hit")
        assertTrue(header.contains("e.label"))
        assertFalse(list.contains("produceState") || list.contains("LaunchedEffect") || list.contains("delay("))
        // key 稳定、contentType 设好
        assertTrue(list.contains("key = { _, it -> it.key }"))
        assertTrue(list.contains("contentType = { _, it -> when (it) { is DrawerEntry.Header -> 0; is DrawerEntry.Item -> 1; is DrawerEntry.Hit -> 2 } }"))
        assertTrue(trash.contains("key = { _, e -> \"t-\" + e.id }, contentType = { _, _ -> 2 }"))
        // 日期跳字：derivedStateOf 只在「日」变时重组这个小组件；侧栏主体不读 firstVisibleItemIndex
        val ticker = d.substringAfter("private fun DrawerDateTicker(").substringBefore("/**")
        assertTrue(ticker.contains("derivedStateOf { DrawerDates.topKey(days, state.firstVisibleItemIndex) }"))
        val body = d.substringAfter("val selAlpha by animateFloatAsState(").substringBefore("private fun ConversationItem(")
        // 唯一一处是搜索词变化时回到顶部（在 LaunchedEffect 里，不在组合里读）
        assertEquals(1, Regex("firstVisibleItemIndex").findAll(body).count())
        assertTrue(body.contains("LaunchedEffect(query) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }"))
    }
}
