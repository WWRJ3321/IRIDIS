package com.iris.localai.ui.v4

import androidx.activity.compose.BackHandler
import com.iris.localai.ui.icons.IrisIcons
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.Icon
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
    /** 开屏卡片要点（图标 + 文案）。新功能做完就往这里加一行；超过 6 行卡片会太高，旧的往后挤掉。 */
    val HIGHLIGHTS: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, Int>> get() = listOf(
        IrisIcons.Spark to R.string.v4i_h1,   // 全新的版本开屏
        IrisIcons.Voice to R.string.v4i_h8,   // 同声翻译（Beta4 第 2 包）
        // 4.0.0 Beta7（RJ 12-25）：「工坊」和「工坊小游戏」是一回事，并成一行；空出的一行给老芯片兼容引擎；文案少用标点
        IrisIcons.Layers to R.string.v4i_h4,  // 工坊 + 小游戏（Beta2 / Beta4）
        IrisIcons.Chip to R.string.v4i_h9,    // 老芯片也能跑 GGUF（Beta5 #41）
        IrisIcons.Clock to R.string.v4i_h5,   // 长任务模式（Beta2）
        IrisIcons.Cube to R.string.v4i_h2,    // 引擎升级 MNN 与 LiteRT-LM
        // 4.0.0 Beta4：最多 6 行，去掉「文件页更清爽」（v4i_h3，最不重要）给小游戏让位；
        // 第 2 包再去掉「语音输入改同音错字」（v4i_h6，Beta3 小改进）给同声翻译让位
    )
    /** "3.7.8 Beta2-full" → 3；解析不了返回 -1。 */
    const val START_DELAY_MS = 500L
    const val ROLL_MS = 1800

    fun major(version: String): Int = Regex("^\\s*(\\d+)").find(version)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    /** "3.7.8-full" → "3.7"；只有主版本时补 ".0"。 */
    fun shortVersion(version: String): String {
        val m = Regex("^\\s*(\\d+)(?:\\.(\\d+))?").find(version) ?: return version.trim()
        return m.groupValues[1] + "." + m.groupValues[2].ifEmpty { "0" }
    }

    /** "4.0.0 Beta1-full" → "4.0.0"；不足三段补 ".0"（"3.7" → "3.7.0"）。 */
    fun fullNumber(version: String): String {
        val m = Regex("^\\s*(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").find(version) ?: return version.trim()
        return m.groupValues[1] + "." + m.groupValues[2].ifEmpty { "0" } + "." + m.groupValues[3].ifEmpty { "0" }
    }

    /** "4.0.0 Beta1-full" → "Beta1"；正式版没有后缀返回 ""。 */
    fun suffix(version: String): String =
        version.trim().replace(Regex("^\\d+(\\.\\d+){0,2}"), "").replace(Regex("-(full|lite|play)$"), "").trim()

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
 * 简洁版（RJ 12-20：QQ 音乐那个只给宣传片参考，这里别被它带偏）。第 4 包重做排版（RJ「也不是很好看」）：
 * 主页在后面模糊，一张磨砂卡片浮上来：品牌字标（关于页那个，放大一点）→ 大号 4.0（背后淡淡品牌色光晕）一位一位滚上来，
 * 右边蓝字「4.0.0 Beta1」（RJ 12-20 圈图）→ 三条带图标的短亮点逐条淡入 → 卡片内整宽「开始使用」。圣诞雪是彩蛋，不在这里剧透。
 */
@Composable
fun V4IntroScreen(fromVersion: String, toVersion: String, onDone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val c = Iris.colors
    val enter = remember { Animatable(if (reduce) 1f else 0f) }   // 卡片浮上来
    val roll = remember { Animatable(if (reduce) 1f else 0f) }    // 版本号滚动
    val text = remember { Animatable(if (reduce) 1f else 0f) }    // 亮点、按钮（0..1，三条错开）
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
            text.animateTo(1f, tween(1100, easing = LinearEasing))
            a.await(); b.await()
        }
    }
    // RJ 12-20：卡片用纯净的白（深色用纯深灰），不透明、背后不带彩光
    val cardBg = if (c.isDark) Color(0xFF1C1C1E) else Color.White
    // 4.0.0 Beta2（RJ 12-21「之后还有更新内容要加进去；引擎不只 MNN」）：要点按 [V4Intro.HIGHLIGHTS] 顺序，后续版本往里加一行即可。
    val items = V4Intro.HIGHLIGHTS.map { (icon, res) -> icon to I18n.s(res) }
    // 行数会变：错开间隔按行数分，最后一行也能完整出来
    val step = if (items.size > 1) 0.6f / (items.size - 1) else 0f
    fun stage(i: Int) = ((text.value - i * step) / 0.4f).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxSize()
            .background(c.background.copy(alpha = 0.45f * enter.value))
            // 点空白处不关（之前一碰就没了，看不清）；只认「开始使用」和返回键
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 48.dp.toPx(); val k = 0.96f + 0.04f * enter.value; scaleX = k; scaleY = k }
                .shadow(24.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
                .background(cardBg, RoundedCornerShape(32.dp))
                .border(1.dp, Color.White.copy(alpha = if (c.isDark) 0.08f else 0.6f), RoundedCornerShape(32.dp))
                .padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 22.dp),
        ) {
            // 品牌文字 LOGO：和「关于 IRIDIS」页同一套（墨色字 + 品牌色那一笔）
            Box {
                Icon(painterResource(R.drawable.iridis_wordmark_ink), "IRIDIS", tint = c.text, modifier = Modifier.height(26.dp).width(150.dp))
                Image(painterResource(R.drawable.iridis_wordmark_accent), null, modifier = Modifier.height(26.dp).width(150.dp))
            }
            Spacer(Modifier.height(8.dp))
            // RJ 12-20：Beta1 的字底和 4.0.0 的字底齐平（按基线对齐，不再靠估的底边距）
            val bigBaseline = rollBaselinePx()
            Row {
            Box(Modifier.alignBy { bigBaseline }, contentAlignment = Alignment.CenterStart) {
                RollingNumber(V4Intro.fullNumber(fromVersion), V4Intro.fullNumber(toVersion), roll.value)
            }
            // RJ 12-20 圈图：大蓝字就是完整的 4.0.0，后面跟一个小一点的 Beta1（同一行，不另开一块）
            val sfx = V4Intro.suffix(toVersion)
            if (sfx.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    sfx,
                    style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, brush = Brush.verticalGradient(listOf(BrandA, BrandB))),
                    modifier = Modifier.alignByBaseline().graphicsLayer { alpha = roll.value },
                    maxLines = 1,
                )
            }
            }
            Spacer(Modifier.height(22.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEachIndexed { i, (icon, label) ->
                    Row(
                        Modifier.fillMaxWidth().graphicsLayer { val t = stage(i); alpha = t; translationY = (1f - t) * 8.dp.toPx() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(36.dp).background(BrandA.copy(alpha = if (c.isDark) 0.22f else 0.10f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(icon, null, tint = if (c.isDark) BrandB else BrandA, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(14.dp))
                        Text(label, color = c.text, style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium), maxLines = 2)
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { val t = stage(items.size - 1); alpha = t }
                    .heightIn(min = 50.dp)
                    // RJ 12-20：按下的波纹要跟按钮一样圆（先裁成胶囊再 clickable，之前是方的）
                    .clip(RoundedCornerShape(25.dp))
                    .background(Brush.horizontalGradient(listOf(BrandA, BrandB)))
                    .clickable(enabled = text.value > 0.9f) { finish() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(I18n.s(R.string.v4i_start), color = Color.White, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)) }
        }
    }
}

private val ROLL_CELL = 88.dp
private val rollStyle get() = TextStyle(fontSize = 72.sp, lineHeight = 88.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp, brush = Brush.verticalGradient(listOf(BrandA, BrandB)))

/** 滚轮数字在 88dp 格子里居中后的基线位置（px），给后面的 Beta1 对齐用。 */
@Composable
private fun rollBaselinePx(): Int {
    val m = androidx.compose.ui.text.rememberTextMeasurer()
    val cellPx = with(LocalDensity.current) { ROLL_CELL.toPx() }
    return remember(m, cellPx) {
        val t = m.measure("4", rollStyle)
        ((cellPx - t.size.height) / 2f + t.firstBaseline).toInt()
    }
}

/** 一位一个滚轮，左边的位先停（每位错开一点），最后落在新版本号上。 */
@Composable
private fun RollingNumber(from: String, to: String, progress: Float, modifier: Modifier = Modifier) {
    val plan = remember(from, to) { V4Intro.rollPlan(from, to) }
    val cell: Dp = ROLL_CELL
    val style = rollStyle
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
                // RJ 12-20 录屏：数字在硬边窗口里被切成半个。滚动时上下边缘渐隐（数字淡入淡出），停稳后遮罩消失、字完整。
                val fade = kotlin.math.min(p / 0.05f, (1f - p) / 0.15f).coerceIn(0f, 1f)
                Box(
                    Modifier.height(cell).clipToBounds()
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            if (fade > 0.01f) {
                                val edge = Color.Black.copy(alpha = 1f - fade)
                                drawRect(
                                    Brush.verticalGradient(0f to edge, 0.22f to Color.Black, 0.78f to Color.Black, 1f to edge),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                                )
                            }
                        }
                        .then(if (mb > 0.05f) Modifier.blur(radiusX = 0.dp, radiusY = mb.dp) else Modifier),
                ) {
                    Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset { IntOffset(0, -(p * steps * cellPx).toInt()) }) {
                        chars.forEach { ch -> Box(Modifier.height(cell), contentAlignment = Alignment.Center) { Text(ch.toString(), style = style) } }
                    }
                }
            }
        }
    }
}
