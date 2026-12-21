package com.iris.localai.ui.chat

/**
 * 4.0.0 Beta3（V4 计划第 5 条「润色」，RJ 12-21 18:07 说明）：语音输入松手后，把口语整理成正常句子，
 * 听错的字按上下文改回来（「鸡缸」→「鸡蛋」）。
 * 省资源（RJ「我不喜欢太消耗资源」）：只用已经加载好的模型，不为它单独加载；模型在忙、没加载、这段太长就只走规则（DictationPolish）。
 * 不开思考、输出上限按原文长度算。纯函数部分在这里，单测。提示词照 3.7.6 中文骨架：身份 → # 规则。
 */
object TextPolish {
    const val SYSTEM = "你是语音输入整理助手。用户给的是语音识别出来的一段口语。\n" +
        "# 规则\n" +
        "- 整理成通顺的正常句子：去掉语气词（嗯、呃、那个、就是说）和重复，补上标点\n" +
        "- 识别听错的字词按上下文改成对的，比如「买两个鸡缸」改成「买两个鸡蛋」\n" +
        "- 说话人自己改口的（「不对，是…」）只留改过的说法\n" +
        "- 不改意思、不扩写、不回答问题，保留原来的语言和人称\n" +
        "- 只输出整理好的这句话，不加引号、不加说明"

    /** 太长的只走规则（模型整理一长段又慢又费电）。 */
    const val MAX_CHARS = 300
    /** 太短的（几个字）没必要动模型。 */
    const val MIN_CHARS = 4

    fun maxTokens(text: String): Int = (text.length * 3 / 2 + 32).coerceIn(48, 512)

    /** 去掉思考块、前言、包在外面的引号；结果空了返回 null（保留规则整理的结果）。 */
    fun clean(out: String): String? {
        var s = out.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)^.*</think>"), "").trim()
        s = s.replace(Regex("^(整理后(的句子|的文字)?|润色后(的文字|的文本|的内容)?|修改后|改写后|Polished( text)?)\\s*[:：]\\s*", RegexOption.IGNORE_CASE), "").trim()
        val pairs = listOf("\"" to "\"", "“" to "”", "「" to "」", "『" to "』", "'" to "'")
        for ((a, b) in pairs) if (s.length >= 2 && s.startsWith(a) && s.endsWith(b) && s.indexOf(b, a.length) == s.length - b.length) { s = s.substring(a.length, s.length - b.length).trim(); break }
        return s.ifBlank { null }
    }

    /** 这段要不要交给模型：有字、不太短、不太长。 */
    fun accepts(text: String): Boolean = text.trim().length in MIN_CHARS..MAX_CHARS

    /** 模型输出离谱（比原文长太多 = 多半在回答或扩写）就不用。 */
    fun plausible(raw: String, out: String): Boolean = out.length <= raw.length * 2 + 10
}
