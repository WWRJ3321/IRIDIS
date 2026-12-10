package com.iris.localai.ui.chat

// 3.4.4：输入框触摸板（实验）：长按输入框上下拖，快速跳到自己某条消息。

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisType

/**
 * Touchpad (experimental): map a vertical drag position within the composer to an index into
 * [userMessageIndices].
 *
 * Pure function, no Compose/Android dependencies, so it can be unit-tested directly.
 *
 * @param frac 0..1, 0 = bottom (oldest user message), 1 = top (newest user message).
 * @param total number of user messages in the conversation (>= 0).
 * @return index into the user-message list, or -1 when there are no user messages.
 */
fun touchpadAnchorIndex(frac: Float, total: Int): Int {
    if (total <= 0) return -1
    val clamped = frac.coerceIn(0f, 1f)
    return (clamped * (total - 1)).toInt().coerceIn(0, total - 1)
}

/**
 * Overlay indicator shown while dragging the touchpad.
 */
@Composable
fun TouchpadScrollIndicator(anchor: Int, total: Int) {
    if (total <= 0) return
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopEnd,
    ) {
        Text(
            text = "${anchor + 1} / $total",
            modifier = Modifier
                .padding(end = IrisSpace.S, top = IrisSpace.S)
                .background(Iris.colors.glassTintOpaque, IrisRadius.pillShape)
                .padding(horizontal = IrisSpace.S, vertical = IrisSpace.XS),
            color = Iris.colors.text,
            style = IrisType.caption,
        )
    }
}