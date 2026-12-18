package com.iris.localai.data

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 3.7.0 二维语义控制板（RJ 12-16 截图方案）：一块方形板拖一个圆点，一次联动 7 个采样参数。纯函数（V3070001Test）。
 *
 * - 横轴 x ∈ [-1, 1]：保守 ↔ 发散 —— 温度、Top-P、Top-K、Min-P。
 * - 竖轴 y ∈ [-1, 1]：自然重复（下）↔ 强防重复（上）—— 重复惩罚、惩罚窗口、Presence。
 * - 中心 (0, 0) = 现在的默认参数（[AppSettings] 的默认值），所以没动过的人圆点在正中。
 * - 每个参数都是三点（左 / 中 / 右）分段线性，单调：x 越大越发散，y 越大越防重复。
 * - 落点先吸到温度 / 重复惩罚的刻度上（[snapX] / [snapY]），其余参数从吸好的点算出来——这样反算 [invert] 能精确回到同一点；
 *   手动改过任何一项（不在曲线上）→ 反算得 null，界面显示「自定义」。
 * - 频率惩罚、种子等不在板上，保持原样。
 */
object SemanticPad {
    data class Params(
        val temperature: Float,
        val topP: Float,
        val topK: Int,
        val minP: Float,
        val repeatPenalty: Float,
        val repeatLastN: Int,
        val presencePenalty: Float,
    )

    data class Point(val x: Float, val y: Float)

    /** 哪些参数这个引擎有（单模型设置里不支持的项不写、也不参与反算）。全局设置全都有。 */
    data class Mask(val minP: Boolean = true, val repeatPenalty: Boolean = true, val repeatLastN: Boolean = true, val presence: Boolean = true) {
        /** 一次拖动联动几项。 */
        val count: Int get() = 3 + listOf(minP, repeatPenalty, repeatLastN, presence).count { it }
    }

    // 三点：(-1, 0, +1)
    val TEMP = floatArrayOf(0.20f, 0.70f, 1.30f)
    val TOP_P = floatArrayOf(0.80f, 0.95f, 1.00f)
    val TOP_K = floatArrayOf(20f, 40f, 100f)
    val MIN_P = floatArrayOf(0.10f, 0.05f, 0.01f)
    val REPEAT = floatArrayOf(1.00f, 1.10f, 1.30f)
    val LAST_N = floatArrayOf(32f, 64f, 256f)
    val PRESENCE = floatArrayOf(0.00f, 0.00f, 0.60f)

    /** 刻度：与「高级」里各滑块的步长一致（温度 0.05、Top-P / Min-P / 重复惩罚 0.01、窗口 16、Presence 0.05）。 */
    const val TEMP_STEP = 0.05f
    const val P_STEP = 0.01f
    const val REPEAT_STEP = 0.01f
    const val LAST_N_STEP = 16
    const val PRESENCE_STEP = 0.05f

    /** 圆点离中心这么近（两轴都在内）就吸到正中（= 默认）。 */
    const val CENTER_SNAP = 0.06f

    /** 中心 = 默认参数。 */
    val CENTER: Params get() = raw(0f, 0f)

    fun curve(t: Float, p: FloatArray): Float {
        val c = t.coerceIn(-1f, 1f)
        return if (c < 0f) p[1] + (p[1] - p[0]) * c else p[1] + (p[2] - p[1]) * c
    }

    /** [curve] 的反函数（单调段内）；[v] 超出两端 → null。 */
    fun inverse(v: Float, p: FloatArray): Float? {
        val lo = minOf(p[0], p[2]); val hi = maxOf(p[0], p[2])
        if (v < lo - 1e-4f || v > hi + 1e-4f) return null
        val left = if (p[0] < p[1]) v <= p[1] else v >= p[1]
        val t = if (left) (v - p[1]) / (p[1] - p[0]) else (v - p[1]) / (p[2] - p[1])
        return t.coerceIn(-1f, 1f)
    }

    private fun q(v: Float, step: Float): Float = (v / step).roundToInt() * step
    private fun round2(v: Float) = (v * 100f).roundToInt() / 100f

    /** 落点 x 吸到温度刻度上（温度正好是 0.05 的倍数）。 */
    fun snapX(x: Float): Float = inverse(round2(q(curve(x, TEMP), TEMP_STEP)), TEMP) ?: x.coerceIn(-1f, 1f)

    /** 落点 y 吸到重复惩罚刻度上（0.01 的倍数）。 */
    fun snapY(y: Float): Float = inverse(round2(q(curve(y, REPEAT), REPEAT_STEP)), REPEAT) ?: y.coerceIn(-1f, 1f)

    /** 先吸中心、再吸刻度。 */
    fun snap(x: Float, y: Float): Point =
        if (abs(x) < CENTER_SNAP && abs(y) < CENTER_SNAP) Point(0f, 0f) else Point(snapX(x), snapY(y))

    /** 点 → 参数（已按滑块步长取整）。 */
    fun raw(x: Float, y: Float): Params = Params(
        temperature = round2(q(curve(x, TEMP), TEMP_STEP)),
        topP = round2(q(curve(x, TOP_P), P_STEP)),
        topK = curve(x, TOP_K).roundToInt(),
        minP = round2(q(curve(x, MIN_P), P_STEP)),
        repeatPenalty = round2(q(curve(y, REPEAT), REPEAT_STEP)),
        repeatLastN = (curve(y, LAST_N) / LAST_N_STEP).roundToInt() * LAST_N_STEP,
        presencePenalty = round2(q(curve(y, PRESENCE), PRESENCE_STEP)),
    )

    /** 拖到 (x, y)：吸附后的点和它的参数。 */
    fun map(x: Float, y: Float): Pair<Point, Params> = snap(x, y).let { it to raw(it.x, it.y) }

    private fun near(a: Float, b: Float) = abs(a - b) < 0.004f

    /**
     * 参数 → 圆点位置；不在曲线上（手动改过某一项）→ null（显示「自定义」）。
     * 只比 [mask] 里有的项；x 由温度反算，y 由重复惩罚反算（单模型不支持重复惩罚时用中心 y）。
     */
    fun invert(p: Params, mask: Mask = Mask()): Point? {
        val x = inverse(p.temperature, TEMP) ?: return null
        val y = if (mask.repeatPenalty) inverse(p.repeatPenalty, REPEAT) ?: return null else 0f
        val e = raw(x, y)
        if (!near(e.temperature, p.temperature) || !near(e.topP, p.topP) || e.topK != p.topK) return null
        if (mask.minP && !near(e.minP, p.minP)) return null
        if (mask.repeatPenalty && !near(e.repeatPenalty, p.repeatPenalty)) return null
        if (mask.repeatLastN && e.repeatLastN != p.repeatLastN) return null
        if (mask.presence && !near(e.presencePenalty, p.presencePenalty)) return null
        return Point(x, y)
    }

    /** 自定义时圆点画在哪（虚的空心点）：按温度、重复惩罚大概的位置，超出两端贴边。 */
    fun approx(p: Params): Point = Point(
        inverse(p.temperature.coerceIn(TEMP[0], TEMP[2]), TEMP) ?: 0f,
        inverse(p.repeatPenalty.coerceIn(REPEAT[0], REPEAT[2]), REPEAT) ?: 0f,
    )

    /** 屏幕坐标（左上原点、向下为正，0..size）↔ 板坐标（中心原点、向上为正，-1..1）。 */
    fun fromPx(px: Float, py: Float, w: Float, h: Float): Point =
        Point(((px / w) * 2f - 1f).coerceIn(-1f, 1f), (1f - (py / h) * 2f).coerceIn(-1f, 1f))

    fun toPx(pt: Point, w: Float, h: Float): Pair<Float, Float> = ((pt.x + 1f) / 2f * w) to ((1f - pt.y) / 2f * h)

    fun of(s: AppSettings): Params = Params(s.temperature, s.topP, s.topK, s.minP, s.repeatPenalty, s.repeatLastN, s.presencePenalty)

    /**
     * 3.7.3（RJ 12-18 砍功能）：Min-P、惩罚窗口、Presence 不再可调（固定默认），板子只联动温度 / Top-P / Top-K / 重复惩罚。
     * 全局设置页和单模型 ⚙ 都用它。
     */
    val GLOBAL_MASK = Mask(minP = false, repeatPenalty = true, repeatLastN = false, presence = false)

    /** 全局设置：只写 [GLOBAL_MASK] 里的项（Min-P / 窗口 / Presence 保持固定默认）。 */
    fun apply(s: AppSettings, p: Params): AppSettings = s.copy(
        temperature = p.temperature, topP = p.topP, topK = p.topK, repeatPenalty = p.repeatPenalty,
    )

    /** 单模型覆盖：只写 [mask] 里有的项（温度 / Top-P / Top-K 总是写）。 */
    fun apply(o: ModelOverrides, p: Params, mask: Mask): ModelOverrides = o.copy(
        temperature = p.temperature, topP = p.topP, topK = p.topK,
        minP = if (mask.minP) p.minP else o.minP,
        repeatPenalty = if (mask.repeatPenalty) p.repeatPenalty else o.repeatPenalty,
        repeatLastN = if (mask.repeatLastN) p.repeatLastN else o.repeatLastN,
        presencePenalty = if (mask.presence) p.presencePenalty else o.presencePenalty,
    )

    /** 3.7.0 第三包：板下两行读数里的一项。[changed] = 和默认（板中心 [CENTER]）不同 → 数字用主题色。 */
    enum class Key { TEMP, TOP_P, TOP_K, MIN_P, REPEAT, LAST_N, PRESENCE }
    data class Reading(val key: Key, val value: String, val changed: Boolean)

    private fun f2(v: Float) = String.format(java.util.Locale.US, "%.2f", v)

    /**
     * 板下读数（RJ 12-17 第三包）：第一行横轴（温度 · Top-P · Top-K · Min-P），第二行竖轴（重复惩罚 · 窗口 · Presence）。
     * 显示实际生效值（自定义时也一样）；[mask] 里没有的项不列；某行一项都没有 → 该行为空列表。
     */
    fun readout(p: Params, mask: Mask = Mask()): List<List<Reading>> {
        val d = CENTER
        val x = buildList {
            add(Reading(Key.TEMP, f2(p.temperature), !near(p.temperature, d.temperature)))
            add(Reading(Key.TOP_P, f2(p.topP), !near(p.topP, d.topP)))
            add(Reading(Key.TOP_K, if (p.topK == 0) "—" else p.topK.toString(), p.topK != d.topK))
            if (mask.minP) add(Reading(Key.MIN_P, f2(p.minP), !near(p.minP, d.minP)))
        }
        val y = buildList {
            if (mask.repeatPenalty) add(Reading(Key.REPEAT, f2(p.repeatPenalty), !near(p.repeatPenalty, d.repeatPenalty)))
            if (mask.repeatLastN) add(Reading(Key.LAST_N, p.repeatLastN.toString(), p.repeatLastN != d.repeatLastN))
            if (mask.presence) add(Reading(Key.PRESENCE, f2(p.presencePenalty), !near(p.presencePenalty, d.presencePenalty)))
        }
        return listOf(x, y)
    }

    /** 拖动时哪几行变了（和按下时比）：[0] = 横轴那行，[1] = 竖轴那行。变了的行在界面上稍微加深。 */
    fun movedRows(start: Params, now: Params): List<Boolean> = listOf(
        start.temperature != now.temperature || start.topP != now.topP || start.topK != now.topK || start.minP != now.minP,
        start.repeatPenalty != now.repeatPenalty || start.repeatLastN != now.repeatLastN || start.presencePenalty != now.presencePenalty,
    )

    fun of(e: EffectiveModelConfig): Params = Params(e.temperature, e.topP, e.topK, e.minP, e.repeatPenalty, e.repeatLastN, e.presencePenalty)
}
