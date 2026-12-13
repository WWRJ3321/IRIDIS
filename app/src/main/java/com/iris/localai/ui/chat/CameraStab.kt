package com.iris.localai.ui.chat

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * 3.6.2 第四包（RJ「我们自己做一个防抖」）：自带相机的软件防抖，纯函数（单测）。
 * 取景：陀螺仪积分出手机转了多少角度，减去慢速平滑后的「有意移动」，剩下的就是手抖；
 * 把取景画面反方向平移 / 旋转抵消（画面预先放大 [OVERSCAN] 留出余量）。
 * 拍照：按快门后等手稳住（角速度低于 [STEADY_RAD_S]）再拍，最多等 [STEADY_WAIT_MS]。
 */
internal object CameraStab {
    const val OVERSCAN = 1.08f

    /** 3.6.4（审查）：取景放大了 [OVERSCAN]，存下的照片居中裁掉同样一圈，所见即所得。中心裁切与 EXIF 方向无关，保留方向标记。 */
    fun cropRect(w: Int, h: Int): android.graphics.Rect {
        val cw = (w / OVERSCAN).toInt(); val ch = (h / OVERSCAN).toInt()
        val l = (w - cw) / 2; val t = (h - ch) / 2
        return android.graphics.Rect(l, t, l + cw, t + ch)
    }

    fun cropOverscan(f: java.io.File) {
        runCatching {
            val o = android.media.ExifInterface(f.path).getAttribute(android.media.ExifInterface.TAG_ORIENTATION)
            @Suppress("DEPRECATION") val dec = android.graphics.BitmapRegionDecoder.newInstance(f.path, false) ?: return
            val bmp = try { dec.decodeRegion(cropRect(dec.width, dec.height), null) } finally { dec.recycle() } ?: return
            val tmp = java.io.File(f.path + ".tmp")
            tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            bmp.recycle()
            if (o != null) android.media.ExifInterface(tmp.path).apply { setAttribute(android.media.ExifInterface.TAG_ORIENTATION, o); saveAttributes() }
            tmp.renameTo(f)
        }
    }
    const val SMOOTH_MS = 350f
    const val STEADY_RAD_S = 0.12f
    const val STEADY_WAIT_MS = 400L

    /** 积分角度和平滑角度（弧度）：x = 绕手机横轴（上下点头），y = 绕竖轴（左右转），z = 绕屏幕法线（转圈）。 */
    class State {
        val angle = FloatArray(3)
        val smooth = FloatArray(3)
        var rate = 0f // 最近一次角速度大小（rad/s）
    }

    /** 喂一帧陀螺仪数据 [w]（rad/s），间隔 [dtMs]。 */
    fun feed(s: State, w: FloatArray, dtMs: Float) {
        val dt = dtMs.coerceIn(0f, 100f) / 1000f
        val k = 1f - exp(-dtMs.coerceAtLeast(0f) / SMOOTH_MS)
        for (i in 0..2) {
            s.angle[i] += w[i] * dt
            s.smooth[i] += (s.angle[i] - s.smooth[i]) * k
        }
        s.rate = sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2])
    }

    /**
     * 当前要给取景画面的补偿：(dx, dy, 旋转角度°)，像素。[width]/[height] 取景框大小，[zoom] 当前倍数。
     * 焦距按主摄约 75° 视角估：f ≈ 0.65 × 宽 × 倍数。位移限制在放大留出的余量内。
     */
    fun offset(s: State, width: Float, height: Float, zoom: Float): Triple<Float, Float, Float> {
        val f = 0.65f * width * zoom.coerceAtLeast(0.5f)
        val mx = width * (OVERSCAN - 1f) / 2f
        val my = height * (OVERSCAN - 1f) / 2f
        val sx = s.angle[0] - s.smooth[0]; val sy = s.angle[1] - s.smooth[1]; val sz = s.angle[2] - s.smooth[2]
        val dx = (-sy * f).coerceIn(-mx, mx)
        val dy = (-sx * f).coerceIn(-my, my)
        val rot = Math.toDegrees((-sz).toDouble()).toFloat().coerceIn(-2f, 2f)
        return Triple(dx, dy, rot)
    }

    fun steady(rate: Float): Boolean = abs(rate) < STEADY_RAD_S
}
