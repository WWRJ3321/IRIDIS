package com.iris.localai.ui.chat

import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout

/**
 * 3.6.5（RJ 12-15 方案 E）：新输入框——文字区在上，工具一排在下：＋ · 智能体 / 思考 / 技能 · 右边语音 / 发送。
 * 3.6.5 第二包：按钮全用原来的 [ComposerPill]（关着＝同色小圆钮只有图标，开着＝蓝色胶囊带字），不再用点阵字和描边胶囊。
 */
object ComposerModernStyle {
    private val TOOLS = listOf(HomeItem.AGENT, HomeItem.THINK, HomeItem.SKILLS)

    /** 工具行要放哪些按钮：按自定布局的顺序取智能体 / 技能 / 思考，语音单独放右边，其它不要。 */
    fun tools(layout: HomeLayout): List<HomeItem> {
        val picked = listOf(HomeLayout.Row.UPPER, HomeLayout.Row.LOWER)
            .flatMap { layout.start(it) + layout.end(it) }
            .filter { it in TOOLS }
        return picked + (TOOLS - picked.toSet())
    }

    /** 是不是新输入框工具行里能拖动排序的按钮。 */
    fun isTool(item: HomeItem): Boolean = item in TOOLS

    /**
     * 3.6.5 第五包（RJ「主页布局设置要重新跟主页的输入框挂钩」）：布局页里把 [item] 拖到工具行第 [index] 位。
     * 只在三个工具原来占着的格子里换顺序（每排个数不变，不会超上限）；没放进布局的工具不动。
     */
    fun reorder(layout: HomeLayout, item: HomeItem, index: Int): HomeLayout {
        if (item !in TOOLS) return layout
        val placed = listOf(HomeLayout.Row.UPPER, HomeLayout.Row.LOWER).flatMap { layout.start(it) + layout.end(it) }.filter { it in TOOLS }
        if (item !in placed) return layout
        val order = (placed - item).toMutableList().also { it.add(index.coerceIn(0, it.size), item) }
        if (order == placed) return layout
        val q = ArrayDeque(order)
        fun swap(l: List<HomeItem>) = l.map { if (it in TOOLS) q.removeFirst() else it }
        val rows = layout.rows.toMutableMap()
        for (r in listOf(HomeLayout.Row.UPPER, HomeLayout.Row.LOWER)) {
            val sd = rows[r] ?: continue
            val st = swap(sd.start); val en = swap(sd.end)
            rows[r] = HomeLayout.Sides(st, en)
        }
        return HomeLayout(rows)
    }
}
