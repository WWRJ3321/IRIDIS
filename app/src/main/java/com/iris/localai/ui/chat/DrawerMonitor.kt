package com.iris.localai.ui.chat

import java.util.Locale

/**
 * 3.5.1 第 2 包：侧边栏左上「监控」卡（RJ 12-11 18:58）。
 * - CPU：只读得到本进程（[com.iris.localai.util.diagnostics.PerfSampler]，进程 CPU 时间差 / 墙钟 / 核数，全核 = 100 %）；
 *   安卓 8 起普通 App 读不到 /proc/stat，所以不显示整机 CPU，标签写明「应用 CPU」。
 * - 内存：本应用占用（VmRSS + VmSwap，与性能浮窗同一口径）/ 设备可用（ActivityManager.availMem）。
 * - 状态：当前模型（已加载 / 加载中 / 未加载）、正在生成 / 空闲、本地 API 是否运行。
 * 只在抽屉打开时采样（[SAMPLE_MS]），关上即停；采样在 IO 线程。纯函数放这里，单测直接测。
 */
internal object DrawerMonitor {
    /** Beta3：最近一次读数（堆叠卡切走再切回、抽屉重开时先显示它，不闪「—」）。 */
    @Volatile var last: Snapshot = Snapshot()
    /** 抽屉打开后第一次出 CPU 读数的等待（需要两次采样算差）与之后的采样间隔。 */
    const val FIRST_SAMPLE_MS = 1_000L
    const val SAMPLE_MS = 1_500L
    /** 3.5.1 第 4 包（I-049）：抽屉打开后等动画停稳再开始采样（M3 抽屉开合约 250–300 ms）。 */
    const val SETTLE_MS = 350L
    /** 3.5.1 第 4 包（I-046）：卡片左右内边距（dp），卡改窄后收一点。 */
    const val PAD_H_DP = 10

    data class Snapshot(
        val cpuPercent: Float? = null,
        val appMemBytes: Long? = null,
        val availMemBytes: Long? = null,
        val totalMemBytes: Long? = null,
    )

    enum class Model { NONE, LOADING, READY }

    /** "12%"；读不到 "—"。小于 1 % 但非 0 显示 "<1%"。 */
    fun cpu(p: Float?): String = when {
        p == null || p.isNaN() -> "—"
        p > 0f && p < 1f -> "<1%"
        else -> String.format(Locale.US, "%.0f%%", p.coerceIn(0f, 100f))
    }

    /** 紧凑字节："1.2G" / "860M"；null → "—"。卡片窄，不带空格与 B。 */
    fun bytes(b: Long?): String = when {
        b == null || b < 0 -> "—"
        b >= 1L shl 30 -> String.format(Locale.US, "%.1fG", b / (1024.0 * 1024 * 1024))
        else -> String.format(Locale.US, "%dM", (b / (1024.0 * 1024)).toLong())
    }

    /**
     * 3.5.4（I-051，RJ：监控卡太杂，去字）：进度条用的比例 0..1。CPU = 本应用 CPU；RAM = 整机已用（总量 − 可用）/ 总量。
     * 读不到 → null（画空槽、数字「—」）。
     */
    fun cpuFraction(p: Float?): Float? = p?.takeIf { !it.isNaN() }?.let { (it / 100f).coerceIn(0f, 1f) }
    fun memFraction(avail: Long?, total: Long?): Float? =
        if (avail == null || total == null || total <= 0 || avail < 0) null else ((total - avail).toFloat() / total).coerceIn(0f, 1f)
    /** 百分比文字："43%"；null → "—"。 */
    fun percent(f: Float?): String = if (f == null) "—" else String.format(Locale.US, "%.0f%%", f * 100f)
    /** 进度条高度（dp）与条里最少画出的长度（有读数但很小时也看得见）。 */
    const val BAR_DP = 5
    const val BAR_MIN = 0.04f

    /** 模型状态：加载中优先，其次已加载。 */
    fun model(ready: String?, loading: String?): Model = when {
        loading != null -> Model.LOADING
        ready != null -> Model.READY
        else -> Model.NONE
    }

    /** 状态点：生成中 → 忙；模型就绪 → 正常；其余 → 未就绪。 */
    enum class Dot { BUSY, OK, OFF }
    fun dot(model: Model, generating: Boolean): Dot = when {
        generating || model == Model.LOADING -> Dot.BUSY
        model == Model.READY -> Dot.OK
        else -> Dot.OFF
    }
}

/**
 * 3.5.1 第 2 包：聊天记录列表的细滚动条（RJ：记录多时要能划、要看得见滑条）。
 * 按平均行高估算总高度（列表各行高度接近），返回滑块 top 与高度（px）；内容不超过视口时返回 null（不画）。
 */
internal object DrawerScrollbar {
    const val WIDTH_DP = 3
    const val EDGE_DP = 3
    const val MIN_THUMB_DP = 28
    /** 右侧这么宽的条带里竖着拖 = 拖滑条（点按仍落到行上）。 */
    const val TOUCH_DP = 20
    /** 静止 / 滚动或拖动时的不透明度（跟主题强调色）。 */
    const val IDLE_ALPHA = 0.55f
    const val ACTIVE_ALPHA = 0.9f

    data class Thumb(val top: Float, val height: Float)

    fun thumb(
        firstIndex: Int, firstOffsetPx: Int, visibleCount: Int, visibleSizeSumPx: Int,
        totalCount: Int, viewportPx: Int, minThumbPx: Float,
    ): Thumb? {
        if (totalCount <= 0 || visibleCount <= 0 || viewportPx <= 0 || visibleSizeSumPx <= 0) return null
        val avg = visibleSizeSumPx.toFloat() / visibleCount
        val content = avg * totalCount
        if (content <= viewportPx + 1f) return null
        val scrolled = (firstIndex * avg + firstOffsetPx).coerceIn(0f, content - viewportPx)
        val h = (viewportPx * viewportPx / content).coerceIn(minOf(minThumbPx, viewportPx.toFloat()), viewportPx.toFloat())
        val top = (viewportPx - h) * (scrolled / (content - viewportPx))
        return Thumb(top, h)
    }

    /** 拖滑条：手指在视口里的 y → 应滚到的行（滑块中心跟手指）。 */
    fun indexFor(fingerY: Float, viewportPx: Int, thumbPx: Float, totalCount: Int): Int {
        if (totalCount <= 0) return 0
        val track = (viewportPx - thumbPx).coerceAtLeast(1f)
        val f = ((fingerY - thumbPx / 2f) / track).coerceIn(0f, 1f)
        return kotlin.math.round(f * (totalCount - 1)).toInt().coerceIn(0, totalCount - 1)
    }
}
