package com.iris.localai.ui.chat

/**
 * 4.0.0 Beta3（V4 计划第 5 条「润色自己的文案」）：输入框 ＋ 菜单 ›「润色」，用已加载的模型把输入框里的字改通顺，
 * 改完直接替换输入框（不发出去、不进对话记录）。纯函数部分在这里，单测。
 * 提示词照 3.7.6 的中文骨架：身份 → # 规则。
 */
object TextPolish {
    const val SYSTEM = "你是文字润色助手。\n" +
        "# 规则\n" +
        "- 只润色用户给的这段文字：改得通顺自然，改错字、标点和不顺的句子\n" +
        "- 保留原意、语气、人称和语言（英文还是英文），不扩写、不加新内容\n" +
        "- 不回答、不解释，不加引号、标题或「润色后」之类的前言，只输出润色后的全文"

    /** 太长的不润色（一次生成太久，也容易被截断）。 */
    const val MAX_CHARS = 2000

    fun maxTokens(text: String): Int = (text.length * 2 + 64).coerceIn(64, 2048)

    /** 去掉思考块、前言、包在外面的引号；结果空了返回 null（保留原文）。 */
    fun clean(out: String): String? {
        var s = out.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)^.*</think>"), "").trim()
        s = s.replace(Regex("^(润色后(的文字|的文本|的内容)?|修改后|改写后|Polished( text)?)\\s*[:：]\\s*", RegexOption.IGNORE_CASE), "").trim()
        val pairs = listOf("\"" to "\"", "“" to "”", "「" to "」", "『" to "』", "'" to "'")
        for ((a, b) in pairs) if (s.length >= 2 && s.startsWith(a) && s.endsWith(b) && s.indexOf(b, a.length) == s.length - b.length) { s = s.substring(a.length, s.length - b.length).trim(); break }
        return s.ifBlank { null }
    }

    /** 能不能润色：有字、不太长。 */
    fun accepts(text: String): Boolean = text.isNotBlank() && text.length <= MAX_CHARS
}
