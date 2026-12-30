package com.iris.localai.v40

import com.iris.localai.data.DownloadSources
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.IncognitoBadgeSpec
import com.iris.localai.ui.chat.MenuCapsule
import com.iris.localai.ui.chat.MenuCapsule.Entry
import com.iris.localai.ui.chat.MenuCapsule.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.0 Beta4 第 6 包（4000024）：无痕标识变安静；☰ 胶囊灵敏度 / 动画 / 跟手；推荐去掉 Qwen3-VL。 */
class V4000024Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun ui(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)
    private val eps = 1e-4f

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000024)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        for (k in listOf("b408_n1", "b408_n2", "b408_n3", "b408_incog_short")) LANGS.forEach { l -> assertFalse("$l $k", value(l, k).isNullOrBlank()) }
        val texts = UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.map { it.text }
        for (k in listOf("b408_n1", "b408_n2", "b408_n3")) assertTrue(k, value("values", k) in texts)
        assertEquals("无痕", value("values", "b408_incog_short"))
    }

    // ---- 1 无痕标识
    @Test fun incognitoBadgeQuiet() {
        assertEquals(22, IncognitoBadgeSpec.HEIGHT_DP)
        assertEquals(14, IncognitoBadgeSpec.ICON_DP)
        assertEquals(8, IncognitoBadgeSpec.PAD_H_DP)
        assertEquals(2, IncognitoBadgeSpec.TOP_GAP_DP)
        val cap = ui("ui/chat/MenuCapsule.kt")
        val badge = cap.substringAfter("internal fun IncognitoBadge(")
        assertTrue(badge.contains(".glassSurface(CircleShape"))
        assertFalse("不再是实心强调色", badge.contains(".background(accent)") || badge.contains("Color.White"))
        assertTrue(badge.contains("c.textSecondary") && badge.contains("R.string.b408_incog_short"))
        assertTrue("长说明留给读屏", badge.contains("contentDescription = full") && badge.contains("R.string.cap352_badge"))
        assertTrue(badge.contains("onClick = onClose"))
        val chat = ui("ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("IncognitoBadge(Modifier.align(Alignment.CenterHorizontally).padding(top = IncognitoBadgeSpec.TOP_GAP_DP.dp))"))
        // 点一下仍走原来的确认逻辑
        assertTrue(chat.contains("if (ui.conversation.messages.isNotEmpty()) capsuleCloseIncognito = true else vm.stopIncognito()"))
    }

    // ---- 2a 灵敏度
    @Test fun sensitivity() {
        assertEquals(250L, MenuCapsule.LONG_PRESS_MS)
        assertEquals(0.5f, MenuCapsule.DRAG_SLOP_FACTOR, eps)
        val slop = 8f
        val ds = MenuCapsule.dragSlop(slop)
        assertEquals(4f, ds, eps)
        // 下拖 5px：原来（整 slop）不开，现在开
        assertFalse(MenuCapsule.opensByDrag(0f, 5f, slop)); assertTrue(MenuCapsule.opensByDrag(0f, 5f, ds))
        assertFalse(MenuCapsule.opensByDrag(0f, 3.9f, ds))
        // 以横向为主仍不算下拖；右拖开历史、向上放弃仍按整 slop
        assertFalse(MenuCapsule.opensByDrag(6f, 5f, ds))
        assertFalse(MenuCapsule.opensHistory(6f, 1f, slop)); assertTrue(MenuCapsule.opensHistory(9f, 1f, slop))
        assertFalse(MenuCapsule.abandons(0f, -5f, slop)); assertTrue(MenuCapsule.abandons(0f, -9f, slop))
        val cap = ui("ui/chat/MenuCapsule.kt")
        assertTrue(cap.contains("val lpt = MenuCapsule.LONG_PRESS_MS") && !cap.contains("longPressTimeoutMillis"))
        assertTrue(cap.contains("MenuCapsule.opensByDrag(d.x, d.y, dragSlop)") && cap.contains("MenuCapsule.opensHistory(d.x, d.y, slop)") && cap.contains("MenuCapsule.abandons(d.x, d.y, slop)"))
        assertTrue(cap.contains("FeedbackEvent.TICK"))
    }

    // ---- 2b 动画
    @Test fun animationCurves() {
        assertEquals(180, MenuCapsule.OPEN_MS)
        assertEquals(120, MenuCapsule.CLOSE_MS)
        assertEquals(0f, MenuCapsule.openEase(0f), eps); assertEquals(1f, MenuCapsule.openEase(1f), eps)
        assertEquals(0f, MenuCapsule.closeEase(0f), eps); assertEquals(1f, MenuCapsule.closeEase(1f), eps)
        // 单调、不超过 1（不回弹）；展开前快后慢（减速），收起前慢后快（加速）
        var prevO = 0f; var prevC = 0f
        for (i in 1..100) {
            val t = i / 100f
            val o = MenuCapsule.openEase(t); val c = MenuCapsule.closeEase(t)
            assertTrue(o >= prevO && o <= 1f + eps); assertTrue(c >= prevC && c <= 1f + eps)
            assertTrue("减速 $t", o >= t - eps); assertTrue("加速 $t", c <= t + eps)
            prevO = o; prevC = c
        }
        assertEquals(1f, MenuCapsule.openEase(2f), eps); assertEquals(0f, MenuCapsule.openEase(-1f), eps)
        val cap = ui("ui/chat/MenuCapsule.kt")
        assertFalse(cap.contains("IrisMotion.Bouncy"))
        assertTrue(cap.contains("tween(MenuCapsule.OPEN_MS, easing = Easing { MenuCapsule.openEase(it) })"))
        assertTrue(cap.contains("tween(MenuCapsule.CLOSE_MS, easing = Easing { MenuCapsule.closeEase(it) })"))
        assertTrue(cap.contains("if (reduce) p.snapTo(target)"))
        assertFalse("图标不再后 70% 才淡入", cap.contains("(p.value - 0.3f) / 0.7f"))
        assertTrue("内容钉在最终位置，外框长大时露出", cap.contains("IntOffset((leftRoot - g.left).roundToInt(), (topRoot - g.top).roundToInt())"))
        assertTrue(cap.contains("MenuCapsule.DIM_DARK"))
        assertTrue(cap.contains("MenuCapsule.contentHeightDp(entries)"))
    }

    // ---- 2c 跟手：按最终布局命中
    private val full = MenuCapsule.all(hasCurrent = true, incognito = false, busy = false)

    @Test fun finalLayout() {
        // 9 行（4 工具 + 5 对话），第 4 行上方一道分隔（1 + 4×2 = 9dp）
        assertEquals(9, MenuCapsule.DIVIDER_DP)
        assertEquals(4f, MenuCapsule.rowTopDp(full, 0), eps)
        assertEquals(4f + 3 * 44, MenuCapsule.rowTopDp(full, 3), eps)
        assertEquals(4f + 4 * 44 + 9, MenuCapsule.rowTopDp(full, 4), eps)
        assertEquals(4f + 8 * 44 + 9, MenuCapsule.rowTopDp(full, 8), eps)
        assertEquals(8f + 9 * 44 + 9, MenuCapsule.contentHeightDp(full), eps) // 413dp
        val noDiv = MenuCapsule.entries(true, false, false)
        assertEquals(8f + 5 * 44, MenuCapsule.contentHeightDp(noDiv), eps)
        assertEquals(4f + 2 * 44, MenuCapsule.rowTopDp(noDiv, 2), eps)
    }

    @Test fun hitUsesFinalLayout() {
        val dp = 2.5f; val left = 100f; val top = 300f
        fun yOf(i: Int, frac: Float = 0.5f) = top + (MenuCapsule.rowTopDp(full, i) + 44 * frac) * dp
        val cx = left + 26 * dp
        for (i in full.indices) assertEquals(i, MenuCapsule.hitLayout(cx, yOf(i), left, top, dp, full))
        // 行的上下边
        assertEquals(0, MenuCapsule.hitLayout(cx, top + 4 * dp, left, top, dp, full))
        assertEquals(-1, MenuCapsule.hitLayout(cx, top + 3.9f * dp, left, top, dp, full)) // 上内边距
        // 分隔线里不算行
        val divMid = top + (4 + 4 * 44 + 4.5f) * dp
        assertEquals(-1, MenuCapsule.hitLayout(cx, divMid, left, top, dp, full))
        // 竖条下面
        assertEquals(-1, MenuCapsule.hitLayout(cx, top + 420 * dp, left, top, dp, full))
        // 横向放宽：左右各 16dp 内算，超出不算
        val right = left + 52 * dp
        assertEquals(2, MenuCapsule.hitLayout(left - 15.9f * dp, yOf(2), left, top, dp, full))
        assertEquals(2, MenuCapsule.hitLayout(right + 16f * dp, yOf(2), left, top, dp, full))
        assertEquals(-1, MenuCapsule.hitLayout(left - 16.5f * dp, yOf(2), left, top, dp, full))
        assertEquals(-1, MenuCapsule.hitLayout(right + 17f * dp, yOf(2), left, top, dp, full))
        assertEquals(-1, MenuCapsule.hitLayout(left - 10 * dp, yOf(2), left, top, dp, full, xTolDp = 0))
        // 置灰行 → -1
        val empty = MenuCapsule.all(hasCurrent = false, incognito = false, busy = false)
        assertEquals(4, MenuCapsule.hitLayout(cx, yOf(4), left, top, dp, empty)) // 无痕可用
        assertEquals(-1, MenuCapsule.hitLayout(cx, yOf(5), left, top, dp, empty)) // 导出置灰
        // 没登记密度 / 空列表
        assertEquals(-1, MenuCapsule.hitLayout(cx, yOf(0), left, top, 0f, full))
        assertEquals(-1, MenuCapsule.hitLayout(cx, yOf(0), left, top, dp, emptyList()))
        assertEquals(16, MenuCapsule.X_TOLERANCE_DP)
    }

    @Test fun hoverWiring() {
        val cap = ui("ui/chat/MenuCapsule.kt")
        assertTrue(cap.contains("MenuCapsule.hitLayout(p.x, p.y, finalLeft(), finalTop(), dp, entries)"))
        assertFalse("不再用动画途中量到的行边界", cap.contains("state.rows[i] = it.boundsInRoot()") || cap.contains("internal val rows"))
        assertTrue(cap.contains("val leftRoot = state.finalLeft()") && cap.contains("val topRoot = state.finalTop()"))
        assertTrue(cap.contains("state.dp = 1.dp.toPx()"))
        assertTrue(cap.contains("if (now != before && now >= 0) haptic.perform(FeedbackEvent.TICK)"))
    }

    // ---- 3 推荐去掉 Qwen3-VL
    @Test fun qwenVlNotRecommended() {
        val all = RecommendedCatalog.ITEMS
        assertTrue(all.none { it.name.startsWith("Qwen3-VL") || it.id.contains("Qwen3-VL") })
        assertTrue(RecommendedCatalog.section(RecommendedCatalog.Section.CHAT).none { it.name.contains("Qwen3-VL") })
        assertFalse(ui("data/RecommendedCatalog.kt").contains("qwenVl("))
        // 之前去掉的仍不在；Qwen3.5 / Gemma 4 仍在
        assertTrue(all.none { it.name == "Qwen3 0.6B" || it.name == "Qwen3 1.7B" || it.name == "Nanbeige 4.2 3B" })
        assertTrue(all.any { it.name == "Qwen3.5 4B" } && all.any { it.name == "Gemma 4 E2B" })
        // 魔搭镜像表保留：搜索 / 手动下载仍能走魔搭
        for (s in listOf("2B", "4B", "8B")) assertTrue(DownloadSources.modelScopeFor("unsloth/Qwen3-VL-$s-Thinking-GGUF") != null)
    }
}
