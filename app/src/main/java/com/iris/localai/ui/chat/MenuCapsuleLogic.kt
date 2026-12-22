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
    /** 4.0.0 Beta4 第 6 包：行与行之间的分隔（1dp 线 + 上下各 4dp），布局和命中测试共用。 */
    const val DIVIDER_LINE_DP = 1
    const val DIVIDER_PAD_DP = 4
    const val DIVIDER_DP = DIVIDER_LINE_DP + DIVIDER_PAD_DP * 2

    /**
     * 4.0.0 Beta4 第 6 包（RJ「灵敏度和跟手不好」）：按住 ☰ 250ms 就掉出胶囊（原来用系统长按超时，一般 400–500ms）；
     * 往下拖只要半个 touchSlop 就拉出（点按、右拖开历史、横向 / 向上放弃仍按完整 touchSlop）。
     */
    const val LONG_PRESS_MS = 250L
    const val DRAG_SLOP_FACTOR = 0.5f
    fun dragSlop(slop: Float): Float = slop * DRAG_SLOP_FACTOR

    /** 手指在胶囊左右两侧各 16dp 内仍算在胶囊上（滑的时候手指常偏出窄条）。 */
    const val X_TOLERANCE_DP = 16

    /** 展开 / 收起动画：短、不回弹。展开 180ms 减速，收起 120ms 加速。 */
    const val OPEN_MS = 180
    const val CLOSE_MS = 120
    /** 展开曲线：三次减速 1-(1-t)³，单调、不超过 1（没有回弹）。 */
    fun openEase(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }
    /** 收起曲线：二次加速 t²，单调、不超过 1。 */
    fun closeEase(t: Float): Float { val u = t.coerceIn(0f, 1f); return u * u }

    /** 第 [i] 行顶边离竖条内容顶的距离（dp）：上内边距 + 前面的行 + 前面（含本行上方）的分隔。 */
    fun rowTopDp(list: List<Entry>, i: Int): Float {
        var dividers = 0
        for (k in 0..minOf(i, list.size - 1)) if (dividerBefore(list, k)) dividers++
        return (PAD_DP + i * ROW_DP + dividers * DIVIDER_DP).toFloat()
    }

    /** 竖条内容的完整高度（dp）：上下内边距 + 所有行 + 所有分隔。 */
    fun contentHeightDp(list: List<Entry>): Float {
        val dividers = list.indices.count { dividerBefore(list, it) }
        return (PAD_DP * 2 + list.size * ROW_DP + dividers * DIVIDER_DP).toFloat()
    }

    /**
     * 4.0.0 Beta4 第 6 包：按「展开完成后的最终布局」算手指落在哪一行（不用动画途中量到的边界，胶囊还在展开时就能滑选）。
     * [left] / [top] = 竖条最终的左边、顶边（根坐标像素），[dp] = 1dp 的像素数；x 在竖条左右各 [xTolDp] 内都算。
     * 不在任何行（分隔、内边距、竖条外）/ 该行置灰 → -1。
     */
    fun hitLayout(x: Float, y: Float, left: Float, top: Float, dp: Float, list: List<Entry>, xTolDp: Int = X_TOLERANCE_DP): Int {
        if (list.isEmpty() || dp <= 0f) return -1
        val right = left + WIDTH_DP * dp
        val tol = xTolDp * dp
        if (x < left - tol || x > right + tol) return -1
        val tops = FloatArray(list.size) { top + rowTopDp(list, it) * dp }
        val bottoms = FloatArray(list.size) { tops[it] + ROW_DP * dp }
        return hit(x.coerceIn(left, right), y, left, right, tops, bottoms, BooleanArray(list.size) { list[it].enabled })
    }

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

/** 4.0.0 Beta4 第 6 包：无痕标识的尺寸（原实心胶囊：上下 6dp + 17sp 行高 ≈ 29dp 高、左右 14dp、图标 16dp）。 */
internal object IncognitoBadgeSpec {
    const val HEIGHT_DP = 22
    const val PAD_H_DP = 8
    const val ICON_DP = 14
    const val TOP_GAP_DP = 2
}

/** 3.5.2（I-048）无痕模式的规则（纯函数）。 */
internal object IncognitoRule {
    /** 这个对话的保存要不要挡掉：它就是正在无痕的那个。 */
    fun blocksSave(convId: String, incognitoId: String?): Boolean = incognitoId != null && convId == incognitoId

    /** 屏幕上的对话是不是无痕的。 */
    fun isOn(incognitoId: String?, shownId: String): Boolean = incognitoId != null && incognitoId == shownId
}
