package com.iris.localai.ui.quips

import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/**
 * 3.0 生成界面闲言碎语：长等待时（生图、加载模型、长思考）在进度下面轮换一句小话。
 * 只是点缀：短、不卖萌过头、不打扰（设置 › 外观 可关，[com.iris.localai.data.AppSettings.idleQuips]）。纯 JVM（单测）。
 */
object IdleQuips {
    enum class Scene { IMAGE, LOAD, THINK }

    const val ROTATE_MS = 4200L

    private val ZH = mapOf(
        Scene.IMAGE to listOf(
            "正在从噪点里把画捞出来…", "颜料还没干，别催～", "先画轮廓，再上颜色", "每一步都在少一点模糊",
            "像素们正在排队就位", "这一笔有点难，稍等", "GPU 在认真加班", "构图已定，正在打光",
            "给画面加一点点光", "细节正在一颗颗长出来", "去噪中，越来越清楚了", "手机有点热？它在努力画", "快好了，先别锁屏",
        ),
        Scene.LOAD to listOf(
            "把几十亿个参数搬进内存…", "模型正在伸懒腰", "第一次加载会慢一点，下次就快了", "正在给权重找座位",
            "内存腾地方中", "热身一下，马上开聊",
            "一页页翻开它的记忆", "正在唤醒神经元", "数据在内存里排好队了吗", "离线也能聊，就是要先加载一下",
        ),
        Scene.THINK to listOf(
            "让它多想一会儿", "正在把思路理顺", "草稿纸写满了一页", "换个角度再想想", "快想通了",
            "先打个草稿", "在心里默算一遍", "这题有点意思", "把线索串起来", "再检查一下有没有漏掉",
        ),
    )
    private val TW = mapOf(
        Scene.IMAGE to listOf("正在從雜訊裡把畫撈出來…", "顏料還沒乾，別催～", "先畫輪廓，再上顏色", "像素們正在排隊就位", "GPU 在認真加班", "細節正在一顆顆長出來", "快好了，先別鎖屏"),
        Scene.LOAD to listOf("把幾十億個參數搬進記憶體…", "模型正在伸懶腰", "第一次載入會慢一點", "熱身一下，馬上開聊", "正在喚醒神經元"),
        Scene.THINK to listOf("讓它多想一會兒", "正在把思路理順", "快想通了", "先打個草稿", "把線索串起來"),
    )
    private val EN = mapOf(
        Scene.IMAGE to listOf("Pulling a picture out of the noise…", "Paint's still wet", "Outline first, colour next", "Pixels are lining up", "The GPU is working overtime", "Details are growing in", "Almost done, keep the screen on"),
        Scene.LOAD to listOf("Moving billions of weights into memory…", "The model is stretching", "First load is slow, next time is quick", "Warming up", "Waking up the neurons"),
        Scene.THINK to listOf("Letting it think a little longer", "Untangling the idea", "Almost there", "Sketching a draft", "Connecting the dots"),
    )
    /** 深夜（0–5 点）偶尔插一句。 */
    private val NIGHT_ZH = listOf("这么晚还在折腾，注意休息", "夜深了，屏幕调暗一点吧", "熬夜伤身，早点睡哦")
    /** 3.2.0 清晨（6–8 点）偶尔插一句。 */
    private val MORNING_ZH = listOf("早上好，今天也加油", "先喝口水再开始吧")
    private val MORNING_EN = listOf("Good morning!", "Grab some water first")
    private val NIGHT_EN = listOf("It's late — remember to rest", "Late night? Dim the screen a bit")

    fun lines(scene: Scene, lang: String = I18n.uiLang(), hour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), today: java.time.LocalDate = java.time.LocalDate.now()): List<String> {
        val zh = lang.startsWith("zh")
        val base = when {
            lang == "zh-TW" -> TW
            zh -> ZH
            else -> EN
        }[scene].orEmpty()
        val night = if (hour in 0..4) (if (zh) NIGHT_ZH else NIGHT_EN) else emptyList()
        val morning = if (hour in 6..8) (if (zh) MORNING_ZH else MORNING_EN) else emptyList()
        // 3.2.0 节日彩蛋：节日当天插一句节日问候。
        val holiday = listOfNotNull(Holidays.greeting(today, lang))
        return base + night + morning + holiday
    }

    /** 3.2.0 碎碎念：空对话页连点标志 7 下时冒出来的一句（彩蛋）。 */
    private val MURMUR_ZH = listOf(
        "别戳啦，我在呢", "你发现了一个彩蛋！", "我住在你手机里，不联网也能聊", "今天也要好好吃饭",
        "转晕了…", "偷偷告诉你：长按思考可以调档位", "再点就要收费了（骗你的）",
    )
    private val MURMUR_TW = listOf("別戳啦，我在呢", "你發現了一個彩蛋！", "我住在你手機裡，不聯網也能聊", "轉暈了…", "再點就要收費了（騙你的）")
    private val MURMUR_EN = listOf("Stop poking, I'm here", "You found an easter egg!", "I live on your phone, no internet needed", "So dizzy…", "One more tap costs extra (kidding)")

    fun murmurs(lang: String = I18n.uiLang()): List<String> = when {
        lang == "zh-TW" -> MURMUR_TW
        lang.startsWith("zh") -> MURMUR_ZH
        else -> MURMUR_EN
    } + I18n.s(com.iris.localai.R.string.b351_iris_flower) // 3.5.1：「IRIDIS 是鸢尾花的意思」（RJ 12-11 改回花名），6 种语言都有这一句

    /**
     * 3.7.2 第 2 包（RJ 12-18 13:28 截图：没点它却自己冒出「别戳啦，我在呢」）：主页问候分两类——
     * [homeIdle] 是没人碰时每 10 秒轮换的话；[pokes] 只在连点 LOGO 5 下时说（「别戳啦」这类）。「你发现了一个彩蛋」不再用（已不算彩蛋）。
     */
    private val HOME_ZH = listOf(
        "我住在你手机里，不联网也能聊", "今天也要好好吃饭", "偷偷告诉你：长按思考可以调档位", "想到什么就问吧", "今天想聊点什么？",
    )
    private val HOME_TW = listOf("我住在你手機裡，不聯網也能聊", "今天也要好好吃飯", "偷偷告訴你：長按思考可以調檔位", "想到什麼就問吧", "今天想聊點什麼？")
    private val HOME_EN = listOf("I live on your phone, no internet needed", "Don't forget to eat well today", "Tip: long-press Think to pick a level", "Ask me anything", "What shall we talk about today?")
    private data class HomeLines(val idle: List<String>, val morning: String, val night: String, val poke: List<String>)

    private val localizedHome = mapOf(
        "de" to HomeLines(
            listOf("Ich bin auch offline für dich da", "Denk heute an eine gute Mahlzeit", "Halte die Denktaste gedrückt, um die Stufe zu ändern", "Frag mich, was du möchtest", "Worüber reden wir heute?"),
            "Guten Morgen!", "Schon so spät? Gönn dir eine Pause.",
            listOf("Ich bin ja da!", "Mir wird schwindelig …", "Noch mal?", "Das kitzelt!"),
        ),
        "es" to HomeLines(
            listOf("Podemos hablar sin conexión", "Acuérdate de comer bien hoy", "Mantén pulsado el botón de razonamiento para cambiar el nivel", "Pregúntame lo que quieras", "¿De qué hablamos hoy?"),
            "¡Buenos días!", "Ya es tarde, descansa un poco.",
            listOf("¡Aquí estoy!", "Me mareo…", "¿Otra vez?", "¡Qué cosquillas!"),
        ),
        "ja" to HomeLines(
            listOf("オフラインでも話せるよ", "今日もごはんをしっかり食べてね", "思考ボタンを長押しするとレベルを変えられるよ", "何でも聞いてね", "今日は何を話そうか？"),
            "おはよう！", "もう遅いね。そろそろ休もうか。",
            listOf("ここにいるよ！", "目が回る…", "もう一回？", "くすぐったい！"),
        ),
    )
    private val POKE_ZH = listOf("别戳啦，我在呢", "转晕了…", "再点就要收费了（骗你的）", "痒，别戳了")
    private val POKE_TW = listOf("別戳啦，我在呢", "轉暈了…", "再點就要收費了（騙你的）", "癢，別戳了")
    private val POKE_EN = listOf("Stop poking, I'm here", "So dizzy…", "One more tap costs extra (kidding)", "That tickles!")

    /** 没人碰时主页轮换的话：日常几句 + 清晨 / 深夜问候（按钟点）+「IRIDIS 是鸢尾花的意思」。不含戳它的话。 */
    fun homeIdle(lang: String = I18n.uiLang(), hour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)): List<String> {
        val zh = lang.startsWith("zh")
        localizedHome[lang.substringBefore('-')]?.let { lines ->
            return lines.idle + when (hour) {
                in 0..4 -> listOf(lines.night)
                in 6..8 -> listOf(lines.morning)
                else -> emptyList()
            } + I18n.s(com.iris.localai.R.string.b351_iris_flower)
        }
        val base = when { lang == "zh-TW" -> HOME_TW; zh -> HOME_ZH; else -> HOME_EN }
        val night = if (hour in 0..4) (if (zh) NIGHT_ZH else NIGHT_EN) else emptyList()
        val morning = if (hour in 6..8) (if (zh) MORNING_ZH else MORNING_EN) else emptyList()
        return base + night + morning + I18n.s(com.iris.localai.R.string.b351_iris_flower)
    }

    /** 连点 LOGO 5 下时说的话。 */
    fun pokes(lang: String = I18n.uiLang()): List<String> = localizedHome[lang.substringBefore('-')]?.poke ?: when { lang == "zh-TW" -> POKE_TW; lang.startsWith("zh") -> POKE_ZH; else -> POKE_EN }

    /** 第 [tick] 次轮换显示哪一句（同一 [seed] 顺序固定，不连续重复）。 */
    fun at(lines: List<String>, tick: Int, seed: Int): String {
        if (lines.isEmpty()) return ""
        val n = lines.size
        val start = Math.floorMod(seed, n)
        val step = if (n > 2) 1 + Math.floorMod(seed / n, n - 1) else 1
        return lines[Math.floorMod(start + tick * step, n)]
    }
}

/** 等待中轮换的一行小字；[active] 为 false 或设置关掉时不显示。 */
@Composable
fun IdleQuip(scene: IdleQuips.Scene, active: Boolean, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { (ctx.applicationContext as IrisApp).container.settings.settings }
    val on = settings.collectAsStateWithLifecycle().value.idleQuips
    if (!active || !on) return
    val lines = remember(scene) { IdleQuips.lines(scene) }
    val seed = remember { (System.nanoTime() and 0x7FFF).toInt() }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(scene) { while (true) { delay(IdleQuips.ROTATE_MS); tick++ } }
    val reduce = LocalReduceMotion.current
    AnimatedContent(IdleQuips.at(lines, tick, seed), transitionSpec = { if (reduce) androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None) else IrisMotion.crossfade() }, label = "quip", modifier = modifier) { t ->
        Text(t, style = IrisType.caption, color = Iris.colors.textTertiary, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
