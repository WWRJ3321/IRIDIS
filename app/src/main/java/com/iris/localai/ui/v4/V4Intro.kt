package com.iris.localai.ui.v4

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.localai.R
import com.iris.localai.I18n
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.LocalReduceMotion
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/**
 * 4.0.0 Beta1（RJ 12-20）：升级到 V4 后第一次打开放一次的「更新了」开屏。
 * 一张卡片，大号版本号从旧版一位一位滚到 4.0。点任意处或「开始使用」进入，之后照常弹「此次更新」。
 */
object V4Intro {
    /** "3.7.8 Beta2-full" → 3；解析不了返回 -1。 */
    const val START_DELAY_MS = 500L
    const val ROLL_MS = 1800

    fun major(version: String): Int = Regex("^\\s*(\\d+)").find(version)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    /** "3.7.8-full" → "3.7"；只有主版本时补 ".0"。 */
    fun shortVersion(version: String): String {
        val m = Regex("^\\s*(\\d+)(?:\\.(\\d+))?").find(version) ?: return version.trim()
        return m.groupValues[1] + "." + m.groupValues[2].ifEmpty { "0" }
    }

    /** 只给「从 3.x 或更早升上来」的人看；全新安装（还没看过任何版本）不放。 */
    fun shouldShow(seen: String, current: String): Boolean {
        if (seen.isBlank()) return false
        val from = major(seen)
        return from in 0..3 && major(current) >= 4
    }

    /**
     * 每一位要滚过的数字（含起止）。新旧位数不同时左边补空位；非数字（点号）原样不滚。
     * 数字只往前滚：7 → 0 走 7、8、9、0。
     */
    fun rollPlan(from: String, to: String): List<List<Char>> {
        val n = maxOf(from.length, to.length)
        val a = from.padStart(n, ' ')
        val b = to.padStart(n, ' ')
        return (0 until n).map { i ->
            val x = a[i]; val y = b[i]
            if (!y.isDigit()) listOf(y)
            else if (!x.isDigit()) listOf(y)
            else {
                val out = ArrayList<Char>()
                var d = x - '0'
                out += x
                while (d != y - '0') { d = (d + 1) % 10; out += ('0' + d) }
                out
            }
        }
    }
}

private val BrandA = Color(0xFF5B6FF5)
private val BrandB = Color(0xFF1FA8E8)

/**
 * 简洁版（RJ 12-20：QQ 音乐那个只给宣传片参考，这里别被它带偏）：
 * 主页在后面模糊（RJ：模糊要有），一张磨砂卡片从下面轻轻浮上来，卡片上大号版本号从旧版一位一位滚到 4.0，下面两行要点和「开始使用」。
 */
@Composable
fun V4IntroScreen(fromVersion: String, toVersion: String, highlights: List<String>, onDone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val c = Iris.colors
    val enter = remember { Animatable(if (reduce) 1f else 0f) }   // 卡片浮上来
    val roll = remember { Animatable(if (reduce) 1f else 0f) }    // 版本号滚动
    val text = remember { Animatable(if (reduce) 1f else 0f) }    // 要点、按钮
    val done = remember { booleanArrayOf(false) }
    val finish = { if (!done[0]) { done[0] = true; onDone() } }
    BackHandler { finish() }
    LaunchedEffect(Unit) {
        if (reduce) return@LaunchedEffect
        coroutineScope {
            // RJ 12-20「开屏没看清」：放慢，等开屏飞入落定再出来，版本号滚完才出要点
            delay(V4Intro.START_DELAY_MS)
            val a = async { enter.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
            delay(500)
            val b = async { roll.animateTo(1f, tween(V4Intro.ROLL_MS, easing = FastOutSlowInEasing)) }
            delay(V4Intro.ROLL_MS - 200L)
            text.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            a.await(); b.await()
        }
    }
    val cardBg = if (c.isDark) Color(0xFF1C1C1E).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.88f)
    Box(
        Modifier
            .fillMaxSize()
            .background(c.background.copy(alpha = 0.55f * enter.value))
            // 点空白处不关（之前一碰就没了，看不清）；只认「开始使用」和返回键
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 40.dp.toPx() }
                    .background(cardBg, RoundedCornerShape(28.dp))
                    .border(1.dp, BrandA.copy(alpha = if (c.isDark) 0.35f else 0.16f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 24.dp, vertical = 26.dp),
            ) {
                Text("IRIDIS", color = c.textSecondary, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp))
                Spacer(Modifier.height(10.dp))
                RollingNumber(V4Intro.shortVersion(fromVersion), V4Intro.shortVersion(toVersion), roll.value)
                Spacer(Modifier.height(6.dp))
                Text(I18n.s(R.string.v4i_sub, toVersion), color = c.textSecondary, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp))
                if (highlights.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Column(
                        Modifier.graphicsLayer { alpha = text.value },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        highlights.take(3).forEach { h ->
                            Row(verticalAlignment = Alignment.Top) {
                                Box(Modifier.padding(top = 7.dp).size(6.dp).background(BrandA, RoundedCornerShape(3.dp)))
                                Spacer(Modifier.width(10.dp))
                                Text(h, color = c.text, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp), maxLines = 2)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier
                    .graphicsLayer { alpha = text.value; translationY = (1f - text.value) * 10.dp.toPx() }
                    .widthIn(min = 180.dp)
                    .heightIn(min = 48.dp)
                    .background(Brush.horizontalGradient(listOf(BrandA, BrandB)), RoundedCornerShape(24.dp))
                    .clickable(enabled = text.value > 0.9f) { finish() }
                    .padding(horizontal = 28.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(I18n.s(R.string.v4i_start), color = Color.White, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)) }
        }
    }
}

/** 一位一个滚轮，左边的位先停（每位错开一点），最后落在新版本号上。 */
@Composable
private fun RollingNumber(from: String, to: String, progress: Float, modifier: Modifier = Modifier) {
    val plan = remember(from, to) { V4Intro.rollPlan(from, to) }
    val cell: Dp = 84.dp
    val style = TextStyle(fontSize = 72.sp, lineHeight = 84.sp, fontWeight = FontWeight.Bold, brush = Brush.verticalGradient(listOf(BrandA, BrandB)))
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        plan.forEachIndexed { i, chars ->
            if (chars.size == 1) {
                Box(Modifier.height(cell), contentAlignment = Alignment.Center) { Text(chars[0].toString(), style = style) }
            } else {
                val start = (i * 0.12f).coerceAtMost(0.4f)
                val p = ((progress - start) / (1f - start)).coerceIn(0f, 1f)
                val steps = chars.size - 1
                // 滚动时竖向带一点动态模糊，停下来就清晰（Android 12 以下 blur 不生效，照样能看）
                val mb = (kotlin.math.sin(p * Math.PI).toFloat() * 4f).coerceAtLeast(0f)
                Box(Modifier.height(cell).clipToBounds().then(if (mb > 0.05f) Modifier.blur(radiusX = 0.dp, radiusY = mb.dp) else Modifier)) {
                    Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset { IntOffset(0, -(p * steps * cellPx).toInt()) }) {
                        chars.forEach { ch -> Box(Modifier.height(cell), contentAlignment = Alignment.Center) { Text(ch.toString(), style = style) } }
                    }
                }
            }
        }
    }
}
