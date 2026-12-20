package com.iris.localai.ui.chat

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * 4.0.0 Beta2（RJ 12-20 16:15，参照小米 / 苹果的堆叠小组件录屏）：侧边栏左上「监控」卡和「工坊」卡叠在一起。
 * 在卡上上下滑：前面那张跟手滑走、后面那张放大顶上来；滑不够就弹回。点前面那张打开它。
 * 取代第 1 包的「对话页左滑进工坊」（主页容易误滑走）。
 */
object DrawerStack {
    const val CARDS = 2
    /** 滑过卡高的这个比例就换卡。 */
    const val FLIP_FRACTION = 0.22f
    /** 后面那张平时缩到这么大，跟着拖动放大到 1。 */
    const val BACK_SCALE = 0.9f

    /** 纯判断（单测）：松手时换不换。快速甩也算。 */
    fun flips(dragPx: Float, heightPx: Float, velocityPxS: Float = 0f): Boolean =
        heightPx > 0f && (abs(dragPx) > heightPx * FLIP_FRACTION || abs(velocityPxS) > 1200f)

    fun next(front: Int): Int = (front + 1) % CARDS
}

@Composable
internal fun MonitorWorkshopStack(
    modifier: Modifier,
    monitor: @Composable (Modifier) -> Unit,
    workshop: @Composable (Modifier) -> Unit,
) {
    var front by rememberSaveable { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    var h by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val vt = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
    @Composable fun card(i: Int, m: Modifier) = if (i == 0) monitor(m) else workshop(m)
    Box(
        modifier
            .onSizeChanged { h = it.height.toFloat() }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { vt.resetTracking() },
                    onVerticalDrag = { ch, dy -> ch.consume(); vt.addPosition(ch.uptimeMillis, ch.position); drag += dy },
                    onDragCancel = { scope.launch { animate(drag, 0f, animationSpec = spring()) { v, _ -> drag = v } } },
                    onDragEnd = {
                        val v = vt.calculateVelocity().y
                        scope.launch {
                            if (DrawerStack.flips(drag, h, v)) {
                                val dir = if (drag != 0f) sign(drag) else sign(v)
                                animate(drag, dir * h, animationSpec = tween(170)) { x, _ -> drag = x }
                                front = DrawerStack.next(front)
                                drag = 0f
                            } else animate(drag, 0f, animationSpec = spring()) { x, _ -> drag = x }
                        }
                    },
                )
            },
    ) {
        val t = if (h > 0f) (abs(drag) / h).coerceIn(0f, 1f) else 0f
        // 后面那张：缩小、略往下，跟着拖动放大顶上来
        val back = DrawerStack.next(front)
        card(back, Modifier.fillMaxSize().graphicsLayer {
            val s = DrawerStack.BACK_SCALE + (1f - DrawerStack.BACK_SCALE) * t
            scaleX = s; scaleY = s
            alpha = 0.35f + 0.65f * t
        })
        // 前面那张：跟手移动，越远越淡、越小
        card(front, Modifier.fillMaxSize().graphicsLayer {
            translationY = drag
            val s = 1f - 0.06f * t
            scaleX = s; scaleY = s
            alpha = 1f - 0.85f * t
        })
        // 右侧两个小点：现在在第几张
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            repeat(DrawerStack.CARDS) { i ->
                Box(Modifier.size(width = 3.dp, height = if (i == front) 9.dp else 3.dp).clip(CircleShape)
                    .background(Iris.colors.textTertiary.copy(alpha = if (i == front) 0.8f else 0.4f)))
            }
        }
    }
}

/** 堆叠里的「工坊」卡：普通便当卡底色，图标 + 标题 + 一行说明。点 → 工坊页。 */
@Composable
internal fun WorkshopCard(b: BentoColors, onClick: () -> Unit, modifier: Modifier) {
    val (interaction, tap) = rememberTap(onClick)
    val title = I18n.s(R.string.b402_ws)
    Column(
        modifier
            .bentoCard(b)
            .drawerPress(interaction)
            .drawerTap(interaction, title, onClick = tap)
            .padding(horizontal = DrawerMonitor.PAD_H_DP.dp, vertical = IrisDimens.space12),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(IrisIcons.Spark, null, tint = b.accent, modifier = Modifier.size(IrisDimens.iconSmall))
            Spacer(Modifier.width(IrisDimens.space4))
            Text(title, style = IrisType.rowStrong, color = Iris.colors.text, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Text(I18n.s(R.string.b402_ws_card), style = IrisType.micro, color = Iris.colors.textSecondary, maxLines = 3)
        Spacer(Modifier.height(2.dp))
    }
}
