package com.iris.localai.ui.chat

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * 3.6.2（RJ 12-13「相机太难看，做成小米相机那样，还要丝滑变焦」）：自带相机的变焦逻辑，纯函数（单测）。
 * 倍数按对数走（0.6→1 和 5→10 手感一样），刻度盘角度、拖动换算、档位、焦距标注都在这里。
 */
internal object CameraZoom {
    /** 刻度盘：每个 ln 单位对应的角度（弧度）。ln(2)≈0.69 → 约 36°。 */
    const val RAD_PER_LN = 0.5f
    /** 拖动：多少像素走一个 ln 单位（按屏宽给，见 [dragTo]）。 */
    // 3.6.2 第三次（RJ「轮盘滑动比较慢，灵敏度低」）：0.55 → 0.31，满屏一划约 ×25；刻度盘角度同步压到 0.5，手指和刻度仍一比一
    const val WIDTH_PER_LN = 0.31f
    /** 主摄等效焦距（mm），用来标「24mm」那种小字。 */
    const val MAIN_MM = 24

    /** 下面一排的档位：0.6（超广角，有的话；设备最小倍数比 0.6 大就用设备最小）、1、2、2.5、5，超出设备范围的不给。 */
    fun presets(min: Float, max: Float): List<Float> {
        val out = ArrayList<Float>()
        if (min < 0.95f) out += maxOf(0.6f, round1(min))
        for (p in listOf(1f, 2f, 2.5f, 5f)) if (p >= min - 0.01f && p <= max + 0.01f) out += p
        return out.distinct()
    }

    fun clamp(z: Float, min: Float, max: Float): Float = z.coerceIn(min, max)

    /** 横向拖了 [dx] 像素（右拖 = 缩小，和刻度盘转向一致），屏宽 [width]。 */
    fun dragTo(z: Float, dx: Float, width: Float, min: Float, max: Float): Float {
        if (width <= 0f) return z
        val k = ln(z) - dx / (width * WIDTH_PER_LN)
        return clamp(exp(k), min, max)
    }

    /** 刻度值 [v] 相对当前倍数 [z] 的角度（弧度，0 = 正上方，正 = 右边）。 */
    fun angle(v: Float, z: Float): Float = (ln(v) - ln(z)) * RAD_PER_LN

    /** 刻度：0.1 一格到 2，0.5 一格到 10，再往上 1 一格；第二个值 = 是不是档位（长刻度 + 标字）。 */
    fun ticks(min: Float, max: Float): List<Pair<Float, Boolean>> {
        val ps = presets(min, max)
        val out = ArrayList<Pair<Float, Boolean>>()
        var v = round1(min)
        while (v <= max + 1e-3f) {
            out += v to ps.any { abs(it - v) < 0.051f }
            v = round1(v + when { v < 2f -> 0.1f; v < 10f -> 0.5f; else -> 1f })
        }
        return out
    }

    /** 档位按钮上的字：1、2、0.6、2.5；当前档（选中）后面带 ×。 */
    fun label(z: Float, selected: Boolean = false): String {
        val r = round1(z)
        val t = if (abs(r - r.roundToInt()) < 0.05f) r.roundToInt().toString() else "%.1f".format(java.util.Locale.US, r)
        return if (selected) "$t×" else t
    }

    /** 当前倍数落在哪个档位上（±4% 内算），没有 → -1。 */
    fun selected(z: Float, presets: List<Float>): Int = presets.indexOfFirst { abs(z - it) / it < 0.04f }

    /** 拖动时显示在第几档区间（用来给「刚越过一个档位」打一下震动）：返回越过的档位，没越过 → null。 */
    fun crossed(from: Float, to: Float, presets: List<Float>): Float? =
        presets.firstOrNull { p -> (from < p && to >= p) || (from > p && to <= p) }

    /**
     * 3.6.2 第二包（RJ 录屏「变焦不顺滑」）：显示倍数每帧向目标倍数靠拢（对数空间指数平滑），
     * 相机拿到的是一串连续的小步，而不是手势的跳变。[dtMs] 这一帧的毫秒数，[tauMs] 时间常数。
     */
    fun follow(cur: Float, target: Float, dtMs: Float, tauMs: Float = 70f): Float {
        if (cur <= 0f || target <= 0f) return target
        val k = 1f - exp(-dtMs.coerceAtLeast(0f) / tauMs)
        val v = exp(ln(cur) + (ln(target) - ln(cur)) * k)
        return if (abs(v - target) / target < 0.002f) target else v
    }

    /** 这一步会不会换物理镜头（有超广角时跨过 1×），换的时候盖一层定格画面渐隐，遮住硬切。 */
    fun lensSwitch(from: Float, to: Float, min: Float): Boolean = min < 0.95f && ((from < 1f) != (to < 1f))

    /**
     * 3.6.2 第三次（RJ「要苹果那种曲线变焦」）：点档位时按对数插值走（0.6→5 前后段速度一样，不会前面冲后面拖），
     * [t] 已经过缓动曲线（0..1）。
     */
    fun logLerp(from: Float, to: Float, t: Float): Float =
        if (from <= 0f || to <= 0f) to else exp(ln(from) + (ln(to) - ln(from)) * t.coerceIn(0f, 1f))

    /** 快到换镜头的区间（0.8×~1.25×）时，提前留一张画面备用，真换镜头那一帧拿它来叠化。 */
    fun nearSwitch(z: Float, min: Float): Boolean = min < 0.95f && z in 0.8f..1.25f

    fun focalMm(z: Float): Int = (MAIN_MM * z).roundToInt()

    private fun round1(v: Float): Float = (v * 10f).roundToInt() / 10f
}
