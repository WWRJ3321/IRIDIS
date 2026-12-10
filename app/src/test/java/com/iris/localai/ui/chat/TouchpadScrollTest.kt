package com.iris.localai.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for the pure touchpad anchor-index mapping. */
class TouchpadScrollTest {

    @Test fun noUserMessagesReturnsMinusOne() {
        assertEquals(-1, touchpadAnchorIndex(0f, 0))
        assertEquals(-1, touchpadAnchorIndex(0.5f, 0))
        assertEquals(-1, touchpadAnchorIndex(1f, 0))
        assertEquals(-1, touchpadAnchorIndex(0f, -3))
    }

    @Test fun singleUserMessageAlwaysZero() {
        assertEquals(0, touchpadAnchorIndex(0f, 1))
        assertEquals(0, touchpadAnchorIndex(0.5f, 1))
        assertEquals(0, touchpadAnchorIndex(1f, 1))
    }

    @Test fun bottomMapsToOldest() {
        assertEquals(0, touchpadAnchorIndex(0f, 5))
    }

    @Test fun topMapsToNewest() {
        assertEquals(4, touchpadAnchorIndex(1f, 5))
    }

    @Test fun middleMapsToMiddle() {
        assertEquals(2, touchpadAnchorIndex(0.5f, 5))
    }

    @Test fun outOfRangeFracIsClamped() {
        assertEquals(0, touchpadAnchorIndex(-1f, 5))
        assertEquals(4, touchpadAnchorIndex(2f, 5))
    }

    @Test fun floatingPointBoundariesDoNotOvershoot() {
        // frac exactly 1.0 must land on the last index, not beyond it
        assertEquals(4, touchpadAnchorIndex(1.0f, 5))
        // frac just below 1.0 must not wrap to the last index early
        assertEquals(3, touchpadAnchorIndex(0.9999999f, 5))
    }
}