package com.iris.localai.ui

import com.iris.localai.ui.chat.ActionIcons
import com.iris.localai.ui.chat.AttachToggleMotion
import com.iris.localai.ui.chat.DrawerNavText
import com.iris.localai.ui.chat.EmptyPick
import com.iris.localai.ui.chat.TextPick
import com.iris.localai.ui.chat.VoiceTapStyle
import com.iris.localai.ui.components.EdgeFade
import com.iris.localai.ui.components.FoldMotion
import com.iris.localai.ui.markdown.CodeWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.5（3030501）：界面 9 项——胶囊按钮、代码块限宽、操作行、思考折叠、删除全部对话位置、+/−、边缘渐隐、选择文本、语音单击全屏。 */
class V3030501Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    // 1 侧栏工具按钮：宽于高的胶囊
    @Test fun drawerPill() {
        assertTrue(DrawerNavText.PILL_MAX_WIDTH_DP > DrawerNavText.PILL_HEIGHT_DP)
        val d = src("ui/chat/HistoryDrawer.kt")
        assertFalse(d.contains("Modifier.size(IrisDimens.topBarControl).clip(IrisRadius.pillShape)"))
        assertTrue(d.contains("height(DrawerNavText.PILL_HEIGHT_DP.dp)"))
    }

    // 2 代码块宽度上限
    @Test fun codeBlockBounded() {
        assertEquals(300, CodeWidth.maxWidthPx(true, 300, 1080))
        assertEquals(1080, CodeWidth.maxWidthPx(false, Int.MAX_VALUE, 1080))
        assertEquals(0, CodeWidth.maxWidthPx(false, Int.MAX_VALUE, -1))
        val md = src("ui/markdown/MarkdownView.kt")
        assertTrue(md.contains("Modifier.boundedWidth().clipToBounds().clipDraw(shape).background(c.codeBackground)"))
        assertTrue(md.contains("clipToBounds().horizontalScroll(rememberScrollState())"))
    }

    // 3 操作行：36 dp、可换行
    @Test fun actionRowFits() {
        assertEquals(36, ActionIcons.BUTTON_DP)
        assertTrue(ActionIcons.rowWidthDp(4) <= 160) // 4 个按钮在 320 dp 小屏上留出一半给用时
        val m = src("ui/chat/MessageItem.kt")
        assertTrue(m.contains("androidx.compose.foundation.layout.FlowRow(modifier = Modifier.fillMaxWidth())"))
    }

    // 4 思考折叠：220 ms、长内容也有伸缩、不再 IntrinsicSize.Min
    @Test fun thinkingFold() {
        assertTrue(FoldMotion.THINK_MS in 200..250)
        assertEquals(0, FoldMotion.heightCapped(5000, 0f))
        assertEquals(5000, FoldMotion.heightCapped(5000, 1f))
        assertEquals(FoldMotion.TALL_PX / 2, FoldMotion.heightCapped(5000, 0.5f))
        assertEquals(50, FoldMotion.heightCapped(100, 0.5f))
        // 旧规则不变（智能体日志仍用）
        assertEquals(5000, FoldMotion.heightFor(5000, 0.5f))
        val m = src("ui/chat/MessageItem.kt")
        assertFalse(m.contains("top = IrisDimens.space4).height(IntrinsicSize.Min)"))
        assertTrue(m.contains("tweenMs = com.iris.localai.ui.components.FoldMotion.THINK_MS"))
    }

    // 5 删除全部对话在存储空间页最底部
    @Test fun deleteAllMoved() {
        val home = src("ui/settings/SettingsScreens.kt")
        assertFalse(home.contains("R.string.settings_12ecbe), titleColor"))
        assertFalse(home.contains("confirmWipe"))
        val st = src("ui/settings/StoragePage.kt")
        val backup = st.indexOf("            BackupSection()\n")
        val wipe = st.indexOf("I18n.s(R.string.settings_12ecbe), titleColor = Iris.colors.danger")
        assertTrue(backup > 0 && wipe > backup)
        assertFalse(st.contains("R.string.settings_b7050e), titleColor"))
    }

    // 6 附件 + / −
    @Test fun plusMinus() {
        assertEquals(1f, AttachToggleMotion.plusAlpha(0f), 0f); assertEquals(0f, AttachToggleMotion.plusAlpha(1f), 0f)
        assertEquals(1f, AttachToggleMotion.minusAlpha(1f), 0f)
        assertEquals(90f, AttachToggleMotion.plusRotation(1f), 0f); assertEquals(0f, AttachToggleMotion.minusRotation(1f), 0f)
        assertEquals(0f, AttachToggleMotion.blurDp(0f), 0f); assertEquals(0f, AttachToggleMotion.blurDp(1f), 0f)
        assertEquals(AttachToggleMotion.MAX_BLUR_DP, AttachToggleMotion.blurDp(0.5f), 1e-4f)
        assertTrue(AttachToggleMotion.MAX_BLUR_DP <= 3f)
        assertTrue(AttachToggleMotion.blurSupported(31)); assertFalse(AttachToggleMotion.blurSupported(30))
        assertTrue(AttachToggleMotion.DURATION_MS in 180..260)
        assertFalse(AttachToggleMotion.nextOpen(true, 1000, 0))       // 开着 → 关
        assertTrue(AttachToggleMotion.nextOpen(false, 1000, 0))       // 关着 → 开
        assertFalse(AttachToggleMotion.nextOpen(false, 1100, 1000))   // 刚点外面关掉，不立刻重开
        assertTrue(AttachToggleMotion.nextOpen(false, 2000, 1000))
        assertTrue(src("ui/chat/Composer.kt").contains("AttachToggleButton("))
    }

    // 7 边缘渐隐
    @Test fun edgeFade() {
        val s = EdgeFade.stops(1000f, 100f, 200f)
        for (i in 1 until s.size) assertTrue(s[i] >= s[i - 1])
        assertEquals(0.1f, s[2], 1e-5f); assertEquals(0.8f, s[3], 1e-5f)
        assertEquals(0f, EdgeFade.alphaAt(0f, s), 0f)
        assertEquals(1f, EdgeFade.alphaAt(0.5f, s), 0f)
        assertEquals(0f, EdgeFade.alphaAt(1f, s), 0f)
        assertEquals(EdgeFade.EASE_ALPHA, EdgeFade.alphaAt(s[1], s), 1e-5f)
        // 太矮时两区按比例压缩不交叉
        val t = EdgeFade.stops(100f, 100f, 100f)
        assertTrue(t[2] <= t[3])
        assertTrue(EdgeFade.blurOn(31, streaming = false))
        assertFalse(EdgeFade.blurOn(31, streaming = true))
        assertFalse(EdgeFade.blurOn(30, streaming = false))
        assertTrue(EdgeFade.BLUR_DP <= 4f)
        assertTrue(src("ui/chat/ChatScreen.kt").contains(".chatEdgeFade({ topBarHeight }, { composerHeight }, { streamingNow })"))
        assertTrue(src("ui/components/EdgeFade.kt").contains("BlendMode.DstIn"))
    }

    // 8 选择文本
    @Test fun selectText() {
        val txt = "你好 world 😀👍🏽 end"
        assertEquals(3 until 8, TextPick.wordRange(txt, 5))       // world
        val e = txt.indexOf("😀")
        val r = TextPick.wordRange(txt, e)
        assertTrue(r.first <= e && r.last >= e + 1)               // emoji 整个选中，不拆代理对
        val thumb = txt.indexOf("👍")
        val g = TextPick.graphemeAt(txt, thumb)
        assertEquals(thumb, g.first)
        assertTrue(g.last + 1 >= thumb + 2)
        assertTrue(TextPick.wordRange(txt, 2).count() >= 1)       // 空白处选一个字符
        assertTrue(TextPick.wordRange("", 0).isEmpty())
        assertEquals(3 to 20, TextPick.extend(3 until 8, 20))
        assertEquals(1 to 8, TextPick.extend(3 until 8, 1))
        assertEquals(4 to 5, TextPick.moveStart(9, 5))
        assertEquals(4 to 5, TextPick.moveEnd(4, 0, 10))
        assertEquals(4 to 10, TextPick.moveEnd(4, 99, 10))
        // 边缘自动滚动
        assertEquals(0f, TextPick.edgeSpeed(500f, 1000f, 100f, 20f), 0f)
        assertTrue(TextPick.edgeSpeed(10f, 1000f, 100f, 20f) < 0f)
        assertTrue(TextPick.edgeSpeed(990f, 1000f, 100f, 20f) > 0f)
        assertEquals(20f, TextPick.edgeSpeed(1000f, 1000f, 100f, 20f), 1e-4f)
        assertTrue(TextPick.edgeSpeed(995f, 1000f, 100f, 20f) > TextPick.edgeSpeed(950f, 1000f, 100f, 20f))
        // 列表内长按 emoji：空选区自动全选（1 秒内一次）
        assertTrue(EmptyPick.autoSelectAll(hasCopy = false, hasSelectAll = true, nowMs = 5000, lastMs = 0))
        assertFalse(EmptyPick.autoSelectAll(hasCopy = true, hasSelectAll = true, nowMs = 5000, lastMs = 0))
        assertFalse(EmptyPick.autoSelectAll(hasCopy = false, hasSelectAll = false, nowMs = 5000, lastMs = 0))
        assertFalse(EmptyPick.autoSelectAll(hasCopy = false, hasSelectAll = true, nowMs = 5500, lastMs = 5000))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("SelectTextPage(t, selActions"))
        assertTrue(src("ui/chat/MessageItem.kt").contains("R.string.sel335_title"))
    }

    // 9 语音胶囊单击直接全屏
    @Test fun voiceTapFullScreen() {
        assertFalse(VoiceTapStyle.TAP_OPENS_BAR)
        assertFalse(VoiceTapStyle.bar(VoiceTapStyle.Entry.CAPSULE_TAP))
        assertFalse(VoiceTapStyle.bar(VoiceTapStyle.Entry.SHORTCUT))
        val chat = src("ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("voiceBarOpenedAt = 0L"))
        assertTrue(chat.contains("voiceThrow.pending = true"))
        assertTrue(chat.contains("VoiceOverlay(")) // 对话条代码仍在（bar 参数保留）
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(g.contains("versionCode = 3030501")); assertTrue(g.contains("versionName = \"3.3.5\""))
        val first = com.iris.localai.data.UpdateNotes.RELEASES.first()
        assertEquals("3.3.5", first.version)
        assertTrue(first.items.size >= 6)
        assertTrue(first.items.none { it.text.contains("未测试") || it.text.contains("Compose") || it.text.contains("API") })
        assertTrue(root("CHANGELOG.md").contains("## 3.3.5"))
    }
}
