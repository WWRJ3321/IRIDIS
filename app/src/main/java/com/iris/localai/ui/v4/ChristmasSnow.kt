package com.iris.localai.ui.v4

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import kotlin.math.sin
import kotlin.random.Random

/**
 * 4.0.0 Beta1（RJ 12-20）：圣诞彩蛋。12-23 到 12-26 打开 App 时主页飘一阵雪（约 20 秒，最后 3 秒淡出），
 * 不挡点击；减少动画 / 省电时不下。配合原有的圣诞问候语。
 */
object ChristmasSnow {
    const val DURATION_MS = 20_000L
    const val FADE_MS = 3_000L
    const val FLAKES = 46
    /** 4.0.0 Beta2：约四成画成六角雪花。 */
    const val CRYSTAL_SHARE = 0.4f
    /** 本进程里已经下过一次（转屏、回到前台不再重下）。 */
    @Volatile var played = false
    fun startPreview() { played = false; SnowPreview.on = true }

    fun active(date: LocalDate): Boolean = date.monthValue == 12 && date.dayOfMonth in 23..26 /* RJ 12-20：改 23–26 */

    /** 0..1 的整体透明度：开头 0.8 秒淡入，结尾 [FADE_MS] 淡出，之后 0。 */
    fun alphaAt(t: Long): Float = when {
        t < 0L || t >= DURATION_MS -> 0f
        t < 800L -> t / 800f
        t > DURATION_MS - FADE_MS -> (DURATION_MS - t) / FADE_MS.toFloat()
        else -> 1f
    }

    /** [crystal]：4.0.0 Beta2（RJ 12-20「只有点」）画成六角雪花（会慢慢转），其余还是小圆点。 */
    data class Flake(val x: Float, val y0: Float, val r: Float, val speed: Float, val sway: Float, val phase: Float, val crystal: Boolean = false, val spin: Float = 0f)

    fun flakes(seed: Int = 1225): List<Flake> {
        val rnd = Random(seed)
        return List(FLAKES) {
            val crystal = rnd.nextFloat() < CRYSTAL_SHARE
            Flake(
                x = rnd.nextFloat(), y0 = rnd.nextFloat(),
                // 雪花比圆点大一圈，落得稍慢
                r = if (crystal) 4.5f + rnd.nextFloat() * 4.5f else 1.6f + rnd.nextFloat() * 2.8f,
                speed = (0.05f + rnd.nextFloat() * 0.07f) * (if (crystal) 0.8f else 1f),   // 屏高 / 秒
                sway = 6f + rnd.nextFloat() * 14f,
                phase = rnd.nextFloat() * 6.28f,
                crystal = crystal,
                spin = (rnd.nextFloat() - 0.5f) * 60f,   // 度 / 秒
            )
        }
    }
}

@Composable
fun ChristmasSnowOverlay(enabled: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    if (!enabled || ChristmasSnow.played) return
    val flakes = remember { ChristmasSnow.flakes() }
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (t < ChristmasSnow.DURATION_MS) {
            t = withFrameMillis { it } - start
        }
        ChristmasSnow.played = true
        SnowPreview.on = false
    }
    val a = ChristmasSnow.alphaAt(t)
    if (a <= 0f && t >= ChristmasSnow.DURATION_MS) return
    val color = if (dark) Color.White else Color(0xFFB9C7F2)
    Canvas(modifier.fillMaxSize()) {
        val sec = t / 1000f
        for (f in flakes) {
            val y = ((f.y0 + sec * f.speed) % 1f) * (size.height + 20f) - 10f
            val x = f.x * size.width + sin(sec * 1.3f + f.phase) * f.sway * density / 2f
            if (f.crystal) drawCrystal(color.copy(alpha = 0.9f * a), Offset(x, y), f.r * density, f.phase * 57f + sec * f.spin)
            else drawCircle(color.copy(alpha = 0.85f * a), radius = f.r * density, center = Offset(x, y))
        }
    }
}

/** 4.0.0 Beta4 第3包：MainActivity 算好「现在下不下」，对话页内容层（ChatScreen）照着画。 */
object SnowGate {
    var on by androidx.compose.runtime.mutableStateOf(false)
}

/** 设置 › 预览圣诞雪：不看日期马上下一次。单独放一个对象，ChristmasSnow 本身不碰 Compose 状态（纯 JVM 单测能直接用）。 */
object SnowPreview {
    var on by androidx.compose.runtime.mutableStateOf(false)
}

/** 六角雪花：六根主枝，每根在 55% 处分两根小枝，中心一个小点。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCrystal(color: Color, c: Offset, r: Float, deg: Float) {
    val w = (r * 0.16f).coerceAtLeast(1f)
    for (i in 0 until 6) {
        val a = Math.toRadians((deg + i * 60f).toDouble())
        val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
        val tip = Offset(c.x + dx * r, c.y + dy * r)
        drawLine(color, c, tip, strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val m = Offset(c.x + dx * r * 0.55f, c.y + dy * r * 0.55f)
        for (side in intArrayOf(-1, 1)) {
            val b = a + side * Math.PI / 4
            val e = Offset(m.x + kotlin.math.cos(b).toFloat() * r * 0.32f, m.y + kotlin.math.sin(b).toFloat() * r * 0.32f)
            drawLine(color, m, e, strokeWidth = w * 0.85f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
    drawCircle(color, radius = w * 1.2f, center = c)
}
