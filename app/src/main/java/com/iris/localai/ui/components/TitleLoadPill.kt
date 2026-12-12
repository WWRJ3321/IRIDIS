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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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

    /**
     * 3.5.6（审查 1）：结束后要不要停留显示「已加载 / 加载失败」——只有这个胶囊亲眼看到过这次任务在跑
     * （[seenRunningSerial] = 看到 RUNNING 时记下的序号）才停留；进页面时槽里早就是结束状态的旧任务，不再闪。
     */
    fun lingerOnFinish(seenRunningSerial: Long?, t: TaskProgress.Task?): Boolean =
        t != null && t.finished && seenRunningSerial != null && seenRunningSerial == t.serial

    /**
     * 3.5.8（灵动岛整理，接 RJ 12-13 00:54「标题胶囊自己展开」）：标题胶囊不只管模型加载，下载和生图也在这里显示，
     * 有标题胶囊的页面不再在左下角弹黑岛。优先级：模型加载 > 生图 > 下载；[hidden] = 当前页面自己已显示进度的种类。
     * 没有在跑的 → null（保持上一次的任务，好让「已完成」停留）。
     */
    fun pick(active: List<TaskProgress.Task>, hidden: Set<TaskProgress.Kind>): String? {
        val running = active.filter { !it.finished }
        running.firstOrNull { it.id == LoadIsland.ID }?.let { return it.id }
        return running.filter { it.kind in SHOWN && it.kind !in hidden }
            .sortedWith(compareBy<TaskProgress.Task> { SHOWN.indexOf(it.kind) }.thenBy { it.startedAt })
            .firstOrNull()?.id
    }
    /** 标题胶囊接管的种类（加载属 OTHER，按 id 认）。 */
    val SHOWN = listOf(TaskProgress.Kind.IMAGE_GEN, TaskProgress.Kind.DOWNLOAD)

    /** 收起时右边的文字：加载中按百分比；结束时「已完成 / 失败」。 */
    fun isLoad(id: String): Boolean = id == LoadIsland.ID

    /** 3.5.6（审查 10）：百分比文字；进度未知（percent < 0）不显示数字。 */
    fun percentText(percent: Int): String? = if (percent < 0) null else "${percent.coerceIn(0, 100)}%"
}

/**
 * 标题胶囊：平时只是标题；有模型在加载时，胶囊向右长出「转圈 + 百分比」，底边一条细进度线；
 * 点一下向下展开成卡片（模型名 + 进度条 + 停止），4 秒不碰自动收回；加载完显示「已加载」一会儿再变回标题。
 */
@Composable
fun TitleLoadPill(title: String, modifier: Modifier = Modifier) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    // 3.5.8：跟着在跑的任务换槽（模型加载 > 生图 > 下载）；没有在跑的就停在上一个，好让结束状态停留
    val active by TaskProgress.active.collectAsStateWithLifecycle()
    val pageHidden = TitlePillHost.hidden
    var id by remember { mutableStateOf(LoadIsland.ID) }
    val picked = TitleLoad.pick(active, pageHidden)
    LaunchedEffect(picked) { if (picked != null) id = picked }
    DisposableEffect(Unit) { TitlePillHost.shown++; onDispose { TitlePillHost.shown-- } }
    val t by remember(id) { TaskProgress.slot(id) }.collectAsStateWithLifecycle()
    var lingering by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    // 3.5.6（审查 1）：记住看到过的「正在跑」那一次，只有 RUNNING→结束 才停留
    var seenRunning by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(t?.serial, t?.phase) {
        val cur = t
        when {
            cur != null && !cur.finished -> { seenRunning = cur.serial; lingering = false }
            TitleLoad.lingerOnFinish(seenRunning, cur) -> {
                seenRunning = null; lingering = true; open = false
                delay(TitleLoad.LINGER_MS); lingering = false
            }
            else -> { lingering = false; open = false }
        }
    }
    LaunchedEffect(open) { if (open) { delay(TitleLoad.AUTO_CLOSE_MS); open = false } }
    val st = TitleLoad.state(t, lingering)
    val loading = st == TitleLoad.State.LOADING
    val expanded = open && loading
    val spring = spring<Dp>(dampingRatio = 0.82f, stiffness = 420f)
    val radius by animateDpAsState(if (expanded) TitleLoad.OPEN_RADIUS_DP.dp else IrisDimens.floatingButton / 2, if (reduce) snap() else spring, label = "titleRadius")
    val shape = RoundedCornerShape(radius)
    val accent = when (st) { TitleLoad.State.DONE -> c.success; TitleLoad.State.FAILED -> c.danger; else -> c.accent }
    val rawPct = t?.percent ?: -1
    val pctText = TitleLoad.percentText(rawPct)
    val pct = rawPct.coerceAtLeast(0)
    val frac by animateFloatAsState(pct / 100f, if (reduce) snap() else spring(stiffness = 300f), label = "titlePct")
    Box(
        modifier
            .heightIn(min = IrisDimens.floatingButton)
            .glassSurface(shape)
            .clip(shape)
            .clickable(
                remember { MutableInteractionSource() }, indication = null, enabled = loading,
                role = Role.Button,
                onClickLabel = I18n.s(if (expanded) R.string.b356_collapse else R.string.b356_expand),
            ) { open = !open }
            .animateContentSize(if (reduce) snap() else spring(dampingRatio = 0.82f, stiffness = 420f))
            .widthIn(min = if (expanded) 240.dp else 0.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.height(IrisDimens.floatingButton).padding(horizontal = IrisDimens.space16),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                // 3.5.6（审查 6）：标题长（德 / 西）时让出位置给转圈和百分比
                Text(title, style = IrisType.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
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
                            if (pctText != null) {
                                CircularProgressIndicator(progress = { frac }, modifier = Modifier.size(14.dp), color = accent, strokeWidth = 2.dp, trackColor = accent.copy(alpha = 0.2f))
                                Spacer(Modifier.width(6.dp))
                                Text(pctText, style = IrisType.label, color = accent, maxLines = 1)
                            } else {
                                // 进度未知：只转圈，不显示「0%」
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = accent, strokeWidth = 2.dp, trackColor = accent.copy(alpha = 0.2f))
                            }
                        } else Text(
                            I18n.s(
                                if (st == TitleLoad.State.DONE) (if (TitleLoad.isLoad(id)) R.string.v355_load_done else R.string.b358_done)
                                else (if (TitleLoad.isLoad(id)) R.string.v355_load_fail else R.string.b358_fail),
                            ),
                            style = IrisType.label, color = accent, maxLines = 1,
                        )
                    }
                }
            }
            AnimatedVisibility(expanded, enter = if (reduce) fadeIn() else fadeIn() + expandVertically(expandFrom = Alignment.Top), exit = if (reduce) fadeOut() else fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)) {
                Column(Modifier.widthIn(min = 240.dp, max = 300.dp).padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                    Text(if (TitleLoad.isLoad(id)) I18n.s(R.string.v355_loading) + " · " + (t?.subtitle ?: "") else listOfNotNull(t?.title, t?.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · "), style = IrisType.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = 0.18f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).clip(RoundedCornerShape(2.dp)).background(accent))
                    }
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            I18n.s(R.string.v30_island_stop), style = IrisType.label, color = c.danger,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.danger.copy(alpha = 0.12f))
                                .clickable { open = false; TaskProgress.requestStop(id) }.padding(horizontal = 16.dp, vertical = 7.dp),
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

/**
 * 3.5.8：标题胶囊在不在屏幕上（[shown] 计数，页面里的 TitleLoadPill 进出时加减），以及当前页面自己已显示进度的种类
 * （[hidden]，MainActivity 按顶层页面写入）。在的话，左下角黑岛就不再显示生图 / 下载，两边不会重复。
 */
object TitlePillHost {
    var shown by androidx.compose.runtime.mutableIntStateOf(0)
    var hidden by mutableStateOf<Set<TaskProgress.Kind>>(emptySet())
}
