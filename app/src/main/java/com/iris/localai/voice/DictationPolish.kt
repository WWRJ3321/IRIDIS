package com.iris.localai.voice

/**
 * 4.0.0 Beta2 语音输入自动美化（V4 计划第 16 条）：松手定稿后、填进输入框前，按规则清一遍，
 * 不调模型（零延迟、离线）。只动中文：去「嗯 / 呃」、口吃重复、汉字间空格改逗号、句末补标点。
 * 英文等其他文字原样保留。
 */
object DictationPolish {
    private const val CJK = "\\p{IsHan}"
    private val LAUGH = setOf('哈', '呵', '嘿', '嘻', '啦', '哦', '噢')
    private val FILLER = Regex("[嗯呃]+[，,、。 ]?")
    private val ONLY_FILLER = Regex("^[嗯呃啊哦噢\\s，,。.！!？?…~～]+$")
    private val REPEAT_WORD = Regex("($CJK{2,4})\\1+")
    private val REPEAT_CHAR = Regex("($CJK)\\1{2,}")
    private val CJK_SPACE = Regex("(?<=$CJK)[ \\u3000]+(?=$CJK)")
    private val CJK_COMMA = Regex("(?<=$CJK),(?=$CJK)")
    private val DOUBLE_PUNCT = Regex("([，。？！、])[，。、]+")
    private val QUESTION_END = Regex("(吗|呢|么|嘛)$")
    private val QUESTION_START = Regex("^(为什么|怎么|是不是|能不能|可不可以|要不要|有没有)")

    fun polish(text: String): String {
        var t = text.trim()
        if (t.isEmpty() || !t.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }) return t
        // 4.0.0 Beta3（RJ 12-21「万一我真的想说嗯、呃」）：整句只有嗯 / 呃（加标点）就是想说这个，原样保留
        if (ONLY_FILLER.matches(t)) return t
        t = FILLER.replace(t, "")
        t = REPEAT_WORD.replace(t) { it.groupValues[1] }
        t = REPEAT_CHAR.replace(t) { m -> if (m.groupValues[1][0] in LAUGH) m.value else m.groupValues[1] }
        t = CJK_SPACE.replace(t, "，")
        t = CJK_COMMA.replace(t, "，")
        t = DOUBLE_PUNCT.replace(t) { it.groupValues[1] }
        t = t.trim().trimStart('，', '、', '。')
        if (t.isEmpty()) return t
        val last = t.last()
        if (Character.UnicodeScript.of(last.code) == Character.UnicodeScript.HAN && t.length >= 4) {
            t += if (QUESTION_END.containsMatchIn(t) || QUESTION_START.containsMatchIn(t)) "？" else "。"
        }
        return t
    }
}
