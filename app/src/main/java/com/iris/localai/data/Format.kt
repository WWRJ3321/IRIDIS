package com.iris.localai.data

import com.iris.localai.I18n
import com.iris.localai.R
import java.util.Calendar
import java.util.Locale

object Format {
    fun bytes(b: Long): String = when {
        b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024 * 1024))
        b >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", b / (1024.0 * 1024))
        b >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
        else -> "$b B"
    }

    fun params(n: Long): String = when {
        n >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", n / 1e9)
        n >= 1_000_000 -> String.format(Locale.US, "%.0fM", n / 1e6)
        else -> n.toString()
    }

    fun seconds(ms: Long): String =
        if (ms < 10_000) String.format(Locale.US, "%.1f", ms / 1000.0) else (ms / 1000).toString()

    /** Drawer section for a timestamp, ChatGPT-style. */
    fun dateGroup(ts: Long, now: Long = System.currentTimeMillis()): String {
        val today = startOfDay(now)
        val day = 24L * 3600 * 1000
        return when {
            ts >= today -> I18n.s(R.string.data_800dfd)
            ts >= today - day -> I18n.s(R.string.data_2f8d6f)
            ts >= today - 7 * day -> I18n.s(R.string.data_b08715)
            ts >= today - 30 * day -> I18n.s(R.string.data_fc5752)
            else -> {
                val c = Calendar.getInstance().apply { timeInMillis = ts }
                val n = Calendar.getInstance().apply { timeInMillis = now }
                if (c.get(Calendar.YEAR) == n.get(Calendar.YEAR)) I18n.s(R.string.data_69d5be, c.get(Calendar.MONTH) + 1)
                else I18n.s(R.string.data_b8949d, c.get(Calendar.YEAR))
            }
        }
    }

    /**
     * 3.5.1 第 4 包（I-049）：[dateGroup] 的批量版——「今天 / 昨天 / 7 天 / 30 天」的分界与文案只算一次，
     * 更早的按年 / 月缓存，整张列表共用一个 Calendar（侧栏每次数据变化建一次，不在滑动中算）。结果与 [dateGroup] 一致。
     */
    fun dateGrouper(now: Long = System.currentTimeMillis()): (Long) -> String {
        val today = startOfDay(now)
        val day = 24L * 3600 * 1000
        val cal = Calendar.getInstance()
        val nowYear = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
        val fixed = arrayOfNulls<String>(4)
        val older = HashMap<Int, String>()
        fun fixedLabel(i: Int, id: Int): String = fixed[i] ?: I18n.s(id).also { fixed[i] = it }
        return { ts ->
            when {
                ts >= today -> fixedLabel(0, R.string.data_800dfd)
                ts >= today - day -> fixedLabel(1, R.string.data_2f8d6f)
                ts >= today - 7 * day -> fixedLabel(2, R.string.data_b08715)
                ts >= today - 30 * day -> fixedLabel(3, R.string.data_fc5752)
                else -> {
                    cal.timeInMillis = ts
                    val y = cal.get(Calendar.YEAR)
                    val k = if (y == nowYear) cal.get(Calendar.MONTH) + 1 else -y
                    older.getOrPut(k) { if (k > 0) I18n.s(R.string.data_69d5be, k) else I18n.s(R.string.data_b8949d, y) }
                }
            }
        }
    }

    private fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
