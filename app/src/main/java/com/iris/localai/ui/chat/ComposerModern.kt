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
}
