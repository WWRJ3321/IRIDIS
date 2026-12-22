package com.iris.localai.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * 4.0.0 Beta4 第 5 包：把一个小可点元素的「纵向」热区定为可见高度 × [TouchTargetMath.FACTOR]
 * （替换 Compose 默认补到 48 dp 的那一维；横向保持原样）。
 *
 * 不改布局：只是给这个元素换一份 ViewConfiguration（minimumTouchTargetSize），测量尺寸、位置、
 * 绘制都不变；扩出去的部分是 Compose 的「近点命中」，旁边元素被直接点中时永远让给它。
 * 用法：`CappedTouchTarget { m -> Text(..., modifier = m.clip(...).clickable(...)) }`，
 * 把 [m] 放在修饰链最前面（量的是带内边距的整块）。还没量出高度的第一帧不扩展。
 */
@Composable
internal fun CappedTouchTarget(content: @Composable (Modifier) -> Unit) {
    val base = LocalViewConfiguration.current
    val density = LocalDensity.current
    var heightPx by remember { mutableIntStateOf(0) }
    val config = remember(base, density, heightPx) {
        val minH = with(density) { TouchTargetMath.target(heightPx.toFloat(), maxSide = TouchTargetMath.MAX_SIDE_DP.dp.toPx()).toDp() }
        object : ViewConfiguration by base {
            override val minimumTouchTargetSize: DpSize = DpSize(base.minimumTouchTargetSize.width, minH)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides config) {
        content(Modifier.onSizeChanged { if (it.height != heightPx) heightPx = it.height })
    }
}
