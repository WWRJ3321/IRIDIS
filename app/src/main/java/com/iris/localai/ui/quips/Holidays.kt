package com.iris.localai.ui.quips

import java.time.LocalDate
import java.time.MonthDay

/**
 * 3.2.0 节日彩蛋：节日当天，空对话页的「有什么可以帮你？」换成节日问候，等待时的闲言碎语也会插一句。
 * 公历节日按月日；春节 / 除夕 / 元宵 / 端午 / 中秋按查表（2026–2030），表外年份不显示农历节日。
 * 只有中文（简 / 繁）和英文有节日文案，其他界面语言照旧。纯 JVM（单测）。
 */
object Holidays {
    enum class Day { NEW_YEAR, NEW_YEARS_EVE_LUNAR, SPRING, LANTERN, VALENTINE, APRIL_FOOL, LABOUR, CHILDREN, DRAGON_BOAT, MID_AUTUMN, NATIONAL, HALLOWEEN, CHRISTMAS_EVE, CHRISTMAS, YEAR_END }

    private val FIXED = mapOf(
        MonthDay.of(1, 1) to Day.NEW_YEAR,
        MonthDay.of(2, 14) to Day.VALENTINE,
        MonthDay.of(4, 1) to Day.APRIL_FOOL,
        MonthDay.of(5, 1) to Day.LABOUR,
        MonthDay.of(6, 1) to Day.CHILDREN,
        MonthDay.of(10, 1) to Day.NATIONAL,
        MonthDay.of(10, 31) to Day.HALLOWEEN,
        MonthDay.of(12, 24) to Day.CHRISTMAS_EVE,
        MonthDay.of(12, 25) to Day.CHRISTMAS,
        MonthDay.of(12, 31) to Day.YEAR_END,
    )

    /** 春节（正月初一）。除夕 = 前一天，元宵 = 后 14 天。 */
    private val SPRING = listOf("2026-02-17", "2027-02-06", "2028-01-26", "2029-02-13", "2030-02-03").map(LocalDate::parse)
    private val DRAGON = listOf("2026-06-19", "2027-06-09", "2028-05-28", "2029-06-16", "2030-06-05").map(LocalDate::parse)
    private val AUTUMN = listOf("2026-09-25", "2027-09-15", "2028-10-03", "2029-09-22", "2030-09-12").map(LocalDate::parse)

    fun of(date: LocalDate): Day? {
        if (date in SPRING) return Day.SPRING
        if (date.plusDays(1) in SPRING) return Day.NEW_YEARS_EVE_LUNAR
        if (date.minusDays(14) in SPRING) return Day.LANTERN
        if (date in DRAGON) return Day.DRAGON_BOAT
        if (date in AUTUMN) return Day.MID_AUTUMN
        return FIXED[MonthDay.from(date)]
    }

    private val ZH = mapOf(
        Day.NEW_YEAR to "新年快乐！今年想做点什么？",
        Day.NEW_YEARS_EVE_LUNAR to "除夕快乐，年夜饭吃了吗？",
        Day.SPRING to "新春快乐！有什么可以帮你？",
        Day.LANTERN to "元宵快乐，汤圆吃了吗？",
        Day.VALENTINE to "情人节快乐，要帮忙写情话吗？",
        Day.APRIL_FOOL to "今天说的话，可别全当真～",
        Day.LABOUR to "劳动节快乐，今天少干点活",
        Day.CHILDREN to "儿童节快乐，今天谁都可以是小朋友",
        Day.DRAGON_BOAT to "端午安康，粽子甜的还是咸的？",
        Day.MID_AUTUMN to "中秋快乐，月亮今天最圆",
        Day.NATIONAL to "国庆快乐，假期去哪儿玩？",
        Day.HALLOWEEN to "不给糖就捣蛋！有什么可以帮你？",
        Day.CHRISTMAS_EVE to "平安夜快乐，今晚平平安安",
        Day.CHRISTMAS to "圣诞快乐！有什么可以帮你？",
        Day.YEAR_END to "今年最后一天，辛苦了",
    )
    private val TW = mapOf(
        Day.NEW_YEAR to "新年快樂！今年想做點什麼？",
        Day.NEW_YEARS_EVE_LUNAR to "除夕快樂，年夜飯吃了嗎？",
        Day.SPRING to "新春快樂！有什麼可以幫你？",
        Day.LANTERN to "元宵快樂，湯圓吃了嗎？",
        Day.VALENTINE to "情人節快樂，要幫忙寫情話嗎？",
        Day.APRIL_FOOL to "今天說的話，可別全當真～",
        Day.LABOUR to "勞動節快樂，今天少做點事",
        Day.CHILDREN to "兒童節快樂，今天誰都可以是小朋友",
        Day.DRAGON_BOAT to "端午安康，粽子甜的還是鹹的？",
        Day.MID_AUTUMN to "中秋快樂，月亮今天最圓",
        Day.NATIONAL to "假期快樂，想去哪兒玩？",
        Day.HALLOWEEN to "不給糖就搗蛋！有什麼可以幫你？",
        Day.CHRISTMAS_EVE to "平安夜快樂，今晚平平安安",
        Day.CHRISTMAS to "聖誕快樂！有什麼可以幫你？",
        Day.YEAR_END to "今年最後一天，辛苦了",
    )
    private val EN = mapOf(
        Day.NEW_YEAR to "Happy New Year! What's first?",
        Day.NEW_YEARS_EVE_LUNAR to "Happy Lunar New Year's Eve!",
        Day.SPRING to "Happy Lunar New Year!",
        Day.LANTERN to "Happy Lantern Festival!",
        Day.VALENTINE to "Happy Valentine's Day. Need a love note?",
        Day.APRIL_FOOL to "Don't believe everything today ;)",
        Day.LABOUR to "Happy Labour Day. Take it easy",
        Day.CHILDREN to "Happy Children's Day!",
        Day.DRAGON_BOAT to "Happy Dragon Boat Festival!",
        Day.MID_AUTUMN to "Happy Mid-Autumn! Full moon tonight",
        Day.NATIONAL to "Happy holiday! Going anywhere?",
        Day.HALLOWEEN to "Trick or treat! How can I help?",
        Day.CHRISTMAS_EVE to "Happy Christmas Eve",
        Day.CHRISTMAS to "Merry Christmas! How can I help?",
        Day.YEAR_END to "Last day of the year. Well done",
    )

    /** Holiday greeting for [lang] on [date], or null (no holiday / language without holiday lines). */
    fun greeting(date: LocalDate, lang: String): String? {
        val d = of(date) ?: return null
        return when {
            lang == "zh-TW" -> TW[d]
            lang.startsWith("zh") -> ZH[d]
            lang.startsWith("en") -> EN[d]
            else -> null
        }
    }
}
