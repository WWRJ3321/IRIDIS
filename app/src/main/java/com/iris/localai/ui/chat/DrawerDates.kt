package com.iris.localai.ui.chat

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 3.5.1 第 4 包（I-044，RJ 12-11 20:21 新说明）：侧边栏「聊天记录」标题右边、回收站按钮左边，显示列表顶部那条对话的日期
 * （年月日，同一年省掉年，按各语言习惯写），滑动时随顶部那条变化，数字用「跳字」（里程表式，只滚变了的位）切换。
 * 没有记录时不显示；回收站模式下显示顶部那条的删除日期。
 *
 * 性能（I-049）：每条的「日」在列表数据变化时一次算好（[keysFor]，IntArray），滑动时只按首个可见下标查表（[topKey]，O(1)），
 * 日期没变就不触发重组；格式化结果按「日」缓存在界面里。纯函数，单测直接测。
 */
internal object DrawerDates {
    /** 没有日期（标题行 / 搜索命中等）的占位。 */
    const val NONE = -1

    /** 某时刻在 [zone] 里的「日」：yyyymmdd。 */
    fun dayKey(ts: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val d = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        return d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
    }

    fun year(key: Int): Int = key / 10000
    fun date(key: Int): LocalDate = LocalDate.of(key / 10000, (key / 100) % 100, key % 100)

    /**
     * 每个列表下标的「日」。[stamps] 里 ≤ 0 的（标题行、搜索命中）取它后面最近一条对话的日（标题行代表它下面那组），
     * 后面没有就取前面最近的；全都没有 → 全是 [NONE]。
     */
    fun keysFor(stamps: LongArray, zone: ZoneId = ZoneId.systemDefault()): IntArray {
        val out = IntArray(stamps.size) { if (stamps[it] > 0) dayKey(stamps[it], zone) else NONE }
        var next = NONE
        for (i in out.indices.reversed()) { if (out[i] != NONE) next = out[i] else out[i] = next }
        var prev = NONE
        for (i in out.indices) { if (out[i] != NONE) prev = out[i] else out[i] = prev }
        return out
    }

    /** 列表顶部（首个可见下标）那条的「日」；没有记录 → null（不显示）。 */
    fun topKey(keys: IntArray, firstVisible: Int): Int? {
        if (keys.isEmpty()) return null
        val k = keys[firstVisible.coerceIn(0, keys.size - 1)]
        return k.takeIf { it != NONE }
    }

    /** 各语言的日期写法：同一年 / 跨年。 */
    fun pattern(lang: String, sameYear: Boolean): String = when (lang.substringBefore('-').lowercase(Locale.ROOT)) {
        "zh", "ja" -> if (sameYear) "M月d日" else "y年M月d日"
        "de" -> if (sameYear) "d. MMM" else "d. MMM y"
        "es" -> if (sameYear) "d MMM" else "d MMM y"
        else -> if (sameYear) "MMM d" else "MMM d, y"
    }

    fun locale(lang: String): Locale = when (lang) {
        "zh-CN" -> Locale.SIMPLIFIED_CHINESE
        "zh-TW" -> Locale.TRADITIONAL_CHINESE
        else -> Locale.forLanguageTag(lang.ifBlank { "en" })
    }

    /** 显示文字，例：2026年12月11日 / 12月11日 / Dec 11, 2025 / 11. Dez. 2025。 */
    fun format(key: Int, lang: String, nowYear: Int): String {
        val same = year(key) == nowYear
        return date(key).format(DateTimeFormatter.ofPattern(pattern(lang, same), locale(lang)))
    }
}
