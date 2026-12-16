package com.iris.localai.ui.chat

import kotlin.math.abs

/**
 * 3.5.2（I-048，RJ 12-11 20:25 / 21:05 定）：主页左上角 ☰ 的下拉胶囊——纯逻辑（单测直接测，不碰 Compose）。
 *
 * 点一下 ☰ 仍开侧边栏；长按、或按住往下拖，从按钮处往下「掉」出一个竖向圆角胶囊（浮层，背后轻压暗）。
 * 胶囊只管当前对话：① 无痕模式 ② 导出 / 分享 ③ 重命名 ④ 删除（确认、进回收站）（3.5.5 起去掉了最近对话）。
 * 没有当前对话（空的新对话）时 ②③④ 置灰。按住下拖时手指滑过哪项高亮、松手执行；点开模式下点哪项执行，点外面收起。
 * 界面在 MenuCapsule.kt。
 */
internal object MenuCapsule {
    enum class Kind { IMAGE_GEN, TOOLBOX, FILES, SETTINGS, INCOGNITO, EXPORT, /** 3.7.0 本对话的文件 */ CHAT_FILES, RENAME, DELETE;
        /** 3.5.7：上半段是工具（跳页），下半段管当前对话。 */
        val isTool: Boolean get() = ordinal < INCOGNITO.ordinal
    }

    /** 胶囊里的一行。 */
    data class Entry(val kind: Kind, val enabled: Boolean = true)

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

    /**
     * 胶囊的行，从上到下。[hasCurrent] = 屏幕上的对话有内容（空的新对话 → 导出 / 重命名 / 删除置灰）；
     * [incognito] = 当前是无痕对话（开关显示「关闭无痕」，任何时候都能点）；[busy] = 正在回复（这时不能新开无痕）。
     */
    fun entries(hasCurrent: Boolean, incognito: Boolean, busy: Boolean): List<Entry> =
        listOf(
            Entry(Kind.INCOGNITO, enabled = incognito || !busy),
            Entry(Kind.EXPORT, enabled = hasCurrent),
            // 3.7.0 聊天文件管理：这个对话里发过的附件和生成的文件
            Entry(Kind.CHAT_FILES, enabled = hasCurrent),
            Entry(Kind.RENAME, enabled = hasCurrent),
            Entry(Kind.DELETE, enabled = hasCurrent),
        )

    /** 3.5.7（RJ 12-13「下拉式侧边栏：右滑历史，下滑工具」）：胶囊顶上的四个工具，永远可用。 */
    val TOOLS: List<Entry> = listOf(Kind.IMAGE_GEN, Kind.TOOLBOX, Kind.FILES, Kind.SETTINGS).map { Entry(it) }

    /** 完整的下拉条：工具在上、对话操作在下（中间一道细分隔，不算一行）。 */
    fun all(hasCurrent: Boolean, incognito: Boolean, busy: Boolean): List<Entry> = TOOLS + entries(hasCurrent, incognito, busy)

    /** 第 [i] 行上方要不要画分隔：工具段和对话段的交界。 */
    fun dividerBefore(list: List<Entry>, i: Int): Boolean = i > 0 && list[i - 1].kind.isTool && !list[i].kind.isTool

    /** 3.5.7：按住 ☰ 往右拖（横向为主、超过 touchSlop）= 打开聊天记录侧栏。 */
    fun opensHistory(dx: Float, dy: Float, slop: Float): Boolean = dx > slop && dx > abs(dy)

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
