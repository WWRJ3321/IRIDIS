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
    /** 进来那张还没到位时的大小。 */
    const val BACK_SCALE = 0.88f
    /** 前面那张跟手的比例（带阻尼，不整张跟着走）。 */
    const val FOLLOW = 0.28f
    /** 进来那张拖动时从对侧边缘探出来的最大距离（卡高比例）。 */
    const val PEEK = 0.22f
    /** 进来那张探出时往后倒的角度（度），到位时回 0。 */
    const val TILT = 22f

    /** 纯判断（单测）：松手时换不换。快速甩也算。 */
    fun flips(dragPx: Float, heightPx: Float, velocityPxS: Float = 0f): Boolean =
        heightPx > 0f && (abs(dragPx) > heightPx * FLIP_FRACTION || abs(velocityPxS) > 1200f)

    fun next(front: Int): Int = (front + 1) % CARDS

    /** 一张卡某一刻的样子。 */
    data class Pose(val dy: Float, val scale: Float, val tiltX: Float, val alpha: Float, val blur: Float, val pivotY: Float = 0.5f)

    /**
     * 纯函数（单测）：参照小米堆叠小组件录屏逐帧看的——不是交叉淡化。
     * 拖动时（c=0）：前面那张带阻尼跟手；后面那张在【对侧】边缘从前卡背后斜着探出来（往后倒、缩小、不透明）。
     * 松手换卡（c 0→1，弹簧略过冲）：进来那张翻到最前，从探出位置压下来、立起来、放大到 1；
     * 被盖住那张往拖动方向退一点、缩小，最后几帧才隐去（反正已经被盖住）。
     * @param t 拖动比例 0..1；@param dir 拖动方向 ±1；@param c 换卡进度（可略超 1）。
     */
    fun incoming(t: Float, dir: Float, c: Float, h: Float): Pose {
        val peek = -dir * h * PEEK * easeOut(t)
        val dy = peek * (1f - c)
        // 拖动时最多长到 BACK_SCALE 再大一点；换卡时从那里长到 1（弹簧过冲会略大于 1 再回落）
        val dragScale = BACK_SCALE + (1f - BACK_SCALE) * 0.25f * t
        val scale = dragScale + (1f - dragScale) * c
        // 远离前卡的那条边往后倒，靠前卡那条边当轴
        val tilt = dir * TILT * (1f - c.coerceIn(0f, 1f))
        val alpha = if (c > 0f) 1f else (t / 0.12f).coerceIn(0f, 1f)
        val blur = if (c > 0f) 3f * (4f * c * (1f - c)).coerceIn(0f, 1f) else 0f // 6→3：模糊晕到卡片外面成一团
        return Pose(dy, scale, tilt, alpha, blur, pivotY = if (dir > 0f) 1f else 0f)
    }

    fun outgoing(drag: Float, dir: Float, c: Float, h: Float): Pose {
        val held = drag * FOLLOW
        val cc = c.coerceIn(0f, 1f)
        // Beta3（RJ 录屏：换卡时下面露出一截蓝边）：往后缩、不往外退，边缘始终在进来那张里面；过半就淡出
        val dy = held * (1f - cc) * (1f - cc) * (1f - cc)
        val scale = 1f - 0.04f * (abs(drag) / h.coerceAtLeast(1f)).coerceIn(0f, 1f) * (1f - cc) - 0.1f * cc
        // Beta3 第5包（RJ 23:21 录屏：换卡头几帧进来那张还小，被盖那张的边从四周露出来）：一换卡就很快淡掉
        val alpha = (1f - cc / 0.18f).coerceIn(0f, 1f)
        return Pose(dy, scale, 0f, alpha, 0f)
    }

    private fun easeOut(x: Float): Float { val y = x.coerceIn(0f, 1f); return 1f - (1f - y) * (1f - y) }
}

@Composable
internal fun MonitorWorkshopStack(
    modifier: Modifier,
    monitor: @Composable (Modifier) -> Unit,
    workshop: @Composable (Modifier) -> Unit,
) {
    var front by rememberSaveable { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    var dir by remember { mutableFloatStateOf(1f) }
    /** 换卡进度：0 = 还在拖，1 = 进来那张到位。 */
    var c by remember { mutableFloatStateOf(0f) }
    var h by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val vt = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    // Beta3（RJ 录屏）：堆叠里的卡不要水波纹——手指按住准备滑时卡上会出一个灰色大圆
    @Composable fun card(i: Int, m: Modifier) = androidx.compose.runtime.CompositionLocalProvider(
        LocalDrawerNoRipple provides true,
    ) { if (i == 0) monitor(m) else workshop(m) }
    fun Modifier.pose(p: DrawerStack.Pose) = graphicsLayer {
        translationY = p.dy; scaleX = p.scale; scaleY = p.scale
        rotationX = p.tiltX; alpha = p.alpha
        cameraDistance = 10f * density
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, p.pivotY)
        if (p.blur > 0.3f && android.os.Build.VERSION.SDK_INT >= 31) {
            renderEffect = androidx.compose.ui.graphics.BlurEffect(p.blur * density, p.blur * density, androidx.compose.ui.graphics.TileMode.Decal)
        } else renderEffect = null
    }
    Box(
        modifier
            .onSizeChanged { h = it.height.toFloat() }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { vt.resetTracking() },
                    onVerticalDrag = { ch, dy ->
                        if (c > 0f) return@detectVerticalDragGestures
                        ch.consume(); vt.addPosition(ch.uptimeMillis, ch.position)
                        drag += dy; if (drag != 0f) dir = sign(drag)
                    },
                    onDragCancel = { scope.launch { animate(drag, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> drag = v } } },
                    onDragEnd = {
                        val v = vt.calculateVelocity().y
                        scope.launch {
                            if (DrawerStack.flips(drag, h, v)) {
                                if (drag == 0f && v != 0f) dir = sign(v)
                                // 弹簧略过冲：进来那张压到位时轻轻一顿，像小米那样
                                animate(0f, 1f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)) { x, _ -> c = x }
                                front = DrawerStack.next(front)
                                c = 0f; drag = 0f
                            } else animate(drag, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f)) { x, _ -> drag = x }
                        }
                    },
                )
            },
    ) {
        val t = if (h > 0f) (abs(drag) / h).coerceIn(0f, 1f) else 0f
        val back = DrawerStack.next(front)
        val inP = DrawerStack.incoming(t, dir, c, h)
        val outP = DrawerStack.outgoing(drag, dir, c, h)
        val resting = drag == 0f && c == 0f
        if (c > 0f) {
            // 换卡中：被盖住那张在下，进来那张翻到最前
            card(front, Modifier.fillMaxSize().pose(outP))
            card(back, Modifier.fillMaxSize().pose(inP))
        } else {
            // 拖动中：进来那张在前卡背后探出来；静止时不画它
            if (!resting) card(back, Modifier.fillMaxSize().pose(inP))
            card(front, Modifier.fillMaxSize().pose(outP))
        }
        // 右侧两个小点：现在在第几张（换卡过半就跟着变）
        val shown = if (c >= 0.5f) back else front
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            repeat(DrawerStack.CARDS) { i ->
                Box(Modifier.size(width = 3.dp, height = if (i == shown) 9.dp else 3.dp).clip(CircleShape)
                    .background(Iris.colors.textTertiary.copy(alpha = if (i == shown) 0.8f else 0.4f)))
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
