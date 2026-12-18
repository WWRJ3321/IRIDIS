package com.iris.localai.ui

import com.iris.localai.data.AppSettings
import com.iris.localai.data.ModelOverrides
import com.iris.localai.ui.chat.DrawerNavTap
import com.iris.localai.ui.chat.LiveParams
import com.iris.localai.ui.chat.LiveParams.Param
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.6 第 2 包（3030602）：侧栏按钮按压只在胶囊上 + 每次点按都响应；下载页标签换行；模型菜单「即时参数」。 */
class V3030602Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun drawerTapRule() {
        assertTrue(DrawerNavTap.isTap(0f, 8f, released = true, inBounds = true))
        assertTrue(DrawerNavTap.isTap(8f, 8f, released = true, inBounds = true))
        assertFalse(DrawerNavTap.isTap(9f, 8f, released = true, inBounds = true))
        assertFalse(DrawerNavTap.isTap(0f, 8f, released = true, inBounds = false))
        assertFalse(DrawerNavTap.isTap(0f, 8f, released = false, inBounds = true))
        assertTrue(DrawerNavTap.PRESS_ON_PILL)
        assertEquals(0L, DrawerNavTap.DEBOUNCE_MS)
    }

    @Test fun drawerButtonSource() {
        val d = src("ui/chat/HistoryDrawer.kt")
        val btn = d.substringAfter("private fun DrawerNavButton(").substringBefore("/** 3.5.1 左上卡下面一条")
        // 列不再用 clickable（被抽屉拖动吃掉）；点按在 Initial 阶段自己判定（3.5.1 抽成 drawerTap）；按压只画在方块上
        assertFalse(btn.contains(".clickable("))
        assertTrue(btn.contains(".drawerTap(interaction"))
        assertTrue(btn.contains(".clip(BentoInnerShape).background(tile)\n            .drawerPress(interaction)"))
        assertTrue(btn.contains(".pressScale(interaction"))
        val tap = src("ui/chat/BentoDrawer.kt").substringAfter("internal fun Modifier.drawerTap(")
        assertTrue(tap.contains("PointerEventPass.Initial") && tap.contains("DrawerNavTap.isTap("))
        val cs = src("ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("drawer.snapTo(DrawerValue.Closed)"))
        assertTrue(cs.contains("onSettings = { leaveViaDrawer(onOpenSettings) }"))
        assertFalse(cs.contains("onSettings = { scope.launch { drawer.close() }; onOpenSettings() }"))
    }

    @Test fun downloadBadgesWrap() {
        val d = src("ui/models/DownloadModelsScreen.kt")
        val badges = d.substringAfter("private fun Badges(").substringBefore("private fun PrimaryButton(")
        assertTrue(badges.contains("FlowRow("))
        assertTrue(badges.contains("softWrap = false"))
        val online = d.substringAfter("private fun OnlineCard(").substringBefore("private fun RecDetailSheet(")
        assertTrue(online.contains("FlowRow("))
        assertTrue(d.contains("IrisDimens.space6"))
    }

    @Test fun liveParamsShown() {
        assertEquals(Param.values().toList() - Param.MIN_P, LiveParams.shown(remote = false)) // 3.7.3：Min-P 不再列
        assertEquals(listOf(Param.TEMPERATURE, Param.TOP_P), LiveParams.shown(remote = true))
        val lite = LiveParams.shown(remote = false, minP = false, repeatPenalty = false)
        assertFalse(Param.MIN_P in lite); assertFalse(Param.REPEAT_PENALTY in lite); assertTrue(Param.MAX_NEW in lite)
    }

    @Test fun liveParamsResetAndOverride() {
        val s = AppSettings(temperature = 1.5f, topP = 0.5f, topK = 7, minP = 0.2f, repeatPenalty = 1.4f, maxNewTokens = 512, contextLength = 8192, threads = 4)
        val r = LiveParams.reset(s)
        val d = AppSettings()
        assertEquals(d.temperature, r.temperature); assertEquals(d.topP, r.topP); assertEquals(d.topK, r.topK)
        assertEquals(d.minP, r.minP); assertEquals(d.repeatPenalty, r.repeatPenalty); assertEquals(d.maxNewTokens, r.maxNewTokens)
        // 其它设置（要重载的）不动
        assertEquals(8192, r.contextLength); assertEquals(4, r.threads)
        assertTrue(LiveParams.isDefault(r)); assertFalse(LiveParams.isDefault(s))
        assertFalse(LiveParams.overridden(null, LiveParams.REMOTE))
        assertFalse(LiveParams.overridden(ModelOverrides(contextLength = 2048), Param.values().toList()))
        assertTrue(LiveParams.overridden(ModelOverrides(topK = 20), Param.values().toList()))
        assertFalse(LiveParams.overridden(ModelOverrides(topK = 20), LiveParams.REMOTE))
    }

    /** 这几项都不在 loadSignature 里（改了不需要重载）。 */
    @Test fun liveParamsNeedNoReload() {
        val base = ModelOverrides().loadSignature()
        listOf(
            ModelOverrides(temperature = 1f), ModelOverrides(topP = 0.5f), ModelOverrides(topK = 3),
            ModelOverrides(minP = 0.1f), ModelOverrides(repeatPenalty = 1.3f), ModelOverrides(maxNewTokens = 300),
        ).forEach { assertEquals(base, it.loadSignature()) }
        assertTrue(base != ModelOverrides(contextLength = 2048).loadSignature())
        assertTrue(base != ModelOverrides(threads = 2).loadSignature())
        assertTrue(base != ModelOverrides(backend = "GPU").loadSignature())
        val sheet = src("ui/chat/LiveParamsSheet.kt")
        LiveParams.EXCLUDED_RELOAD_KEYS.forEach { assertFalse(it, sheet.contains("copy($it")) }
    }

    @Test fun menuWiring() {
        val t = src("ui/chat/ChatTopBar.kt")
        val i = t.indexOf("ModelMenuText.MODELS_AND_LOADING"); val j = t.indexOf("R.string.v336_live_params"); val k = t.indexOf("R.string.chat_41cb75")
        assertTrue(i in 0 until j && j < k)
        assertTrue(src("ui/chat/ChatScreen.kt").contains("LiveParamsSheet("))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$dir/strings.xml")
            listOf("v336_live_params", "v336_live_hint", "v336_live_override", "v336_live_remote", "b336_n3", "b336_n4").forEach { assertTrue("$dir $it", x.contains("name=\"$it\"")) }
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3030601) // 3.4.0：放宽
        val first = com.iris.localai.data.UpdateNotes.RELEASES.first { it.version == "3.3.6" }
        assertTrue(first.items.size >= 4)
        assertTrue(first.items.none { it.text.contains("FlowRow") || it.text.contains("Interaction") || it.text.contains("Top-P") })
        assertTrue(root("CHANGELOG.md").contains("3030602"))
    }
}
