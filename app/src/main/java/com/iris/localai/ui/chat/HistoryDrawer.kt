package com.iris.localai.ui.chat

import com.iris.localai.I18n
import com.iris.localai.ui.theme.glyph
import com.iris.localai.R
import com.iris.localai.data.ChatExport
import com.iris.localai.data.HistorySearch
import com.iris.localai.data.TrashEntry
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisMenu
import com.iris.localai.ui.components.IrisMenuItem
import com.iris.localai.ui.components.IrisRadio
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisElevation
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.SmoothRoundedShape
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.tourTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Person
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.localai.data.ConversationSummary
import com.iris.localai.data.ConversationOrder
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.iris.localai.data.HistoryPress
import com.iris.localai.data.DrawerGroups
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import com.iris.localai.data.Format
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.EmptyState
import com.iris.localai.ui.components.NavRow
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.StatusDot
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.iris.localai.ui.components.TextInputDialog
import com.iris.localai.ui.components.floatingSurface
import com.iris.localai.ui.components.glassSurface
import com.iris.localai.ui.components.largeSurface
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.components.pressScale
import androidx.compose.ui.semantics.role
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion

/**
 * 3.5.2（I-049 续，RJ 12-11 21:04 真机录屏）：侧栏列表（聊天记录 / 回收站）的行动画规则。
 * 行滚进视口时不带任何透明度动画（不淡入、不 AnimatedVisibility），标题 / 分组标题同步直接画；
 * 只保留增删 / 拖动排序时的位移（placement）。单测按源码核对 HistoryDrawer 的列表是否守这条。
 */
internal object DrawerListMotion {
    /** 行进入 / 离开视口时淡入淡出：关。 */
    const val FADE_ITEMS = false
    /** 增删 / 排序时的位移动画：留。 */
    const val PLACEMENT = true
}

private sealed interface DrawerEntry {
    val key: String
    data class Header(val label: String) : DrawerEntry { override val key get() = "h-$label" }
    data class Item(val summary: ConversationSummary) : DrawerEntry { override val key get() = summary.id }
    /** a message that matches the search (snippet + highlight); tap → that message. */
    data class Hit(val hit: HistorySearch.Hit) : DrawerEntry { override val key get() = "m-" + hit.conversationId + "-" + hit.messageId }
}

@Composable
fun HistoryDrawer(
    summaries: List<ConversationSummary>,
    currentId: String,
    apiRunning: Boolean,
    onNewChat: () -> Unit,
    onOpen: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onPin: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onSettings: () -> Unit,
    onApi: () -> Unit,
    onFiles: () -> Unit = {},
    onImageGen: () -> Unit = {},
    /** 3.0 AI 工具箱 */
    onToolbox: () -> Unit = {},
    /** 角色卡 */
    onCharacters: () -> Unit = {},
    /** 3.5.1 第 2 包：左上「监控」格（→ 设置 › 性能与资源）。原「我」格入口在「设置 › 上下文 · 记忆 · 知识库」。 */
    onMonitor: () -> Unit = {},
    /** 4.0.0 Beta2：堆叠里的「工坊」卡 → 工坊页。 */
    onWorkshop: () -> Unit = {},
    /** 监控格的应用状态：已加载模型名 / 正在加载的模型名 / 是否在生成。 */
    monitorReady: String? = null,
    monitorLoading: String? = null,
    monitorGenerating: Boolean = false,
    runningId: String? = null,
    open: Boolean = true,
    trash: List<TrashEntry> = emptyList(),
    onRestore: (String) -> Unit = {},
    onPurge: (String) -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    /** 全文搜索: message hits for a query. */
    onSearchMessages: suspend (String) -> List<HistorySearch.Hit> = { emptyList() },
    onOpenAt: (String, String) -> Unit = { id, _ -> onOpen(id) },
    /** share the selected conversations as one file. */
    onExport: (Set<String>, ChatExport.Format) -> Unit = { _, _ -> },
    /** 用户拖动排过序：非置顶的对话不再按日期分组。 */
    customOrder: Boolean = false,
    /** 长按拖动松手：显示顺序的全部 id。 */
    onReorder: (List<String>) -> Unit = {},
) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    var query by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<ConversationSummary?>(null) }
    // long press → multi-select (user: 一个一个删除太麻烦了).
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deletingMany by remember { mutableStateOf(false) }
    // 2.7.6：长按到时进入多选、手指还按着的那一条（按住期间保留它的手势检测，好接着判断松手 / 拖动）。
    var holdId by remember { mutableStateOf<String?>(null) }
    val selecting = selected.isNotEmpty()
    // Selections of conversations that no longer exist drop out.
    LaunchedEffect(summaries) { if (selecting) selected = selected.intersect(summaries.map { it.id }.toSet()) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet() }
    // leaving the drawer (back to the chat, or to another page) ends multi-select.
    LaunchedEffect(open) { if (!open) { selected = emptySet(); deletingMany = false } }

    // message hits, searched off the main thread after a short pause in typing.
    var hits by remember { mutableStateOf<List<HistorySearch.Hit>>(emptyList()) }
    LaunchedEffect(query, summaries) {
        val q = query.trim()
        if (q.isEmpty()) { hits = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        hits = runCatching { onSearchMessages(q) }.getOrDefault(emptyList())
    }
    var exportMenu by remember { mutableStateOf(false) }
    // 长按拖动排序：拖动中的对话、它的位移、拖动中的临时顺序（松手后交给 onReorder）。
    // 2.7.7（代码先行）：拖动中不改列表顺序，拖动行按手指画（视口坐标的 top），其它行用位移让位；松手才重排 + 归位动画。
    var dragId by remember { mutableStateOf<String?>(null) }
    // 2.7.7：拖动行画在列表上方的浮层里（视口坐标 top = 手指 − 抓取偏移），列表里原行留空位（透明、钉住收手势）；
    // 自动滚动只动列表内容，浮层不动 = 一直在手指下。
    var dragTop by remember { mutableFloatStateOf(0f) }      // 浮层 top（列表视口坐标）
    var dragVel by remember { mutableFloatStateOf(0f) }      // Beta2：每次移动的位移，给浮层一点随速度的倾斜
    var dragScrolled by remember { mutableFloatStateOf(0f) } // 起拖以来自动滚动累计（内容坐标换算用，只加一次）
    val fingerHolder = remember { floatArrayOf(Float.NaN) }  // 手指在列表视口里的 y（视口 Box 的 Initial 阶段写入）
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragTo by remember { mutableIntStateOf(-1) }
    var dragSize by remember { mutableIntStateOf(0) }
    var settleId by remember { mutableStateOf<String?>(null) }
    var settleP by remember { mutableFloatStateOf(0f) }
    var dropTop by remember { mutableFloatStateOf(0f) }
    val dragScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var live by remember { mutableStateOf<List<ConversationSummary>?>(null) }
    LaunchedEffect(summaries) { if (dragId == null) live = null }
    val latestSummaries by rememberUpdatedState(summaries)
    val latestReorder by rememberUpdatedState(onReorder)
    val latestOpen by rememberUpdatedState(onOpen)
    val dragHaptic = com.iris.localai.ui.feedback.rememberIrisFeedback()
    val latestEntriesHolder = remember { arrayOfNulls<List<DrawerEntry>>(1) }
    val shown = live ?: summaries
    // 2.7.6 r2：自定义顺序（拖动排序后）也保留日期分组标题，组内按自定义顺序（[DrawerGroups.byDate]）；
    // 以前首次拖动松手后切成平铺，「今天 / 昨天…」标题全部消失。
    // Flattened once per data change; the list itself only diffs keys.
    // 3.5.1 第 4 包（I-049）：分组文案用批量版 [Format.dateGrouper]（分界 / 文案只算一次）；同时一次算好每行的「日」给标题旁的日期跳字查表。
    // 只在数据 / 搜索变化时算，滑动中不算。
    val entries = remember(shown, query, hits) {
        val q = query.trim()
        val filtered = if (q.isEmpty()) shown else shown.filter { it.title.contains(q, ignoreCase = true) }
        val pinned = filtered.filter { it.pinned }
        val others = filtered.filterNot { it.pinned }
        val group = Format.dateGrouper()
        buildList {
            if (pinned.isNotEmpty()) { add(DrawerEntry.Header(I18n.s(R.string.chat_3d43ff))); pinned.forEach { add(DrawerEntry.Item(it)) } }
            DrawerGroups.byDate(others, { group(it.updatedAt) }, { it.updatedAt })
                .forEach { (k, v) -> add(DrawerEntry.Header(k)); v.forEach { add(DrawerEntry.Item(it)) } }
            if (q.isNotEmpty() && hits.isNotEmpty()) {
                add(DrawerEntry.Header(I18n.s(R.string.hs263_in_messages)))
                hits.forEach { add(DrawerEntry.Hit(it)) }
            }
        }
    }
    val entryDays = remember(entries) {
        DrawerDates.keysFor(LongArray(entries.size) { (entries[it] as? DrawerEntry.Item)?.summary?.updatedAt ?: 0L })
    }
    // 3.5.1 第 4 包（I-045）：回收站不再单独弹窗——点回收站按钮，聊天记录卡原地切成回收站里的记录，再点切回。
    var trashMode by rememberSaveable { mutableStateOf(false) }
    val trashShown = remember(trash, query) {
        val q = query.trim()
        if (q.isEmpty()) trash else trash.filter { it.title.contains(q, ignoreCase = true) }
    }
    // 回收站列表第 0 行是提示行（保留天数 + 清空），日期按它下面第一条算
    val trashDays = remember(trashShown) {
        DrawerDates.keysFor(LongArray(trashShown.size + 1) { if (it == 0) 0L else trashShown[it - 1].deletedAt })
    }
    var confirmEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(trashMode) { if (trashMode) selected = emptySet() }
    // 离开侧栏时回到聊天记录
    LaunchedEffect(open) { if (!open) trashMode = false }

    // 3.5.1 便当格（[DrawerBento]）：①搜索 / 新对话 + 个人 ②聊天记录 ③4 个工具方块。
    val bento = bentoColors()
    // 进 / 出多选：聊天记录卡的标题行与底卡的工具方块原位叠一层淡入淡出，各格高度不变、列表不跳；
    // 因拖动退出多选时多选栏立即消失（不留「已选 0 项」残影）。
    val selAlpha by animateFloatAsState(
        if (selecting) 1f else 0f,
        if (dragId != null) snap() else IrisMotion.standard(),
        label = "drawerTop",
    )
    var shownCount by remember { mutableIntStateOf(0) }
    if (selecting) shownCount = selected.size
    // 3.5.1 第 2 包「监控」格的采样 3.5.1 第 4 包（I-049）挪进 [MonitorCard] 自己：读数变化只重组那张卡，不再每 1.5 s 重组整个侧栏（含聊天记录列表）。
    val gap = DrawerBento.GAP_DP.dp
    val pad = DrawerBento.INNER_PAD_DP.dp
    Column(
        Modifier
            .fillMaxHeight()
            .width(IrisDimens.drawerWidth)
            // 不透明大面（阴影 / 发丝边跟风格走），上面铺便当格底色
            .largeSurface(SmoothRoundedShape(0.dp, IrisRadius.sheet, IrisRadius.sheet, 0.dp), IrisElevation.menu)
            .background(bento.page)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        // ① 第一行：左「监控」卡（略宽）+ 右卡（搜索 / 新对话）——3.5.1 第 2 包左右互换（[DrawerBento.TOP_ORDER]）。多选时变淡、点不到。
        Box(Modifier.fillMaxWidth().height(DrawerBento.TOP_ROW_DP.dp)) {
            Row(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - 0.6f * selAlpha }
                    .then(if (selecting) Modifier.clearAndSetSemantics {} else Modifier),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (t in DrawerBento.TOP_ORDER) when (t) {
                    // 4.0.0 Beta2：监控卡和工坊卡叠在一起，上下滑换（DrawerStack.kt）
                    DrawerBento.TopCard.MONITOR -> MonitorWorkshopStack(
                        Modifier.weight(DrawerBento.weight(t)).fillMaxHeight(),
                        monitor = { m -> MonitorCard(
                            bento, open, DrawerMonitor.model(monitorReady, monitorLoading), monitorLoading ?: monitorReady,
                            monitorGenerating, apiRunning, onMonitor, m,
                        ) },
                        workshop = { m -> WorkshopCard(bento, onWorkshop, m) },
                    )
                    DrawerBento.TopCard.SEARCH -> Column(
                        Modifier.weight(DrawerBento.weight(t)).fillMaxHeight().bentoCard(bento).padding(pad),
                        verticalArrangement = Arrangement.spacedBy(DrawerBento.BAR_GAP_DP.dp),
                    ) {
                        SearchField(query, onChange = { query = it }, placeholder = I18n.s(R.string.drawer352_search), fill = bento.tile)
                        NewChatBar(bento, onNewChat)
                    }
                }
            }
            if (selecting) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } })
        }

        // ② 聊天记录大卡
        Column(Modifier.fillMaxWidth().weight(1f).bentoCard(bento)) {
        val listState = rememberLazyListState()
        val trashListState = rememberLazyListState()
        val activeList = if (trashMode) trashListState else listState
        androidx.activity.compose.BackHandler(enabled = trashMode && !selecting) { trashMode = false }
        Box(Modifier.fillMaxWidth().height(DrawerBento.HISTORY_HEADER_DP.dp)) {
            HistoryHeader(
                trashMode = trashMode,
                trashCount = trash.size,
                tile = bento.tile,
                accent = bento.accent,
                onTrash = { trashMode = !trashMode },
                date = {
                    // 3.5.1 第 4 包（I-044）：顶部那条的日期，跳字切换；只有这个小组件随滚动重组（[DrawerDateTicker]）
                    if (trashMode) DrawerDateTicker(trashListState, trashDays) else DrawerDateTicker(listState, entryDays)
                },
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - selAlpha }
                    .then(if (selecting) Modifier.clearAndSetSemantics {} else Modifier),
            )
            if (selecting || selAlpha > 0f) {
                val visibleIds = entries.mapNotNull { (it as? DrawerEntry.Item)?.summary?.id }
                val all = visibleIds.isNotEmpty() && selected.containsAll(visibleIds)
                Row(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = selAlpha }
                        // 挡住下面的标题行（叠层期间点不到回收站）
                        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
                        .padding(horizontal = IrisDimens.space4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PressableIcon(Icons.Outlined.Close, I18n.s(R.string.chat_6be271), size = 40.dp, iconSize = IrisDimens.iconMedium, tint = c.text) { selected = emptySet() }
                    Text(I18n.s(R.string.chat_1e06ae, shownCount), style = IrisType.rowStrong, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = IrisDimens.space4))
                    IrisButton(
                        if (all) I18n.s(R.string.chat_101195) else I18n.s(R.string.chat_66eeac),
                        { selected = if (all) selected - visibleIds.toSet() else selected + visibleIds },
                        style = IrisButtonStyle.Text, compact = true,
                    )
                }
            }
        }
        val overlayLift by animateFloatAsState(if (dragId != null) 1f else 0f, if (reduce) snap() else IrisMotion.standard(), label = "overlayLift")
        // Opening a different conversation or searching starts from the top.
        LaunchedEffect(query) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
        // 3.5.1 第 2 包（RJ：记录多时划不动、要看得见滑条）：列表视口高度受限（卡片内 weight 1、宽度撑满、裁到边界），
        // 滚到头剩下的位移 / 速度在这里吃掉，不往外传给抽屉；右侧细滚动条跟主题强调色，右边条带竖拖 = 拖滑条。
        val absorbLeftover = remember {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) =
                    androidx.compose.ui.geometry.Offset(0f, available.y)
                override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity) =
                    androidx.compose.ui.unit.Velocity(0f, available.y)
            }
        }
        // 3.7.2（RJ 12-18）：滑动时行轻微落后、离手指越远落后越多，停下沿曲线追上（[HistoryLag]）。只在落后量不为 0 时跑帧。
        val lagEnabled = !reduce && com.iris.localai.ui.motion.LocalDecorativeMotion.current
        val lagMaxPx = with(androidx.compose.ui.platform.LocalDensity.current) { HistoryLag.MAX_DP.dp.toPx() }
        val lagState = remember { mutableFloatStateOf(0f) }
        val lagAnchor = remember { mutableIntStateOf(0) }
        val lagScope = rememberCoroutineScope()
        val lagJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        val lagOn by rememberUpdatedState(lagEnabled && !trashMode)
        val lagConn = remember(lagMaxPx) {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    if (!lagOn || dragId != null || consumed.y == 0f) return androidx.compose.ui.geometry.Offset.Zero
                    val y = fingerHolder[0]
                    if (!y.isNaN()) listState.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }?.let { lagAnchor.intValue = it.index }
                    lagState.floatValue = HistoryLag.add(lagState.floatValue, consumed.y, lagMaxPx)
                    if (lagJob[0]?.isActive != true) lagJob[0] = lagScope.launch {
                        var last = 0L
                        while (lagState.floatValue != 0f) {
                            val now = withFrameNanos { it }
                            if (last != 0L) lagState.floatValue = HistoryLag.decay(lagState.floatValue, (now - last) / 1e6f)
                            last = now
                        }
                    }
                    return androidx.compose.ui.geometry.Offset.Zero
                }
            }
        }
        fun lagFor(index: Int): Float {
            val l = lagState.floatValue
            return if (l == 0f || !lagOn || dragId != null) 0f else l * HistoryLag.weight(index, lagAnchor.intValue)
        }
        // 3.5.1 第 4 包（I-049）：滚动中 / 拖动中的状态只在 [DrawerScrollbarOverlay] 里读，不再让整个侧栏在每次开始 / 停止滚动时重组。
        val barDragging = remember { mutableStateOf(false) }
        val barColor = bento.accent
        val barDensity = androidx.compose.ui.platform.LocalDensity.current
        val minThumbPx = with(barDensity) { DrawerScrollbar.MIN_THUMB_DP.dp.toPx() }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .nestedScroll(absorbLeftover)
                .nestedScroll(lagConn)
                // 拖滑条：右侧条带按下、竖向移动超过 touchSlop 后接管（Initial 阶段消费，行与列表不再收到）；点按照常落到行上。
                .pointerInput(activeList) {
                    val touchPx = DrawerScrollbar.TOUCH_DP.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (down.position.x < size.width - touchPx || dragId != null) return@awaitEachGesture
                        val t0 = drawerThumb(activeList, minThumbPx) ?: return@awaitEachGesture
                        val slop = viewConfiguration.touchSlop
                        var grabbing = false
                        var job: kotlinx.coroutines.Job? = null
                        try {
                            while (true) {
                                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) { if (grabbing) ch.consume(); break }
                                if (!grabbing && kotlin.math.abs(ch.position.y - down.position.y) > slop) { grabbing = true; barDragging.value = true }
                                if (grabbing) {
                                    ch.consume()
                                    val idx = DrawerScrollbar.indexFor(ch.position.y, size.height, t0.height, activeList.layoutInfo.totalItemsCount)
                                    job?.cancel(); job = dragScope.launch { activeList.scrollToItem(idx) }
                                }
                            }
                        } finally { barDragging.value = false }
                    }
                }
                // 手指位置记在列表视口坐标里（这个 Box 不随列表滚动 / 行位移而动）；只看不消费，先于行的手势读到。
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            ev.changes.firstOrNull { it.pressed }?.let { fingerHolder[0] = it.position.y }
                        }
                    }
                },
        ) {
            if (trashMode) {
                TrashList(trashShown, trashListState, now = remember(trash) { System.currentTimeMillis() }, onRestore = onRestore, onPurge = onPurge, onEmpty = { confirmEmpty = true })
            } else if (entries.isEmpty()) {
                EmptyState(
                    title = if (query.isBlank()) I18n.s(R.string.chat_48abff) else I18n.s(R.string.chat_192363),
                    message = if (query.isBlank()) I18n.s(R.string.chat_9502a9) else I18n.s(R.string.chat_4000cb),
                    icon = if (query.isBlank()) Icons.Outlined.Forum else Icons.Outlined.SearchOff,
                    modifier = Modifier.padding(top = IrisDimens.space32),
                )
            } else {
                latestEntriesHolder[0] = entries
                val density = androidx.compose.ui.platform.LocalDensity.current
                val edgePx = with(density) { 56.dp.toPx() }
                val maxSpeedPx = with(density) { 900.dp.toPx() }   // 每秒，贴到最边时
                // 重算落点（手指移动 / 自动滚动后）：同组可见行的布局中心 vs 拖动行视觉中心。
                fun retarget(id: String) {
                    val es = latestEntriesHolder[0] ?: return
                    val info = listState.layoutInfo.visibleItemsInfo
                    if (es.getOrNull(dragFrom) !is DrawerEntry.Item) return
                    // 只在同一组（置顶 / 同一日期分组，标题之间）里放置：分组标题一直显示，跨组落点没有意义。
                    val sec = DrawerGroups.sectionOf(dragFrom) { es.getOrNull(it) is DrawerEntry.Header }
                    val slots = info.filter { it.key != id && es.getOrNull(it.index) is DrawerEntry.Item && DrawerGroups.sectionOf(it.index) { j -> es.getOrNull(j) is DrawerEntry.Header } == sec }
                        .map { HistoryPress.Slot(it.index, it.offset, it.size) }
                    dragTo = HistoryPress.dropIndexContent(dragFrom, slots, dragTop, dragSize, dragScrolled)
                }
                fun autoScroll(id: String) = dragScope.launch {
                    var last = 0L
                    while (dragId == id) {
                        val now = withFrameNanos { it }
                        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                        last = now
                        if (dt <= 0f) continue
                        val li = listState.layoutInfo
                        val step = HistoryPress.autoScrollStep(dragTop, dragSize, 0, li.viewportSize.height, edgePx, maxSpeedPx * dt)
                        if (step == 0f) continue
                        val used = listState.scrollBy(step)   // 到列表两端 used = 0，自然停住
                        if (used == 0f || dragId != id) continue
                        // 浮层 dragTop 不变（仍在手指下）；只记滚动量，落点按同帧布局重算，不再自己累计行位置
                        dragScrolled += used
                        retarget(id)
                    }
                }
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = IrisDimens.space8)) {
                    itemsIndexed(
                        entries,
                        key = { _, it -> it.key },
                        contentType = { _, it -> when (it) { is DrawerEntry.Header -> 0; is DrawerEntry.Item -> 1; is DrawerEntry.Hit -> 2 } },
                    ) { index, e ->
                        // 拖动 / 归位期间不做 placement 动画（位移由下面的 shift 和归位动画负责，否则松手时会从旧位置再滑一次）
                        // 3.5.2（I-049 续，RJ 真机录屏）：去掉行的淡入 / 淡出（[DrawerListMotion]）。LazyColumn 只在首个可见行附近一段
                        // 记 key，快速滑动 / 拖滑条一下跳远时，新进来的行被当成「新增」从透明淡入、滑走的行被当成「删除」留着淡出——
                        // 整屏发白或一层淡灰字、分组标题也看不见。现在行一进视口就直接画出来，只保留增删 / 排序时的位移动画。
                        val anim = if (reduce || dragId != null || settleId != null) Modifier else Modifier.animateItem(
                            fadeInSpec = null,
                            placementSpec = IrisMotion.Gentle.offset(),
                            fadeOutSpec = null,
                        )
                        // 其它行给拖动行让位：拖动中平滑移动；松手（列表同一帧重排）时直接归零，不跳。
                        val itemKey = (e as? DrawerEntry.Item)?.summary?.id
                        val shiftTarget = if (dragId != null && itemKey != dragId) HistoryPress.neighborShift(index, dragFrom, dragTo, dragSize).toFloat() else 0f
                        val shift by animateFloatAsState(
                            shiftTarget,
                            if (dragId == null || reduce) snap() else spring(dampingRatio = HistoryPress.SHIFT_DAMPING, stiffness = HistoryPress.SHIFT_STIFFNESS),
                            label = "dragShift",
                        )
                        val shiftMod = Modifier.graphicsLayer { translationY = shift + lagFor(index) }
                        when (e) {
                            is DrawerEntry.Header -> Text(
                                e.label, style = IrisType.caption.copy(fontWeight = IrisType.labelSmall.fontWeight), color = c.textSecondary,
                                modifier = anim.then(shiftMod).padding(start = IrisDimens.pageGutter, top = IrisDimens.space16, bottom = IrisDimens.space4),
                            )
                            is DrawerEntry.Hit -> if (!selecting) SearchHitRow(e.hit, anim.graphicsLayer { translationY = lagFor(index) }) { onOpenAt(e.hit.conversationId, e.hit.messageId) }
                            is DrawerEntry.Item -> {
                                val s = e.summary
                                val dragging = dragId == s.id
                                val settling = !dragging && settleId == s.id
                                val canDrag = query.isBlank() && (!selecting || holdId == s.id)
                                val press = remember(s.id) { MutableInteractionSource() }
                                val coordsHolder = remember(s.id) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                                val pinnable = LocalPinnableContainer.current
                                val lift by animateFloatAsState(if (dragging) 1f else 0f, if (reduce) snap() else IrisMotion.standard(), label = "dragLift")
                                ConversationItem(
                                    s, selected = s.id == currentId || dragging, running = s.id == runningId,
                                    lift = if (dragging) 0f else lift,
                                    modifier = anim
                                        .zIndex(if (settling) 1f else 0f)
                                        .graphicsLayer {
                                            // 拖动中原行只留空位（画在浮层里），保持布局与手势
                                            alpha = if (dragging) 0f else 1f
                                            translationY = when {
                                                dragging -> 0f
                                                settling -> {
                                                    val top = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == s.id }?.offset
                                                    if (top == null) 0f else HistoryPress.settleOffset(settleP, dropTop, top)
                                                }
                                                else -> shift + lagFor(index)
                                            }
                                        },
                                    selecting = selecting, checked = s.id in selected,
                                    pressSource = press,
                                    onLongPressSelect = { selected = HistoryPress.selection(HistoryPress.Outcome.SELECT, selected, s.id) },
                                    dragModifier = if (!canDrag) null else Modifier
                                        .onGloballyPositioned { coordsHolder[0] = it }
                                        .pointerInput(s.id) {
                                        // 一个手势走完：短按打开 / 长按到时直接进多选 / 之后移动 = 退出多选并拖动排序。
                                        val slop = viewConfiguration.touchSlop
                                        val lpt = viewConfiguration.longPressTimeoutMillis
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val pid = down.id
                                            // 手指位置换算到屏幕坐标：本行在动（被挤 / 被画在别处）时本地坐标会变，不能算手指移动。
                                            fun root(o: androidx.compose.ui.geometry.Offset) =
                                                coordsHolder[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
                                            val downRoot = root(down.position)
                                            val p = PressInteraction.Press(down.position)
                                            press.tryEmit(p)
                                            var dragging = false
                                            var pin: androidx.compose.ui.layout.PinnableContainer.PinnedHandle? = null
                                            // 松手 / 取消：commit=true 才重排。拖动行从松手时的视觉位置归位到新布局位置。
                                            fun finish(commit: Boolean) {
                                                if (!dragging) return
                                                dragging = false
                                                val es = latestEntriesHolder[0].orEmpty()
                                                val base = latestSummaries
                                                val targetId = (es.getOrNull(dragTo) as? DrawerEntry.Item)?.summary?.id
                                                val next = if (commit && dragTo != dragFrom && targetId != null) ConversationOrder.move(base, s.id, targetId) else base
                                                dropTop = dragTop
                                                settleP = if (reduce) 0f else 1f
                                                settleId = s.id
                                                dragId = null; dragFrom = -1; dragTo = -1
                                                if (next !== base) { live = next; latestReorder(next.map { it.id }) }
                                                settleJob?.cancel()
                                                if (!reduce) settleJob = dragScope.launch {
                                                    animate(1f, 0f, animationSpec = spring(dampingRatio = HistoryPress.SETTLE_DAMPING, stiffness = HistoryPress.SETTLE_STIFFNESS)) { v, _ -> settleP = v }
                                                    if (settleId == s.id) settleId = null
                                                } else settleId = null
                                            }
                                            try {
                                                // 1) 长按超时前：短按 / 放弃
                                                val early = withTimeoutOrNull(lpt) {
                                                    var o: HistoryPress.Outcome? = null
                                                    while (o == null) {
                                                        val ev = awaitPointerEvent()
                                                        val ch = ev.changes.firstOrNull { it.id == pid }
                                                        o = if (ch == null) HistoryPress.Outcome.CANCEL else {
                                                            val d = root(ch.position) - downRoot
                                                            val up = ch.changedToUpIgnoreConsumed()
                                                            HistoryPress.beforeLongPress(up, ch.isConsumed, d.x, d.y, slop).also {
                                                                if (it == HistoryPress.Outcome.TAP) ch.consume()
                                                            }
                                                        }
                                                    }
                                                    o
                                                }
                                                if (early != null) {
                                                    if (early == HistoryPress.Outcome.TAP) { press.tryEmit(PressInteraction.Release(p)); latestOpen(s.id) }
                                                    else press.tryEmit(PressInteraction.Cancel(p))
                                                    return@awaitEachGesture
                                                }
                                                // 2) 长按到了（没动）：震动，按住时就进入多选并选中该条
                                                dragHaptic.perform(FeedbackEvent.LONG_PRESS)
                                                holdId = s.id
                                                selected = HistoryPress.selection(HistoryPress.onLongPress(), emptySet(), s.id)
                                                var outcome: HistoryPress.Outcome? = null
                                                var last = down
                                                while (outcome == null) {
                                                    val ev = awaitPointerEvent()
                                                    val ch = ev.changes.firstOrNull { it.id == pid }
                                                    if (ch == null) { outcome = HistoryPress.Outcome.CANCEL; break }
                                                    last = ch
                                                    val d = root(ch.position) - downRoot
                                                    outcome = HistoryPress.afterLongPress(!ch.pressed, d.x, d.y, slop)
                                                    ch.consume()
                                                }
                                                if (outcome != HistoryPress.Outcome.DRAG) {
                                                    // 原地松手（或指针被系统取消）：留在多选
                                                    press.tryEmit(PressInteraction.Release(p)); return@awaitEachGesture
                                                }
                                                // 3) 移动超过 touchSlop：退出多选（顶栏 / 底栏 / 单选圈同一帧切换，行高不变），拖动排序
                                                press.tryEmit(PressInteraction.Cancel(p))
                                                val me = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == s.id }
                                                val coords = coordsHolder[0]
                                                selected = HistoryPress.selection(HistoryPress.Outcome.DRAG, selected, s.id)
                                                holdId = null
                                                if (coords == null || !coords.isAttached || me == null) return@awaitEachGesture
                                                val startTop = me.offset.toFloat()
                                                val f0 = fingerHolder[0].takeUnless { it.isNaN() } ?: (startTop + last.position.y)
                                                val grab = HistoryPress.grabOffset(f0, startTop)
                                                settleJob?.cancel(); settleId = null
                                                dragTop = startTop; dragScrolled = 0f
                                                dragFrom = me.index; dragTo = me.index; dragSize = me.size
                                                dragging = true
                                                dragId = s.id
                                                // 自动滚动会把本行的布局位置滚出视口：钉住，别让 LazyColumn 回收它（回收 = 手势中断）
                                                pin = pinnable?.pin()
                                                autoScroll(s.id)
                                                while (true) {
                                                    val ev = awaitPointerEvent()
                                                    val ch = ev.changes.firstOrNull { it.id == pid } ?: break
                                                    ch.consume()
                                                    if (!ch.pressed) { finish(commit = true); break }
                                                    if (!coords.isAttached) break
                                                    val f = fingerHolder[0].takeUnless { it.isNaN() } ?: continue
                                                    val nt = HistoryPress.overlayTop(f, grab, dragSize, listState.layoutInfo.viewportSize.height)
                                                    dragVel = nt - dragTop
                                                    dragTop = nt
                                                    retarget(s.id)
                                                }
                                            } finally {
                                                finish(commit = false)
                                                pin?.release()
                                                if (holdId == s.id) holdId = null
                                            }
                                        }
                                    },
                                    onSelect = { selected = selected + s.id },
                                    onToggle = { selected = if (s.id in selected) selected - s.id else selected + s.id },
                                    onClick = { onOpen(s.id) },
                                )
                            }
                        }
                    }
                }
                // 拖动浮层：画在列表上面，top = dragTop（视口坐标），不随列表滚动。
                val dragItem = dragId?.let { id -> entries.firstNotNullOfOrNull { (it as? DrawerEntry.Item)?.summary?.takeIf { s -> s.id == id } } }
                if (dragItem != null) {
                    // Beta2：浮层随拖动速度轻微倾斜、略放大，手指停下就回正——拿起 / 移动 / 放下连成一体
                    LaunchedEffect(dragVel) { if (dragVel != 0f) { kotlinx.coroutines.delay(70); dragVel = 0f } }
                    val tilt by animateFloatAsState(
                        if (reduce) 0f else HistoryPress.tiltFor(dragVel),
                        if (reduce) snap() else IrisMotion.Tilt.float(), label = "dragTilt",
                    )
                    ConversationItem(
                        dragItem, selected = true, running = dragItem.id == runningId,
                        lift = overlayLift,
                        modifier = Modifier.zIndex(2f).graphicsLayer {
                            translationY = dragTop
                            rotationZ = tilt
                            val sc = 1f + 0.025f * overlayLift
                            scaleX = sc; scaleY = sc
                        },
                        onClick = {},
                    )
                }
            }
            // 细滚动条（只在内容超出视口时画；在绘制阶段读列表位置，不触发重组）
            DrawerScrollbarOverlay(activeList, barDragging, barColor, minThumbPx, Modifier.matchParentSize())
        }

        }

        // ③ 工具底卡：横排 4 个方块；多选时同一位置换成 置顶 / 分享 / 重命名 / 删除（高度不变）。
        // 模型在顶栏模型胶囊（管理…），角色在顶栏角色胶囊；本地 API 在「设置 › 本地 API」，运行时「设置」方块带绿点。
        Box(Modifier.fillMaxWidth().tourTarget(TourId.DRAWER_NAV).bentoCard(bento).padding(pad)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 1f - selAlpha }
                    .then(if (selecting) Modifier.clearAndSetSemantics {} else Modifier),
                horizontalArrangement = Arrangement.spacedBy(pad),
            ) {
                for (t in DrawerBento.TOOLS) {
                    val (icon, label) = when (t) {
                        DrawerBento.Tool.IMAGEGEN -> IrisIcons.Image to DrawerNavText.IMAGEGEN
                        DrawerBento.Tool.TOOLBOX -> IrisIcons.Tool to DrawerNavText.TOOLBOX
                        DrawerBento.Tool.FILES -> IrisIcons.Folder to DrawerNavText.FILES
                        DrawerBento.Tool.SETTINGS -> IrisIcons.Settings to DrawerNavText.SETTINGS
                    }
                    DrawerNavButton(
                        icon, label, tile = bento.tile,
                        badge = DrawerBento.badge(t, apiRunning),
                        enabled = !selecting,
                        modifier = Modifier.weight(1f),
                        onClick = DrawerBento.action(t, onImageGen, onToolbox, onFiles, onSettings),
                    )
                }
            }
            if (selecting || selAlpha > 0f) {
                val chosen = summaries.filter { it.id in selected }
                val allPinned = chosen.isNotEmpty() && chosen.all { it.pinned }
                Row(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = selAlpha }
                        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
                    horizontalArrangement = Arrangement.spacedBy(pad),
                ) {
                    val w = Modifier.weight(1f).fillMaxHeight()
                    for (a in DrawerBento.SELECTS) {
                        val on = selecting && DrawerBento.enabled(a, chosen.size)
                        when (a) {
                            DrawerBento.Select.PIN -> SelectAction(Icons.Outlined.PushPin, if (allPinned) I18n.s(R.string.chat_84e4fa) else I18n.s(R.string.chat_3d43ff), on, bento.tile, modifier = w) {
                                chosen.forEach { if (it.pinned == allPinned) onPin(it.id, !allPinned) }
                                selected = emptySet()
                            }
                            // 分享 / 导出 the chosen conversations (Markdown / TXT / JSON, one file).
                            DrawerBento.Select.SHARE -> Box(w) {
                                SelectAction(Icons.Outlined.Share, I18n.s(R.string.ex263_share), on, bento.tile, modifier = Modifier.fillMaxSize()) { exportMenu = true }
                                IrisMenu(exportMenu, onDismiss = { exportMenu = false }) {
                                    for (f in ChatExport.Format.entries) {
                                        IrisMenuItem(ExportText.label(f), null) {
                                            exportMenu = false; onExport(chosen.map { it.id }.toSet(), f); selected = emptySet()
                                        }
                                    }
                                }
                            }
                            DrawerBento.Select.RENAME -> SelectAction(Icons.Outlined.DriveFileRenameOutline, I18n.s(R.string.chat_c8ce4b), on, bento.tile, modifier = w) {
                                renaming = chosen.first(); selected = emptySet()
                            }
                            DrawerBento.Select.DELETE -> SelectAction(Icons.Outlined.DeleteOutline, I18n.s(R.string.chat_2f4aad), on, bento.tile, destructive = true, modifier = w) { deletingMany = true }
                        }
                    }
                }
            }
        }
    }

    if (deletingMany) {
        val n = selected.size
        ConfirmDialog(
            title = I18n.s(R.string.chat_7fa0f1, n),
            message = I18n.s(R.string.chat_7eba23) + if (runningId != null && runningId in selected) I18n.s(R.string.chat_15ebef) else "",
            confirmText = I18n.s(R.string.chat_2f4aad),
            onConfirm = { selected.forEach(onDelete); selected = emptySet() },
            onDismiss = { deletingMany = false },
        )
    }

    renaming?.let { s ->
        TextInputDialog(
            title = I18n.s(R.string.chat_c8ce4b),
            initial = s.title,
            onConfirm = { onRename(s.id, it.trim()) },
            onDismiss = { renaming = null },
        )
    }
    if (confirmEmpty) {
        ConfirmDialog(
            title = I18n.s(R.string.chat_2563fa),
            message = I18n.s(R.string.chat_c04740, trash.size),
            confirmText = I18n.s(R.string.chat_288f0c),
            onConfirm = { onEmptyTrash() },
            onDismiss = { confirmEmpty = false },
        )
    }
}

/** export format names in the 分享 menu. */
internal object ExportText {
    fun label(f: ChatExport.Format): String = when (f) {
        ChatExport.Format.MARKDOWN -> "Markdown (.md)"
        ChatExport.Format.TXT -> I18n.s(R.string.ex263_txt)
        ChatExport.Format.JSON -> "JSON (.json)"
    }
}

/** one search hit — conversation title, then the snippet with the matches highlighted. */
@Composable
private fun SearchHitRow(h: HistorySearch.Hit, modifier: Modifier, onClick: () -> Unit) {
    val c = Iris.colors
    val text = remember(h, c.accent) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(h.snippet)
            h.ranges.forEach { r ->
                if (r.first >= 0 && r.last < h.snippet.length) addStyle(
                    androidx.compose.ui.text.SpanStyle(color = c.accent, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, background = c.accent.copy(alpha = 0.14f)),
                    r.first, r.last + 1,
                )
            }
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = IrisDimens.space8, vertical = IrisSpace.XS)
            .clip(IrisRadius.mediumShape)
            .clickable(onClick = onClick)
            .padding(horizontal = IrisDimens.space12, vertical = IrisDimens.space6),
    ) {
        Text(h.title.ifBlank { I18n.s(R.string.chat_1ac07a) }, style = IrisType.caption, color = c.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text, style = IrisType.secondary, color = c.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** short labels of the drawer's bottom navigation. */
internal object DrawerNavText {
    /** 2.1.7 */
    val IMAGEGEN: String get() = I18n.s(R.string.chat_19a9bc)
    val CHARACTERS: String get() = I18n.s(R.string.ch232_nav)
    val FILES: String get() = I18n.s(R.string.chat_2a0c47)
    val TOOLBOX: String get() = I18n.s(R.string.v30_toolbox)
    const val API = "API"
    val SETTINGS: String get() = I18n.s(R.string.chat_e366cc)
    val API_RUNNING: String get() = I18n.s(R.string.chat_992c3b)
    /** 3.3.5：底部工具按钮为长方圆胶囊（宽 > 高）。 */
    const val PILL_HEIGHT_DP = 36
    const val PILL_MAX_WIDTH_DP = 60
}

/**
 * 3.3.6b：底部工具按钮的点按判定（纯逻辑，便于单测）。
 * 抽屉（ModalNavigationDrawer）在开/合动画还没停稳时，它的拖动手势会在按下那一刻直接接管手指，
 * 普通 clickable 因此收不到这次点击 ——「点多了有时点不了」。这里改为在 Initial 阶段自己判定点按，
 * 只看不消费：手指没挪出 touch slop、在按钮范围内抬起，就算一次点击，与抽屉是否在动画无关。
 */
internal object DrawerNavTap {
    /** 抬起时是否算一次点击。 */
    fun isTap(moved: Float, slop: Float, released: Boolean, inBounds: Boolean): Boolean =
        released && inBounds && moved <= slop
    /** 按压效果只画在胶囊上（整列仍是热区）。 */
    const val PRESS_ON_PILL = true
    /** 不做防抖：每次点按都响应（同一页重复打开由导航栈去重）。 */
    const val DEBOUNCE_MS = 0L
}

/**
 * 3.5.1 工具方块：圆角方块（[DrawerBento.INNER_RADIUS_DP]，与外卡同心），图标在上、短标签在下；
 * [badge] 在图标旁挂运行中的绿点（本地 API 运行时挂在「设置」上）。点按判定沿用 3.3.6b（[drawerTap]，Initial 阶段，抽屉动画中也点得到）。
 */
@Composable
private fun DrawerNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tile: Color, badge: Boolean = false,
    enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val c = Iris.colors
    val (interaction, tap) = rememberTap(onClick)
    Box(
        modifier
            .aspectRatio(1f)
            .pressScale(interaction, IrisMotion.PRESS_SCALE_ICON)
            .clip(BentoInnerShape).background(tile)
            .drawerPress(interaction)
            .drawerTap(interaction, label, enabled = enabled, state = if (badge) DrawerNavText.API_RUNNING else null, onClick = tap),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = IrisDimens.space4)) {
            Box {
                Icon(icon, null, tint = c.text, modifier = Modifier.size(IrisDimens.iconMedium))
                if (badge) StatusDot(c.success, active = true, size = 7.dp, modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp))
            }
            Spacer(Modifier.height(IrisDimens.space4))
            com.iris.localai.ui.components.FitText(label, style = IrisType.caption, color = c.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** 3.5.1 左上卡下面一条：新对话（强调色小图标方块 + 文字）。 */
@Composable
private fun NewChatBar(b: BentoColors, onNewChat: () -> Unit) {
    val c = Iris.colors
    val label = I18n.s(R.string.chat_1ac07a)
    // 3.5.1 第 4 包（I-046）：条上显示短字（德语 / 西语等长语言用「Neu」「Nuevo」，读屏仍念完整的「新对话」）
    val short = I18n.s(R.string.drawer352_new)
    val (interaction, tap) = rememberTap(onNewChat)
    Row(
        Modifier
            .fillMaxWidth()
            .height(DrawerBento.BAR_HEIGHT_DP.dp)
            .pressScale(interaction, IrisMotion.PRESS_SCALE_ICON)
            .clip(BentoInnerShape).background(b.tile)
            .drawerPress(interaction)
            .drawerTap(interaction, label, onClick = tap)
            .padding(start = DrawerBento.NEW_START_DP.dp, end = IrisDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 内部小方块圆角再同心一档（16 − 6 = 10）
        Box(Modifier.size(DrawerBento.NEW_ICON_DP.dp).clip(RoundedCornerShape(10.dp)).background(b.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.EditNote, null, tint = Color.White, modifier = Modifier.size(IrisDimens.iconSmall))
        }
        Spacer(Modifier.width(IrisDimens.space8))
        // 3.5.1 第 4 包：右卡放宽 + 短字，一行放得下；万一还放不下（超大字号）FitText 先缩字号再省略，绝不换行
        com.iris.localai.ui.components.FitText(short, style = IrisType.rowStrong, color = c.text)
    }
}

/**
 * 3.5.1 第 2 包左上「监控」卡（纯色主题主色底、白字，[DrawerMonitor]）。
 * 3.5.1 第 4 包（I-046，RJ：卡太大、右边挤到换行）：卡改窄、内容改紧凑——标题行（右侧状态点，本地 API 运行时加「API」）+ 三行：
 * CPU、内存（本应用 / 剩余）、模型（生成中时前缀「生成中」）。完整读数仍在读屏文字里。点按 → 设置 › 性能与资源。
 * 采样也挪到这里（I-049）：只在抽屉打开并停稳后开始（[DrawerMonitor.SETTLE_MS]，不和打开动画抢），IO 线程，读数只重组这张卡；
 * 关上即停，上次读数保留，下次打开立刻有数。
 */
@Composable
private fun MonitorCard(
    b: BentoColors, open: Boolean, model: DrawerMonitor.Model, modelName: String?,
    generating: Boolean, apiRunning: Boolean, onClick: () -> Unit, modifier: Modifier,
) {
    val c = Iris.colors
    // Beta3（RJ 录屏：切回监控时 CPU / RAM 显示「—」）：从上次的读数开始，不从空白开始
    var snap by remember { mutableStateOf(DrawerMonitor.last) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        kotlinx.coroutines.delay(DrawerMonitor.SETTLE_MS) // 打开动画期间不采样、不刷新
        val sampler = com.iris.localai.util.diagnostics.PerfSampler()
        val am = appCtx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        suspend fun read(): DrawerMonitor.Snapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val r = runCatching { sampler.sample() }.getOrNull()
            val mi = runCatching { android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) } }.getOrNull()
            DrawerMonitor.Snapshot(r?.cpuPercent, r?.rssBytes, mi?.availMem?.takeIf { it > 0 }, mi?.totalMem?.takeIf { it > 0 })
        }
        val first = read() // 内存立刻有；CPU 需要两次采样（沿用上次的 CPU 读数，不闪「—」）
        snap = first.copy(cpuPercent = first.cpuPercent ?: snap.cpuPercent); DrawerMonitor.last = snap
        kotlinx.coroutines.delay(DrawerMonitor.FIRST_SAMPLE_MS)
        while (true) {
            val next = read()
            if (next != snap) { snap = next; DrawerMonitor.last = next }
            kotlinx.coroutines.delay(DrawerMonitor.SAMPLE_MS)
        }
    }
    val title = I18n.s(R.string.mon351_title)
    val cpu = I18n.s(R.string.mon351_cpu, DrawerMonitor.cpu(snap.cpuPercent))
    val mem = I18n.s(R.string.mon351_mem, DrawerMonitor.bytes(snap.appMemBytes), DrawerMonitor.bytes(snap.availMemBytes))
    val modelLine = when (model) {
        DrawerMonitor.Model.NONE -> I18n.s(R.string.mon351_no_model)
        DrawerMonitor.Model.LOADING -> I18n.s(R.string.mon351_loading) + (modelName?.let { " $it" } ?: "")
        DrawerMonitor.Model.READY -> modelName.orEmpty()
    }.let { if (generating) I18n.s(R.string.mon351_generating) + " · " + it else it }
    val state = (if (generating) I18n.s(R.string.mon351_generating) else I18n.s(R.string.mon351_idle)) + if (apiRunning) " · API" else ""
    val (interaction, tap) = rememberTap(onClick)
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.88f)
    Column(
        modifier
            .pressScale(interaction, IrisMotion.PRESS_SCALE_ICON)
            .bentoCard(b, fill = b.accent)
            .drawerPress(interaction)
            .drawerTap(interaction, "$title · $cpu · $mem · $modelLine · $state", onClick = tap)
            .padding(horizontal = DrawerMonitor.PAD_H_DP.dp, vertical = IrisDimens.space12),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(IrisIcons.Pulse, null, tint = white, modifier = Modifier.size(IrisDimens.iconSmall))
            Spacer(Modifier.width(IrisDimens.space4))
            com.iris.localai.ui.components.FitText(title, style = IrisType.rowStrong, color = white, modifier = Modifier.weight(1f))
            if (apiRunning) {
                Text("API", style = IrisType.micro.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = white, maxLines = 1)
                Spacer(Modifier.width(IrisDimens.space4))
            }
            val dot = when (DrawerMonitor.dot(model, generating)) {
                DrawerMonitor.Dot.BUSY -> white
                DrawerMonitor.Dot.OK -> c.success
                DrawerMonitor.Dot.OFF -> white.copy(alpha = 0.4f)
            }
            StatusDot(dot, active = generating || model == DrawerMonitor.Model.LOADING, size = 7.dp)
        }
        Spacer(Modifier.weight(1f))
        // 3.5.4（I-051）：去字，只留两条进度条（CPU / RAM）；模型状态看右上状态点，完整读数在读屏文字里。
        MonitorBar("CPU", DrawerMonitor.cpuFraction(snap.cpuPercent), soft, white)
        Spacer(Modifier.height(IrisDimens.space4))
        MonitorBar("RAM", DrawerMonitor.memFraction(snap.availMemBytes, snap.totalMemBytes), soft, white)
    }
}

/** 3.5.4（I-051）：监控卡里的一条：左标签、右百分比，下面一条圆头进度条（白色、半透明槽）。 */
@Composable
private fun MonitorBar(label: String, fraction: Float?, soft: Color, strong: Color) {
    val anim by androidx.compose.animation.core.animateFloatAsState(fraction ?: 0f, IrisMotion.Color.float(), label = "monBar")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = IrisType.micro, color = soft, maxLines = 1, modifier = Modifier.weight(1f))
            Text(DrawerMonitor.percent(fraction), style = IrisType.micro.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = strong, maxLines = 1)
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(DrawerMonitor.BAR_DP.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
            drawRoundRect(strong.copy(alpha = 0.28f), cornerRadius = r)
            if (fraction != null) {
                val w = size.width * anim.coerceIn(DrawerMonitor.BAR_MIN, 1f)
                drawRoundRect(strong, size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = r)
            }
        }
    }
}

/**
 * 3.5.1 聊天记录卡标题行：左标题，中间日期（I-044，列表顶部那条的年月日，跳字），右回收站按钮。
 * 3.5.1 第 4 包（I-045）：回收站按钮是开关——点了标题变「回收站」、按钮呈选中态（主题主色底、白图标），列表原地换成回收站记录；再点切回。
 * 按钮只放图标 + 条数（不放「回收站」三个字），长语言下标题行也放得下日期。
 */
@Composable
private fun HistoryHeader(
    trashMode: Boolean, trashCount: Int, tile: Color, accent: Color, onTrash: () -> Unit,
    date: @Composable () -> Unit, modifier: Modifier,
) {
    val c = Iris.colors
    val label = if (trashMode) I18n.s(R.string.trash352_back) else if (trashCount == 0) I18n.s(R.string.chat_2896bd) else I18n.s(R.string.chat_e25eb2, trashCount)
    Row(modifier.padding(start = IrisDimens.space16, end = DrawerBento.INNER_PAD_DP.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (trashMode) I18n.s(R.string.chat_2896bd) else I18n.s(R.string.b351_history),
            style = IrisType.rowStrong, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(IrisDimens.space8))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { date() }
        val bg by animateColorAsState(if (trashMode) accent else tile, IrisMotion.standard(), label = "trashBtn")
        val fg = if (trashMode) Color.White else c.glyph
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .clickable(onClickLabel = label, onClick = onTrash)
                .semantics { stateDescription = if (trashMode) I18n.s(R.string.trash352_on) else "" }
                .padding(horizontal = IrisDimens.space8, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.DeleteOutline, label, tint = fg, modifier = Modifier.size(IrisDimens.iconSmall))
            if (trashCount > 0) {
                Spacer(Modifier.width(IrisDimens.space4))
                Text(trashCount.toString(), style = IrisType.caption, color = if (trashMode) Color.White else c.textSecondary, maxLines = 1)
            }
        }
    }
}

/** Rounded search field with leading icon and a clear button. */
@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, fill: Color = Color.Unspecified) {
    val c = Iris.colors
    // 3.5.1：便当格左上卡里的一条（44 dp、与外卡同心的圆角），外边距由卡片给。
    Row(
        Modifier
            .fillMaxWidth()
            .height(DrawerBento.BAR_HEIGHT_DP.dp)
            .clip(BentoInnerShape)
            .background(if (fill != Color.Unspecified) fill else c.surfaceVariant)
            .padding(start = DrawerBento.SEARCH_START_DP.dp, end = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = c.glyph, modifier = Modifier.size(DrawerBento.SEARCH_ICON_DP.dp))
        Spacer(Modifier.width(IrisDimens.space8))
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = IrisType.body.copy(color = c.text), cursorBrush = SolidColor(c.text),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    // 3.5.1 第 4 包（I-046）：占位字单行（以前长语言会换成两行把条撑乱）
                    if (value.isEmpty()) com.iris.localai.ui.components.FitText(placeholder, style = IrisType.body, color = c.textTertiary)
                    inner()
                }
            },
        )
        AnimatedVisibility(value.isNotEmpty(), enter = IrisMotion.fadeIn(), exit = IrisMotion.fadeOut()) {
            PressableIcon(Icons.Outlined.Close, I18n.s(R.string.chat_4403fc), size = 36.dp, iconSize = IrisDimens.iconSmall, tint = c.glyph) { onChange("") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationItem(
    s: ConversationSummary,
    selected: Boolean,
    modifier: Modifier = Modifier,
    running: Boolean = false,
    /** 拖动中 0→1：浮起（阴影 + 微放大 + 不透明底，盖住邻行文字）。 */
    lift: Float = 0f,
    selecting: Boolean = false,
    checked: Boolean = false,
    /** 统一手势（短按 / 长按进多选 / 之后拖动排序）；有它时不再挂 combinedClickable。 */
    dragModifier: Modifier? = null,
    pressSource: MutableInteractionSource? = null,
    onLongPressSelect: () -> Unit = {},
    onToggle: () -> Unit = {},
    onClick: () -> Unit,
    onSelect: () -> Unit = {},
) {
    val c = Iris.colors
    val bg by animateColorAsState(
        when { selecting && checked -> c.accentContainer; !selecting && selected -> c.surfaceVariant; else -> Color.Transparent },
        IrisMotion.standard(), label = "convBg",
    )
    val haptic = com.iris.localai.ui.feedback.rememberIrisFeedback()
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = IrisDimens.space8, vertical = IrisSpace.XS)
                .heightIn(min = 44.dp)
                .then(
                    if (lift > 0f) Modifier
                        .graphicsLayer {
                            shadowElevation = 8.dp.toPx() * lift
                            shape = BentoInnerShape
                            clip = false
                            val sc = 1f + 0.02f * lift
                            scaleX = sc; scaleY = sc
                        }
                        .background(c.surface, BentoInnerShape)
                    else Modifier,
                )
                .clip(BentoInnerShape)
                .background(bg)
                .then(
                    if (dragModifier != null) Modifier
                        .semantics(mergeDescendants = true) {
                            val open = onClick
                            this.onClick(label = null, action = { open(); true })
                            onLongClick(I18n.s(R.string.chat_443f46)) { onLongPressSelect(); true }
                        }
                        .then(if (pressSource != null) Modifier.indication(pressSource, LocalIndication.current) else Modifier)
                        .then(dragModifier)
                    else Modifier.combinedClickable(
                        onClick = if (selecting) onToggle else onClick,
                        onLongClick = { haptic.perform(FeedbackEvent.LONG_PRESS); if (selecting) onToggle() else onSelect() },
                        onLongClickLabel = I18n.s(R.string.chat_443f46),
                    ),
                )
                .padding(horizontal = IrisDimens.space12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                selecting,
                enter = fadeIn(IrisMotion.enter()) + androidx.compose.animation.expandHorizontally(IrisMotion.Snappy.size()),
                exit = fadeOut(IrisMotion.standard()) + androidx.compose.animation.shrinkHorizontally(IrisMotion.Snappy.size()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IrisRadio(checked)
                    Spacer(Modifier.width(IrisSpace.S))
                }
            }
            if (s.pinned) {
                Icon(Icons.Outlined.PushPin, null, tint = c.glyph, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(IrisDimens.space6))
            }
            Text(
                s.title.ifBlank { I18n.s(R.string.chat_1ac07a) }, style = if (selected) IrisType.rowStrong else IrisType.body, color = c.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            // this conversation's reply keeps running while another one is shown.
            if (running) {
                Spacer(Modifier.width(IrisDimens.space6))
                Text(I18n.s(R.string.chat_d679ae), style = IrisType.caption, color = c.accent, maxLines = 1)
            }
        }
    }
}

/** 3.5.1 多选操作方块（与工具方块同大小、同圆角，占同一位置）。 */
@Composable
private fun SelectAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, tile: Color,
    destructive: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val c = Iris.colors
    val tint = when { !enabled -> c.textTertiary.copy(alpha = 0.5f); destructive -> c.danger; else -> c.text }
    Column(
        modifier
            .clip(BentoInnerShape)
            .background(tile)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = IrisDimens.space4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(IrisDimens.iconMedium))
        Spacer(Modifier.height(IrisDimens.space4))
        com.iris.localai.ui.components.FitText(label, style = IrisType.caption, color = tint, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** 当前列表的滚动条滑块（px）；内容不超过视口 → null。在指针 / 绘制阶段调用，不在组合里读。 */
private fun drawerThumb(state: androidx.compose.foundation.lazy.LazyListState, minThumbPx: Float): DrawerScrollbar.Thumb? {
    val li = state.layoutInfo
    val vis = li.visibleItemsInfo
    if (vis.isEmpty()) return null
    return DrawerScrollbar.thumb(
        state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, vis.size, vis.sumOf { it.size },
        li.totalItemsCount, li.viewportSize.height, minThumbPx,
    )
}

/**
 * 3.5.1 第 2 包的细滚动条，3.5.1 第 4 包（I-049）抽成独立小组件：「是否在滚 / 在拖」只在这里读（重组只到这里），
 * 滑块位置在绘制阶段读，滑动中不触发任何重组。
 */
@Composable
private fun DrawerScrollbarOverlay(
    state: androidx.compose.foundation.lazy.LazyListState,
    dragging: androidx.compose.runtime.State<Boolean>,
    color: Color,
    minThumbPx: Float,
    modifier: Modifier,
) {
    val reduce = LocalReduceMotion.current
    val active = state.isScrollInProgress || dragging.value
    val alpha by animateFloatAsState(
        if (active) DrawerScrollbar.ACTIVE_ALPHA else DrawerScrollbar.IDLE_ALPHA,
        if (reduce) snap() else IrisMotion.standard(), label = "drawerScrollbar",
    )
    Spacer(
        modifier.drawBehind {
            val t = drawerThumb(state, minThumbPx) ?: return@drawBehind
            val w = DrawerScrollbar.WIDTH_DP.dp.toPx()
            val edge = DrawerScrollbar.EDGE_DP.dp.toPx()
            drawRoundRect(
                color.copy(alpha = alpha),
                topLeft = androidx.compose.ui.geometry.Offset(size.width - edge - w, t.top),
                size = androidx.compose.ui.geometry.Size(w, t.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f, w / 2f),
            )
        },
    )
}

/**
 * 3.5.1 第 4 包（I-044）：标题旁的日期——列表顶部那条的年月日，数字跳字（[com.iris.localai.ui.motion.RollingText]，只滚变了的位）。
 * 首个可见下标 → [DrawerDates.topKey] 查表（O(1)），用 derivedStateOf 只在「日」变了时重组这一个小组件；没有记录不显示。
 */
@Composable
private fun DrawerDateTicker(state: androidx.compose.foundation.lazy.LazyListState, days: IntArray) {
    val c = Iris.colors
    val key by remember(state, days) { androidx.compose.runtime.derivedStateOf { DrawerDates.topKey(days, state.firstVisibleItemIndex) } }
    val k = key ?: return
    val lang = remember { I18n.s(R.string.lang_code) }
    val nowYear = remember { java.time.LocalDate.now().year }
    val text = remember(k, lang, nowYear) { DrawerDates.format(k, lang, nowYear) }
    com.iris.localai.ui.motion.RollingText(text, style = IrisType.caption, color = c.textSecondary)
}

/**
 * 3.5.1 第 4 包（I-045）：回收站记录，原地显示在聊天记录卡里（不再弹窗）。第 0 行是提示（保留天数）+「清空」，
 * 每条：标题、几天后删除、恢复、彻底删除。
 */
@Composable
private fun TrashList(
    entries: List<TrashEntry>,
    state: androidx.compose.foundation.lazy.LazyListState,
    now: Long,
    onRestore: (String) -> Unit,
    onPurge: (String) -> Unit,
    onEmpty: () -> Unit,
) {
    val c = Iris.colors
    val reduce = LocalReduceMotion.current
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = IrisDimens.space8)) {
        item(key = "trash-hint", contentType = 0) {
            Row(
                Modifier.fillMaxWidth().padding(start = IrisDimens.space16, end = IrisDimens.space8, top = IrisDimens.space4, bottom = IrisDimens.space4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    I18n.s(R.string.chat_2b9512, com.iris.localai.data.TrashPolicy.KEEP_DAYS), style = IrisType.caption, color = c.textTertiary,
                    modifier = Modifier.weight(1f),
                )
                if (entries.isNotEmpty()) IrisButton(I18n.s(R.string.chat_288f0c), onEmpty, style = IrisButtonStyle.Text, compact = true, destructive = true)
            }
        }
        if (entries.isEmpty()) {
            item(key = "trash-empty", contentType = 1) {
                Text(
                    I18n.s(R.string.chat_4a409f), style = IrisType.body, color = c.textSecondary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space24),
                )
            }
        }
        itemsIndexed(entries, key = { _, e -> "t-" + e.id }, contentType = { _, _ -> 2 }) { _, e ->
            // 3.5.2：同聊天记录，不做淡入 / 淡出（[DrawerListMotion]）
            val anim = if (reduce) Modifier else Modifier.animateItem(
                fadeInSpec = null, placementSpec = IrisMotion.Gentle.offset(), fadeOutSpec = null,
            )
            Row(
                anim.fillMaxWidth().padding(horizontal = IrisDimens.space8, vertical = IrisSpace.XS).heightIn(min = 44.dp)
                    .padding(start = IrisDimens.space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(e.title.ifBlank { I18n.s(R.string.chat_1ac07a) }, style = IrisType.body, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(I18n.s(R.string.chat_cab824, com.iris.localai.data.TrashPolicy.daysLeft(e.deletedAt, now)), style = IrisType.caption, color = c.textTertiary, maxLines = 1)
                }
                PressableIcon(Icons.Outlined.Restore, I18n.s(R.string.chat_c7db6d), size = 40.dp, iconSize = IrisDimens.iconMedium, tint = c.accent) { onRestore(e.id) }
                PressableIcon(Icons.Outlined.DeleteForever, I18n.s(R.string.chat_2f4aad), size = 40.dp, iconSize = IrisDimens.iconMedium, tint = c.danger) { onPurge(e.id) }
            }
        }
    }
}
