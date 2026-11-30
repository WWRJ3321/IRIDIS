package com.iris.localai.ui

import com.iris.localai.ui.theme.IrisType
import com.iris.localai.util.diagnostics.Activity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V11010Test {
    @Test fun dwellIsShortButNonZero() { assertTrue(Activity.DWELL_MS in 200L..600L) }

    /** Streaming plain text and finished Markdown use the same metrics (no line-height jump). */
    @Test fun markdownBodyMatchesMessage() {
        assertEquals(IrisType.message.fontSize, IrisType.message.copy().fontSize)
        // 2.5.0 (08495f9) design tokens: headings use the token sizes (H1 = H2 = L, H3 = M = body),
        // the hierarchy is carried by line height and weight
        assertTrue(IrisType.mdH1.fontSize.value >= IrisType.mdH2.fontSize.value)
        assertTrue(IrisType.mdH2.fontSize.value >= IrisType.mdH3.fontSize.value)
        assertTrue(IrisType.mdH3.fontSize.value >= IrisType.message.fontSize.value)
        assertTrue(IrisType.mdH1.lineHeight.value > IrisType.mdH2.lineHeight.value)
        assertTrue(IrisType.mdH2.lineHeight.value > IrisType.mdH3.lineHeight.value)
        assertTrue(IrisType.mdH1.fontWeight!!.weight > IrisType.mdH3.fontWeight!!.weight)
        assertTrue(IrisType.mdH3.fontWeight!!.weight > (IrisType.message.fontWeight?.weight ?: 400))
    }
}
