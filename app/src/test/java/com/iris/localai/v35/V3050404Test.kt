package com.iris.localai.v35

import com.iris.localai.ui.chat.AttachTrayStyle
import com.iris.localai.ui.chat.VoiceCapsule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.5.4 第 4 包：抽屉跟手、上滑取消不再过敏、分享文字进来（PR #33）。 */
class V3050404Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun traySettle() {
        assertTrue(AttachTrayStyle.settle(0.6f, 0f))
        assertFalse(AttachTrayStyle.settle(0.4f, 0f))
        assertTrue(AttachTrayStyle.settle(0.1f, 3f))   // 快速往上甩：开
        assertFalse(AttachTrayStyle.settle(0.9f, -3f)) // 快速往下甩：关
    }

    @Test fun trayFollowsFinger() {
        val s = src("ui/chat/ComposerAttachTray.kt")
        assertTrue(s.contains("frac.snapTo"))
        assertFalse(s.contains("visible = open"))
    }

    @Test fun cancelNeedsRealSlide() {
        val d = 3f
        assertTrue(VoiceCapsule.CANCEL_DRAG_DP >= 90f)
        assertFalse(VoiceCapsule.cancelArmed(60f * d, d))
    }

    @Test fun trayNeverNegative() { // RJ 00:19 闪退：弹簧冲过头 → 高度负数
        val s = src("ui/chat/ComposerAttachTray.kt")
        assertTrue(s.contains("updateBounds(0f, 1f)"))
        assertTrue(s.contains("coerceIn(0, p.height)"))
    }

    @Test fun noClipPill() {
        assertFalse(src("ui/chat/ChatScreen.kt").contains("ClipSuggestPill("))
    }

    @Test fun shareTextIn() {
        assertTrue(root("app/src/main/AndroidManifest.xml").contains("android.intent.action.SEND"))
    }
}
