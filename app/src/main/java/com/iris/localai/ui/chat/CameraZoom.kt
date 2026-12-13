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
    const val RAD_PER_LN = 0.9f
    /** 拖动：多少像素走一个 ln 单位（按屏宽给，见 [dragTo]）。 */
    const val WIDTH_PER_LN = 0.55f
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

    fun focalMm(z: Float): Int = (MAIN_MM * z).roundToInt()

    private fun round1(v: Float): Float = (v * 10f).roundToInt() / 10f
}
