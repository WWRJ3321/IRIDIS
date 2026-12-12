package com.iris.localai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.task.LoadIsland
import com.iris.localai.task.TaskProgress
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/** 3.5.5（RJ 12-13）：模型加载不再用左下角黑色灵动岛，而是页面顶上的标题胶囊自己展开（纯 JVM 部分，单测）。 */
object TitleLoad {
    /** 结束后「已加载 / 加载失败」留多久。 */
    const val LINGER_MS = 1800L
    /** 点开后多久自动收回。 */
    const val AUTO_CLOSE_MS = 4000L
    /** 展开卡片的圆角。 */
    const val OPEN_RADIUS_DP = 22f

    enum class State { TITLE, LOADING, DONE, FAILED }

    fun state(t: TaskProgress.Task?, lingering: Boolean): State = when {
        t == null -> State.TITLE
        !t.finished -> State.LOADING
        !lingering -> State.TITLE
        t.phase == TaskProgress.Phase.DONE -> State.DONE
        t.phase == TaskProgress.Phase.FAILED -> State.FAILED
        else -> State.TITLE // 停止：直接回到标题
    }
}

/**
 * 标题胶囊：平时只是标题；有模型在加载时，胶囊向右长出「转圈 + 百分比」，底边一条细进度线；
 * 点一下向下展开成卡片（模型名 + 进度条 + 停止），4 秒不碰自动收回；加载完显示「已加载」一会儿再变回标题。
 */
@Composable
fun TitleLoadPill(title: String, modifier: Modifier = Modifier) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    val t by TaskProgress.slot(LoadIsland.ID).collectAsStateWithLifecycle()
    var lingering by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(t?.serial, t?.phase) {
        val cur = t
        if (cur != null && cur.finished) { lingering = true; open = false; delay(TitleLoad.LINGER_MS); lingering = false } else lingering = false
    }
    LaunchedEffect(open) { if (open) { delay(TitleLoad.AUTO_CLOSE_MS); open = false } }
    val st = TitleLoad.state(t, lingering)
    val loading = st == TitleLoad.State.LOADING
    val expanded = open && loading
    val spring = spring<Dp>(dampingRatio = 0.82f, stiffness = 420f)
    val radius by animateDpAsState(if (expanded) TitleLoad.OPEN_RADIUS_DP.dp else IrisDimens.floatingButton / 2, if (reduce) snap() else spring, label = "titleRadius")
    val shape = RoundedCornerShape(radius)
    val accent = when (st) { TitleLoad.State.DONE -> c.success; TitleLoad.State.FAILED -> c.danger; else -> c.accent }
    val pct = (t?.percent ?: -1).coerceAtLeast(0)
    val frac by animateFloatAsState(pct / 100f, if (reduce) snap() else spring(stiffness = 300f), label = "titlePct")
    Box(
        modifier
            .heightIn(min = IrisDimens.floatingButton)
            .glassSurface(shape)
            .clip(shape)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = loading) { open = !open }
            .animateContentSize(if (reduce) snap() else spring(dampingRatio = 0.82f, stiffness = 420f))
            .widthIn(min = if (expanded) 240.dp else 0.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.height(IrisDimens.floatingButton).padding(horizontal = IrisDimens.space16),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(title, style = IrisType.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                AnimatedVisibility(
                    st != TitleLoad.State.TITLE,
                    enter = if (reduce) fadeIn() else fadeIn() + androidx.compose.animation.expandHorizontally(expandFrom = Alignment.Start),
                    exit = if (reduce) fadeOut() else fadeOut() + androidx.compose.animation.shrinkHorizontally(shrinkTowards = Alignment.Start),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.width(1.dp).height(14.dp).background(c.textSecondary.copy(alpha = 0.3f)))
                        Spacer(Modifier.width(10.dp))
                        if (st == TitleLoad.State.LOADING) {
                            CircularProgressIndicator(progress = { frac }, modifier = Modifier.size(14.dp), color = accent, strokeWidth = 2.dp, trackColor = accent.copy(alpha = 0.2f))
                            Spacer(Modifier.width(6.dp))
                            Text("$pct%", style = IrisType.label, color = accent, maxLines = 1)
                        } else Text(
                            I18n.s(if (st == TitleLoad.State.DONE) R.string.v355_load_done else R.string.v355_load_fail),
                            style = IrisType.label, color = accent, maxLines = 1,
                        )
                    }
                }
            }
            AnimatedVisibility(expanded, enter = if (reduce) fadeIn() else fadeIn() + expandVertically(expandFrom = Alignment.Top), exit = if (reduce) fadeOut() else fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)) {
                Column(Modifier.widthIn(min = 240.dp, max = 300.dp).padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                    Text(I18n.s(R.string.v355_loading) + " · " + (t?.subtitle ?: ""), style = IrisType.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = 0.18f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).clip(RoundedCornerShape(2.dp)).background(accent))
                    }
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            I18n.s(R.string.v30_island_stop), style = IrisType.label, color = c.danger,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.danger.copy(alpha = 0.12f))
                                .clickable { open = false; TaskProgress.requestStop(LoadIsland.ID) }.padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
        // 收起时胶囊底边一条细进度线
        if (loading && !expanded) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 3.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(accent.copy(alpha = 0.15f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(accent))
            }
        }
    }
}
