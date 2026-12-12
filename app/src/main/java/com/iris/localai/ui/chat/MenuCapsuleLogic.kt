package com.iris.localai.ui.chat

import com.iris.localai.data.ConversationSummary
import kotlin.math.abs

/**
 * 3.5.2（I-048，RJ 12-11 20:25 / 21:05 定）：主页左上角 ☰ 的下拉胶囊——纯逻辑（单测直接测，不碰 Compose）。
 *
 * 点一下 ☰ 仍开侧边栏；长按、或按住往下拖，从按钮处往下「掉」出一个竖向圆角胶囊（浮层，背后轻压暗）。
 * 胶囊只管当前对话：① 最近 3 个对话（快速切换）② 无痕模式 ③ 导出 / 分享 ④ 重命名 ⑤ 删除（确认、进回收站）。
 * 没有当前对话（空的新对话）时 ③④⑤ 置灰。按住下拖时手指滑过哪项高亮、松手执行；点开模式下点哪项执行，点外面收起。
 * 界面在 MenuCapsule.kt。
 */
internal object MenuCapsule {
    enum class Kind { RECENT, INCOGNITO, EXPORT, RENAME, DELETE }

    /** 胶囊里的一行。[id] / [title] 只给 RECENT 用。 */
    data class Entry(val kind: Kind, val enabled: Boolean = true, val id: String? = null, val title: String = "")

    const val MAX_RECENT = 3
    /** 胶囊宽度、行高、圆角（竖向胶囊：圆角 = 内边距 + 行高的一半，上下两头是半圆）、按钮下方的间距。 */
    // 3.5.5（RJ 12-13）：只要「一条」下来——窄竖条，只有图标（无痕 / 导出 / 重命名 / 删除），不再带最近对话。
    const val WIDTH_DP = 52
    const val ROW_DP = 44
    const val PAD_DP = 4
    const val RADIUS_DP = PAD_DP + ROW_DP / 2
    const val GAP_DP = 8
    /** 背后压暗（浅 / 深色）。 */
    const val DIM_LIGHT = 0.14f
    const val DIM_DARK = 0.30f
    /** 弹性展开：从按钮处 纵向 0.4 / 横向 0.85 长到 1。系统关动画时直接出现。 */
    const val START_SCALE_Y = 0.4f
    const val START_SCALE_X = 0.85f

    /** 最近的对话：除当前对话外，按最后更新时间从新到旧取 [n] 个（置顶 / 自定义顺序都不影响）。 */
    fun recent(list: List<ConversationSummary>, currentId: String?, n: Int = MAX_RECENT): List<ConversationSummary> =
        list.asSequence().filter { it.id != currentId }.sortedByDescending { it.updatedAt }.take(n.coerceAtLeast(0)).toList()

    /**
     * 胶囊的行，从上到下。[hasCurrent] = 屏幕上的对话有内容（空的新对话 → 导出 / 重命名 / 删除置灰）；
     * [incognito] = 当前是无痕对话（开关显示「关闭无痕」，任何时候都能点）；[busy] = 正在回复（这时不能新开无痕）。
     */
    fun entries(recent: List<ConversationSummary>, hasCurrent: Boolean, incognito: Boolean, busy: Boolean): List<Entry> =
        recent.map { Entry(Kind.RECENT, true, it.id, it.title) } + listOf(
            Entry(Kind.INCOGNITO, enabled = incognito || !busy),
            Entry(Kind.EXPORT, enabled = hasCurrent),
            Entry(Kind.RENAME, enabled = hasCurrent),
            Entry(Kind.DELETE, enabled = hasCurrent),
        )

    /** 按住 ☰ 往下拖多远算「拉出胶囊」：竖向超过 touchSlop 且以向下为主。 */
    fun opensByDrag(dx: Float, dy: Float, slop: Float): Boolean = dy > slop && dy > abs(dx)

    /** 按住时手指往别的方向（横向 / 向上）移出 touchSlop：放弃，既不开侧栏也不开胶囊。 */
    fun abandons(dx: Float, dy: Float, slop: Float): Boolean = !opensByDrag(dx, dy, slop) && (abs(dx) > slop || dy < -slop)

    /**
     * 手指（根坐标 y，x 在胶囊宽度内）落在哪一行：[tops] / [bottoms] 是各行上下边；不在任何行 / 该行置灰 → -1。
     * x 不在胶囊里也算 -1。
     */
    fun hit(x: Float, y: Float, left: Float, right: Float, tops: FloatArray, bottoms: FloatArray, enabled: BooleanArray): Int {
        if (x < left || x > right) return -1
        for (i in tops.indices) if (y >= tops[i] && y < bottoms[i]) return if (enabled.getOrElse(i) { false }) i else -1
        return -1
    }

    enum class Release { EXECUTE, STAY_OPEN, CLOSE }

    /**
     * 按住模式下松手：停在某个可用行上 → 执行；一直没碰到任何行（长按后原地松手）→ 胶囊留着，改成点选模式；
     * 碰到过行又移开了 → 收起（当作放弃）。
     */
    fun onRelease(hovered: Int, everHovered: Boolean): Release = when {
        hovered >= 0 -> Release.EXECUTE
        everHovered -> Release.CLOSE
        else -> Release.STAY_OPEN
    }
}

/** 3.5.2（I-048）无痕模式的规则（纯函数）。 */
internal object IncognitoRule {
    /** 这个对话的保存要不要挡掉：它就是正在无痕的那个。 */
    fun blocksSave(convId: String, incognitoId: String?): Boolean = incognitoId != null && convId == incognitoId

    /** 屏幕上的对话是不是无痕的。 */
    fun isOn(incognitoId: String?, shownId: String): Boolean = incognitoId != null && incognitoId == shownId
}
