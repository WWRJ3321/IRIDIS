package com.iris.localai.ui.chat

/**
 * 3.6.1（RJ 12-13 计划「动态主页 LOGO、动态打字机效果」）的纯逻辑（单测）。
 *
 * 标志：出现时从 [BLOOM_FROM_SCALE] 转着长到原大（开屏交接飞过来的那次不长，免得两段动画叠在一起），
 * 之后轻轻上下浮 [FLOAT_CYCLES] 次就停（不常驻跑帧，省电）；点一下压扁再弹起。
 * 问候：一个字一个字打出来，标点后多停一下，末尾光标闪 [CARET_BLINKS] 下后消失。系统关动画时直接整句显示。
 */
internal object HomeMotion {
    const val BLOOM_FROM_SCALE = 0.72f
    const val BLOOM_FROM_DEG = -40f
    const val FLOAT_DP = 3f
    const val FLOAT_PERIOD_MS = 1600
    const val FLOAT_CYCLES = 2
    const val SQUISH = 0.86f

    const val CHAR_MS = 55L
    const val PUNCT_PAUSE_MS = 160L
    const val START_DELAY_MS = 220L
    const val CARET_BLINK_MS = 420L
    const val CARET_BLINKS = 3

    private const val PUNCT = "，。！？、,.!?…~～：:；;"

    /** 打字开始后 [elapsedMs] 毫秒时该露出几个字。 */
    fun visible(text: String, elapsedMs: Long): Int {
        var t = elapsedMs - START_DELAY_MS
        if (t < 0) return 0
        var n = 0
        while (n < text.length) {
            val cost = CHAR_MS + if (n > 0 && text[n - 1] in PUNCT) PUNCT_PAUSE_MS else 0L
            if (t < cost) break
            t -= cost
            n++
        }
        return n
    }

    /** 整句打完要多久。 */
    fun duration(text: String): Long {
        var d = START_DELAY_MS
        for (i in text.indices) d += CHAR_MS + if (i > 0 && text[i - 1] in PUNCT) PUNCT_PAUSE_MS else 0L
        return d
    }

    /** 光标在不在：打字时常亮；打完后闪 [CARET_BLINKS] 下，之后不再显示。 */
    fun caret(text: String, elapsedMs: Long): Boolean {
        val d = duration(text)
        if (elapsedMs < d) return true
        val after = elapsedMs - d
        if (after >= CARET_BLINK_MS * 2 * CARET_BLINKS) return false
        return (after / CARET_BLINK_MS) % 2L == 1L
    }
}
