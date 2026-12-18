package com.iris.localai.ui.splash

/**
 * 3.5.0 开屏动画 variant10d 的全部参数与纯函数（不依赖 Compose，单测直接测）。
 * 参考实现：图标工程 scripts/vL.py（预览 notes/icon-3.5/variant10d.mp4），坐标是图标 108 视口。
 * 十块形状从约 2.3 倍、外圈 +70° / 内圈 -70° 旋转收拢到位，按顺时针轻微错开（外圈先、内圈晚 32 ms），
 * 缓动 cubic-bezier(0.3, 0, 0, 1)，每块 0.92 s（3.5.0 第 2 包起所有时间按 0.8 缩短，RJ 12-11 定）；每块随自身进度淡入、由虚到实（模糊 15→0，480 px 参考尺寸）；
 * 颜色是一张渐变，整体随时间转约 200°，0.56~1.04 s 交叉淡入成桌面图标同款浅混色渐变 LM（#5B6FF5→#1FA8E8，3.5.1 起；3.5.0 收成单色 #5B6FF5）；
 * 背后一层很淡的同色光晕，0.8 s 后退掉。
 * 收好后（1.12 s）标志用 350 ms 飞到主页空状态标志的位置与大小，白底同时退掉、主页轻微上移淡入，落位后交给主页标志（共享元素式）；
 * 3.5.1（I-029）：落点每帧按主页标志的实时位置算（不再在起飞时定死，主页上移 12 dp 造成的最后一帧「瞬移」消除），
 * 横纵分别按 MARK_KX / MARK_KY 缩放；主页标志用同一 LM 渐变（ic_iris_mark_lm），颜色、位置、大小与开屏最后一帧一致。
 * 主页不是空状态时标志原地缩小淡出。
 * 无回弹、无高光。白底（夜间也白底，RJ 定）。
 */
object SplashSpec {
    /** 品牌主色 #5B6FF5（App 内标志同色）。 */
    const val BRAND = IridisBrand.MARK
    /** 渐变色标（位置, ARGB），参考 vL.py。 */
    val GRADIENT: List<Pair<Float, Long>> = listOf(
        0.2f to 0xFFA88CFFL, 0.42f to 0xFF6A86FFL, 0.6f to 0xFF3FC2F2L, 0.8f to 0xFF9C8BFFL,
    )
    const val BACKGROUND = 0xFFFFFFFFL
    /** 3.5.1：收好时的颜色 = 桌面图标前景的 LM 线性渐变（108 视口，起点 (32,33) → 终点 (76,75)）。 */
    const val LM_START = IridisBrand.GRADIENT_START
    const val LM_END = IridisBrand.GRADIENT_END
    const val LM_X0 = 32f; const val LM_Y0 = 33f; const val LM_X1 = 76f; const val LM_Y1 = 75f

    const val PIECE_MS = 920
    const val SWEEP_MS = 64f          // 外圈一圈错开总量
    const val INNER_DELAY_MS = 32f    // 内圈比外圈晚
    const val START_SCALE = 2.3f
    const val ROT_OUTER = 70f
    const val ROT_INNER = -70f
    const val EASE_X1 = 0.3f; const val EASE_Y1 = 0f; const val EASE_X2 = 0f; const val EASE_Y2 = 1f
    const val FADE_PORTION = 0.3f     // 每块透明度在自身进度前 30% 内淡入
    const val FOCUS_PORTION = 0.9f    // 每块模糊在自身进度前 90% 内收到 0
    /** 参考帧 480 px = 72 个视口单位；模糊为高斯 sigma（参考像素）。 */
    const val REF_PX = 480f; const val REF_UNITS = 72f
    const val BLUR_MAX_REF = 15f
    const val HALO_BLUR_REF = 34f
    const val HALO_ALPHA = 0.32f
    const val GRADIENT_ROT_DEG = 200f
    const val GRADIENT_ROT_MS = 1040f
    const val COLOR_SETTLE_START_MS = 560f
    const val COLOR_SETTLE_MS = 480f
    const val HALO_FADE_START_MS = 800f
    const val HALO_FADE_MS = 480f
    /** 收拢动画约 1.12 s（第 1 包 1.4 s × 0.8），随后 350 ms 飞到主页标志（第 1 包是 0.2 s 整体淡出）。 */
    const val TIME_SCALE = 0.8f
    const val TOTAL_MS = 1120
    const val FLY_MS = 350
    /** 主页不是空状态时：原地缩到这个比例同时淡出。 */
    const val FALLBACK_SCALE = 0.6f
    /** 主页空状态标志边长（dp）。第 1 包 44 dp，第 2 包 ×1.4 → 62 dp（RJ 12-11 定 1.4 倍）；开屏飞入落点按实测边长对齐。 */
    const val HOME_MARK_DP = 62f
    /** 标志与问候语之间的间距（dp），随标志放大从 24 调到 28。 */
    const val HOME_MARK_GAP_DP = 28f
    /**
     * App 内标志 ic_iris_mark（视口 65.73）与开屏用的 108 视口坐标的换算：
     * 标志坐标 = K × 108 坐标 + T（已含 group translateY 1.56）；由两份 pathData 逐点拟合，误差 < 0.006。
     */
    const val MARK_VIEWPORT = 65.73f
    const val MARK_KX = 1.48004f; const val MARK_TX = -47.0572f
    const val MARK_KY = 1.47508f; const val MARK_TY = -46.6640f
    /** 视口中心与画布：标志在屏幕上每个视口单位 2.2 dp（标志约 97 dp 宽），画布 150 单位见方，放得下 2.3 倍与光晕。 */
    const val CENTER = 54f
    const val UNIT_DP = 2.2f
    const val BOX_UNITS = 150f

    data class Piece(val outer: Boolean, val delayMs: Float, val d: String)

    /** 定稿标志（path_b.txt）的十块，顺序同原路径；delayMs = 顺时针角度/360×64（+32 内圈）。 */
    val PIECES: List<Piece> = listOf(
        Piece(outer = true, delayMs = 0.0f, d = "M45.99,36.95 L45.91,37.68 L45.91,37.88 L45.97,38.13 L46.04,38.31 L46.11,38.42 L46.26,38.63 L46.46,38.80 L46.56,38.87 L46.74,38.96 L46.99,39.03 L47.24,39.06 L60.89,39.05 L61.14,39.00 L61.32,38.93 L61.54,38.80 L61.74,38.63 L61.86,38.48 L61.98,38.25 L62.06,38.00 L62.09,37.75 L62.08,37.55 L62.01,36.95 L61.79,35.92 L61.53,35.02 L61.37,34.56 L61.20,34.12 L61.10,33.96 L60.98,33.80 L60.84,33.67 L60.68,33.56 L60.56,33.50 L60.38,33.43 L60.19,33.39 L59.99,33.37 L48.01,33.37 L47.81,33.39 L47.62,33.43 L47.50,33.47 L47.32,33.56 L47.11,33.71 L46.98,33.85 L46.90,33.96 L46.76,34.21 L46.47,35.02 L46.22,35.86 L46.12,36.32 Z"),
        Piece(outer = true, delayMs = 13.0f, d = "M67.07,41.24 L66.82,41.33 L66.59,41.47 L66.40,41.65 L66.24,41.86 L66.18,41.98 L66.11,42.17 L66.06,42.43 L66.07,42.70 L66.12,42.95 L70.34,55.93 L70.43,56.10 L70.59,56.31 L70.79,56.48 L71.01,56.61 L71.26,56.70 L71.45,56.73 L71.72,56.72 L71.97,56.67 L72.20,56.58 L72.48,56.44 L72.91,56.22 L73.44,55.92 L73.99,55.57 L74.42,55.26 L74.72,55.04 L75.10,54.72 L75.24,54.57 L75.35,54.41 L75.44,54.23 L75.50,54.04 L75.53,53.84 L75.53,53.71 L75.52,53.51 L75.47,53.32 L71.77,41.93 L71.70,41.75 L71.60,41.58 L71.52,41.48 L71.38,41.34 L71.23,41.22 L71.12,41.16 L71.00,41.10 L70.82,41.04 L70.50,41.00 L69.98,40.97 L69.38,40.97 L68.84,41.00 L68.39,41.04 L67.70,41.12 Z"),
        Piece(outer = true, delayMs = 51.0f, d = "M36.23,41.93 L32.50,53.45 L32.47,53.64 L32.47,53.84 L32.49,53.98 L32.52,54.10 L32.59,54.29 L32.65,54.41 L32.76,54.57 L32.95,54.76 L33.54,55.23 L34.01,55.57 L34.64,55.97 L35.16,56.26 L35.80,56.58 L36.09,56.69 L36.35,56.73 L36.55,56.73 L36.68,56.71 L36.86,56.66 L36.99,56.61 L37.16,56.52 L37.27,56.44 L37.36,56.36 L37.49,56.21 L37.63,55.99 L37.71,55.81 L41.90,42.89 L41.93,42.70 L41.94,42.50 L41.92,42.30 L41.87,42.10 L41.79,41.92 L41.69,41.75 L41.56,41.60 L41.41,41.47 L41.24,41.36 L40.99,41.26 L40.79,41.21 L40.30,41.12 L39.61,41.04 L39.16,41.00 L38.62,40.97 L38.02,40.97 L37.37,41.01 L37.25,41.03 L37.06,41.08 L36.88,41.16 L36.72,41.26 L36.57,41.39 L36.44,41.53 L36.30,41.75 Z"),
        Piece(outer = true, delayMs = 38.3f, d = "M36.66,65.21 L36.49,65.91 L36.48,66.11 L36.49,66.30 L36.54,66.49 L36.61,66.67 L36.71,66.84 L36.83,67.00 L36.98,67.13 L46.72,74.21 L46.89,74.31 L47.01,74.37 L47.19,74.43 L47.32,74.45 L47.51,74.46 L47.71,74.45 L47.90,74.41 L48.02,74.36 L48.32,74.20 L48.69,73.95 L49.29,73.51 L50.03,72.89 L50.38,72.57 L50.83,72.11 L51.01,71.88 L51.13,71.65 L51.19,71.46 L51.23,71.27 L51.23,71.07 L51.19,70.81 L51.13,70.62 L51.00,70.39 L50.88,70.23 L50.73,70.10 L39.76,62.12 L39.65,62.04 L39.47,61.96 L39.29,61.90 L39.03,61.86 L38.84,61.87 L38.64,61.90 L38.40,61.99 L38.23,62.08 L38.08,62.20 L37.90,62.39 L37.64,62.81 L37.36,63.38 L37.14,63.87 L37.03,64.16 L36.74,64.96 Z"),
        Piece(outer = true, delayMs = 25.7f, d = "M57.08,72.01 L57.62,72.57 L58.01,72.93 L58.71,73.51 L59.31,73.95 L59.68,74.20 L59.98,74.36 L60.10,74.41 L60.29,74.45 L60.42,74.46 L60.62,74.46 L60.81,74.43 L60.93,74.39 L61.11,74.31 L61.28,74.21 L70.97,67.17 L71.12,67.04 L71.21,66.95 L71.32,66.79 L71.41,66.61 L71.48,66.43 L71.51,66.24 L71.52,66.04 L71.50,65.85 L71.34,65.21 L71.15,64.65 L70.95,64.09 L70.81,63.76 L70.57,63.25 L70.32,62.75 L70.10,62.39 L69.92,62.20 L69.72,62.05 L69.48,61.94 L69.29,61.89 L69.03,61.86 L68.84,61.87 L68.59,61.94 L68.35,62.04 L57.32,70.06 L57.17,70.19 L57.08,70.28 L56.93,70.50 L56.83,70.74 L56.77,71.00 L56.77,71.27 L56.82,71.53 L56.92,71.77 Z"),
        Piece(outer = false, delayMs = 32.0f, d = "M54.86,48.92 L59.54,43.92 L59.63,43.78 L59.71,43.61 L59.76,43.44 L59.79,43.25 L59.79,43.07 L59.76,42.88 L59.69,42.72 L59.62,42.55 L59.55,42.45 L59.44,42.31 L59.30,42.19 L59.14,42.09 L59.03,42.04 L58.86,41.98 L58.68,41.95 L49.32,41.95 L49.09,42.00 L48.91,42.07 L48.76,42.16 L48.56,42.31 L48.45,42.45 L48.32,42.65 L48.24,42.88 L48.21,43.07 L48.22,43.31 L48.24,43.44 L48.29,43.61 L48.40,43.82 L48.54,44.02 L53.14,48.92 L53.34,49.08 L53.49,49.16 L53.72,49.24 L53.91,49.27 L54.16,49.26 L54.28,49.24 L54.45,49.19 L54.66,49.08 Z"),
        Piece(outer = false, delayMs = 44.2f, d = "M66.87,54.61 L64.01,45.83 L63.92,45.67 L63.82,45.52 L63.73,45.44 L63.59,45.32 L63.43,45.22 L63.27,45.15 L63.15,45.12 L62.96,45.09 L62.78,45.09 L62.66,45.11 L62.49,45.16 L62.37,45.21 L62.21,45.29 L62.07,45.40 L61.94,45.53 L61.80,45.73 L58.57,51.62 L58.48,51.85 L58.45,52.03 L58.44,52.22 L58.46,52.39 L58.53,52.63 L58.61,52.79 L58.68,52.89 L58.84,53.07 L58.94,53.15 L59.09,53.25 L65.24,56.13 L65.41,56.18 L65.59,56.22 L65.77,56.22 L65.95,56.20 L66.18,56.13 L66.40,56.01 L66.59,55.85 L66.74,55.66 L66.85,55.44 L66.92,55.21 L66.94,55.03 L66.92,54.78 Z"),
        Piece(outer = false, delayMs = 83.8f, d = "M49.43,51.62 L46.13,45.63 L46.02,45.48 L45.88,45.36 L45.74,45.26 L45.63,45.21 L45.46,45.14 L45.28,45.10 L45.09,45.09 L44.92,45.11 L44.73,45.15 L44.57,45.22 L44.41,45.32 L44.27,45.44 L44.14,45.57 L44.08,45.67 L43.99,45.83 L41.09,54.73 L41.06,54.97 L41.07,55.15 L41.11,55.33 L41.20,55.56 L41.30,55.71 L41.46,55.90 L41.65,56.04 L41.82,56.13 L42.05,56.20 L42.29,56.22 L42.53,56.20 L42.71,56.15 L42.82,56.11 L48.91,53.25 L49.06,53.15 L49.24,52.99 L49.35,52.84 L49.47,52.63 L49.54,52.39 L49.56,52.15 L49.55,52.03 L49.52,51.85 Z"),
        Piece(outer = false, delayMs = 70.8f, d = "M43.72,58.87 L43.55,58.91 L43.38,58.99 L43.23,59.09 L43.13,59.16 L43.00,59.30 L42.93,59.39 L42.84,59.55 L42.77,59.72 L42.74,59.90 L42.72,60.08 L42.74,60.27 L42.77,60.44 L42.84,60.62 L42.93,60.77 L43.00,60.86 L43.13,61.00 L50.70,66.49 L50.87,66.58 L51.10,66.64 L51.34,66.67 L51.52,66.65 L51.70,66.60 L51.93,66.51 L52.12,66.37 L52.25,66.25 L52.40,66.04 L52.50,65.82 L52.54,65.58 L52.55,65.46 L52.54,65.28 L51.71,58.61 L51.66,58.43 L51.56,58.21 L51.46,58.06 L51.29,57.88 L51.15,57.77 L51.04,57.72 L50.81,57.63 L50.57,57.60 L50.33,57.61 Z"),
        Piece(outer = false, delayMs = 57.2f, d = "M55.46,65.28 L55.45,65.46 L55.46,65.58 L55.49,65.77 L55.55,65.93 L55.60,66.04 L55.70,66.20 L55.83,66.33 L55.97,66.45 L56.13,66.54 L56.30,66.60 L56.48,66.65 L56.66,66.67 L56.84,66.66 L57.02,66.61 L57.18,66.55 L57.30,66.49 L64.87,61.00 L65.00,60.86 L65.12,60.67 L65.21,60.50 L65.26,60.27 L65.28,60.02 L65.25,59.84 L65.21,59.67 L65.11,59.45 L64.96,59.25 L64.77,59.09 L64.56,58.96 L64.40,58.89 L64.28,58.87 L57.67,57.61 L57.43,57.60 L57.25,57.62 L57.02,57.69 L56.85,57.77 L56.66,57.92 L56.50,58.10 L56.38,58.32 L56.34,58.43 L56.29,58.61 Z"),
    )

    fun clamp01(t: Float) = if (t < 0f) 0f else if (t > 1f) 1f else t
    fun smoothstep(t: Float): Float { val x = clamp01(t); return x * x * (3 - 2 * x) }

    /** CSS cubic-bezier(x1,y1,x2,y2)：给 x 求 y（二分 40 次）。 */
    fun ease(x: Float): Float {
        val t0 = clamp01(x)
        var lo = 0f; var hi = 1f
        repeat(40) {
            val m = (lo + hi) / 2
            val xm = 3 * (1 - m) * (1 - m) * m * EASE_X1 + 3 * (1 - m) * m * m * EASE_X2 + m * m * m
            if (xm < t0) lo = m else hi = m
        }
        val m = (lo + hi) / 2
        return 3 * (1 - m) * (1 - m) * m * EASE_Y1 + 3 * (1 - m) * m * m * EASE_Y2 + m * m * m
    }

    /** 第 [p] 块在 [ms] 时的自身进度 0..1。 */
    fun progress(p: Piece, ms: Float) = clamp01((ms - p.delayMs) / PIECE_MS)
    fun rotation(p: Piece, ms: Float) = (if (p.outer) ROT_OUTER else ROT_INNER) * (1 - ease(progress(p, ms)))
    fun scale(p: Piece, ms: Float) = 1f + (START_SCALE - 1f) * (1 - ease(progress(p, ms)))
    fun alpha(p: Piece, ms: Float) = smoothstep(progress(p, ms) / FADE_PORTION)
    /** 模糊 sigma（视口单位）。 */
    fun blurUnits(p: Piece, ms: Float) = BLUR_MAX_REF * (1 - ease(clamp01(progress(p, ms) / FOCUS_PORTION))) * REF_UNITS / REF_PX
    fun haloBlurUnits() = HALO_BLUR_REF * REF_UNITS / REF_PX
    fun haloAlpha(ms: Float) = HALO_ALPHA * (1 - smoothstep((ms - HALO_FADE_START_MS) / HALO_FADE_MS))
    /** 渐变整体转角（度，逆时针为正）。 */
    fun gradientRotation(ms: Float) = GRADIENT_ROT_DEG * (1 - ease(clamp01(ms / GRADIENT_ROT_MS)))
    /** 转动渐变交叉淡入成 LM 渐变的比例 0..1（3.5.1 起收成 LM，不再收成单色）。 */
    fun brandMix(ms: Float) = smoothstep((ms - COLOR_SETTLE_START_MS) / COLOR_SETTLE_MS)
    fun lmMix(ms: Float) = brandMix(ms)
    /** 飞入阶段进度 0..1（同一条缓动）。 */
    fun fly(ms: Float) = ease((ms - TOTAL_MS) / FLY_MS)
    /** 白底透明度：飞入时退掉，露出下面的主页。 */
    fun backdropAlpha(ms: Float) = 1f - fly(ms)
    /** 主页其余元素的进场比例（淡入由白底退掉带出，这里给轻微上移用）。 */
    fun homeEnter(ms: Float) = fly(ms)
    fun finished(ms: Float) = ms >= TOTAL_MS + FLY_MS
    /** 开屏标志要缩到的比例：主页标志边长 [targetSidePx]、开屏画布边长 [canvasSidePx]。 */
    fun handoffScale(targetSidePx: Float, canvasSidePx: Float) =
        ((MARK_KX + MARK_KY) / 2f / MARK_VIEWPORT * targetSidePx) / (canvasSidePx / BOX_UNITS)
    /** 3.5.1：横、纵分别缩放（KX、KY 差 0.3%），落位逐像素对齐主页标志。 */
    fun handoffScaleX(targetWidthPx: Float, canvasSidePx: Float) = (MARK_KX / MARK_VIEWPORT * targetWidthPx) / (canvasSidePx / BOX_UNITS)
    fun handoffScaleY(targetHeightPx: Float, canvasSidePx: Float) = (MARK_KY / MARK_VIEWPORT * targetHeightPx) / (canvasSidePx / BOX_UNITS)
    /** 108 视口中心（54,54）落在主页标志框里的位置（占边长比例）。 */
    val handoffCenterX: Float get() = (MARK_KX * CENTER + MARK_TX) / MARK_VIEWPORT
    val handoffCenterY: Float get() = (MARK_KY * CENTER + MARK_TY) / MARK_VIEWPORT
    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    /** 最后一块落位的时刻。 */
    val lastPieceEndMs: Float get() = PIECES.maxOf { it.delayMs } + PIECE_MS

    /** 两个 ARGB 颜色按 [t] 线性混合。 */
    fun lerpArgb(a: Long, b: Long, t: Float): Long {
        fun ch(c: Long, s: Int) = ((c shr s) and 0xFF).toFloat()
        var out = 0L
        for (s in intArrayOf(24, 16, 8, 0)) out = out or ((ch(a, s) + (ch(b, s) - ch(a, s)) * clamp01(t)).toInt().toLong().coerceIn(0, 255) shl s)
        return out
    }
    /** [ms] 时刻转动渐变的色标（3.5.1：颜色不再收成单色，收尾由 LM 渐变层按 [lmMix] 盖上）。 */
    @Suppress("UNUSED_PARAMETER")
    fun stopsAt(ms: Float): List<Pair<Float, Long>> = GRADIENT
    /** 收尾某点（108 视口坐标）的颜色：转动渐变（按 [stopsAt]）与 LM 渐变按 [lmMix] 混合；只给单测核对收尾颜色用。 */
    fun lmColorAt(x: Float, y: Float): Long {
        val dx = LM_X1 - LM_X0; val dy = LM_Y1 - LM_Y0
        val t = clamp01(((x - LM_X0) * dx + (y - LM_Y0) * dy) / (dx * dx + dy * dy))
        return lerpArgb(LM_START, LM_END, t)
    }
}

/** 开屏只在冷启动播一次：进程里第一次 [claim] 返回 true，之后都是 false。 */
object SplashGate {
    @Volatile private var played = false
    @Synchronized fun claim(): Boolean = if (played) false else { played = true; true }
}

/** 品牌色：主色 #5B6FF5；浅混色渐变 LM #5B6FF5→#1FA8E8（图标工程 palette.py）。3.5.1 起 App 内标志统一用 LM 渐变（ic_iris_mark_lm）；
 *  单色 ic_iris_mark 只留给悬浮球（白色）和通知小图标这类系统着色的位置。 */
object IridisBrand {
    const val MARK = 0xFF5B6FF5L
    // 3.7.2（RJ 12-18）：浅混色再淡一点——#5B6FF5→#1FA8E8 改 #818EE3→#4BA6D0（饱和度 ×0.72、亮度 +4%）；单色 MARK 不变。
    const val GRADIENT_START = 0xFF818EE3L
    const val GRADIENT_END = 0xFF4BA6D0L
}
