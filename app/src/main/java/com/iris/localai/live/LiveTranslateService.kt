package com.iris.localai.live

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.components.Components
import com.iris.localai.data.ThemeMode
import com.iris.localai.floating.FloatingService
import com.iris.localai.ui.MainActivity
import com.iris.localai.ui.QuickNav
import com.iris.localai.ui.theme.AccentFill
import com.iris.localai.ui.theme.IrisPalette
import com.iris.localai.voice.LiveSegmenter
import com.iris.localai.voice.Microphone
import com.iris.localai.voice.PlaybackCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * 4.0.0 Beta4 第 2 包：同声翻译悬浮窗。
 *
 * 录音（麦克风，或经用户同意的「手机声音」）→ [LiveSegmenter]（和语音输入同一套 VAD 分句 + 识别）→ 定稿句进
 * [LiveTranslate.Queue] → 单独的协程逐句翻译（离线包优先，否则当前对话模型），翻译慢也不挡识别。
 * 只在窗口开着且没暂停时录音；关窗口即停止录音、释放这次加载的识别 / 翻译模型并停服务。
 * 前台服务类型：麦克风；录手机声音时加 mediaProjection（Android 14 要求）。
 */
class LiveTranslateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private val container get() = (application as IrisApp).container

    @Volatile private var dir = LiveTranslate.Direction.AUTO
    @Volatile private var source = LiveTranslate.Source.MIC
    @Volatile private var paused = false
    @Volatile private var ready = false
    private var closing = false

    private val board = LiveTranslate.Board()
    private val queue = LiveTranslate.Queue()
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val incoming = ArrayList<FloatArray>()
    private val flushReq = AtomicBoolean(false)
    @Volatile private var level = 0f

    private var captureJob: Job? = null
    private var loopJob: Job? = null
    private var translateJob: Job? = null
    private var projection: MediaProjection? = null
    private var hinted = false
    private var asrWasLoaded = true
    private var trWasLoaded = true

    // ---- views
    private var root: LinearLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var dot: View? = null
    private var title: TextView? = null
    private var status: TextView? = null
    private var bar: TextView? = null
    private var srcView: TextView? = null
    private var trView: TextView? = null
    private var noticeRow: LinearLayout? = null
    private var noticeText: TextView? = null
    private var noticeGo: TextView? = null
    private var buttons: LinearLayout? = null
    private var pauseBtn: TextView? = null
    private var dirBtn: TextView? = null
    private var srcBtn: TextView? = null
    private var foldBtn: TextView? = null
    private var collapsed = false
    private var statusRes = R.string.b405_lt_loading

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        if (!foreground(withProjection = false)) { stopSelf(); return }
        if (!FloatingService.canDraw(this) || !showWindow()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
        _running.value = true
        scope.launch { begin() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (root == null) { stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            ACTION_STOP -> closeAll()
            ACTION_PROJECTION -> {
                val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
                val code = intent.getIntExtra(EXTRA_CODE, 0)
                if (data != null) usePlayback(code, data) else notice(R.string.b405_lt_play_denied)
            }
            ACTION_DENIED -> notice(R.string.b405_lt_play_denied)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cleanup()
        _running.value = false
        super.onDestroy()
    }

    // ---------------------------------------------------------------- pipeline

    private suspend fun begin() {
        val missing = withContext(Dispatchers.IO) { Components.ensureVoice(this@LiveTranslateService) }
        if (missing != null) { setStatus(R.string.b405_lt_paused); notice(R.string.b405_lt_need_voice) { openApp(null) }; return }
        val rec = container.recognizer
        if (!rec.isAvailable) { setStatus(R.string.b405_lt_paused); notice(R.string.b405_lt_need_asr) { openApp(QuickNav.VOICE_PAGE) }; return }
        asrWasLoaded = rec.isLoaded
        trWasLoaded = container.translator.isLoaded
        val err = withContext(Dispatchers.Default) { runCatching { rec.prepare(LiveTranslate.asrLanguage(dir)) }.exceptionOrNull() }
        if (err != null) { setStatus(R.string.b405_lt_paused); notice(err.message ?: I18n.s(R.string.b405_lt_need_asr)); return }
        if (closing) return
        ready = true
        startLoop()
        startTranslator()
        if (!paused) startCapture()
        setStatus(if (paused) R.string.b405_lt_paused else R.string.b405_lt_listening)
    }

    private fun startCapture() {
        captureJob?.cancel()
        val p = projection
        val src = source
        // 麦克风用识别音源、不开通话降噪 / 回声消除：听的多半是对面的人或外放，通话处理会把远处的声音压掉
        val flow = if (src == LiveTranslate.Source.PLAYBACK && p != null) PlaybackCapture.frames(p) else Microphone.frames(source = android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, effects = false)
        captureJob = scope.launch(Dispatchers.Default) {
            try {
                flow.collect { f ->
                    level = Microphone.rms(f)
                    synchronized(incoming) {
                        incoming.add(f)
                        // 识别跟不上时最多积 20 s，丢最旧的，字幕不越拖越慢
                        while (incoming.size > MAX_BACKLOG) incoming.removeAt(0)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "capture failed ($src)", t)
                level = 0f
                withContext(Dispatchers.Main) {
                    if (src == LiveTranslate.Source.PLAYBACK) { notice(R.string.b405_lt_play_fail); switchToMic() }
                    else { notice(R.string.b405_lt_mic_fail); setPaused(true) }
                }
            }
        }
    }

    private fun stopCapture() {
        captureJob?.cancel(); captureJob = null
        level = 0f
        synchronized(incoming) { incoming.clear() }
    }

    private fun startLoop() {
        val rec = container.recognizer
        loopJob = scope.launch(Dispatchers.Default) {
            val seg = runCatching { LiveSegmenter(rec, tentative = rec.supportsPartial()) }
                .getOrElse { withContext(Dispatchers.Main) { notice(it.message ?: I18n.s(R.string.b405_lt_need_voice)) }; return@launch }
            var lang = LiveTranslate.asrLanguage(dir)
            try {
                while (true) {
                    delay(PARTIAL_MS)
                    if (flushReq.getAndSet(false)) {
                        seg.flush().forEach { finalSentence(it.text) }
                        board.setTentative("")
                        render()
                    }
                    val want = LiveTranslate.asrLanguage(dir)
                    if (want != lang) { lang = want; runCatching { rec.prepare(lang) } }
                    val fresh = synchronized(incoming) { incoming.toList().also { incoming.clear() } }
                    if (fresh.isEmpty()) { render(); continue }
                    val r = seg.step(fresh)
                    r.finals.forEach { finalSentence(it.text) }
                    r.tentative?.let { board.setTentative(it) }
                    render()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "recognition stopped", t)
                withContext(Dispatchers.Main) { notice(t.message ?: I18n.s(R.string.v30_fl_failed)); setPaused(true) }
            } finally {
                seg.release()
            }
        }
    }

    /** 定稿一句：上屏、排队翻译（只译定稿，不译暂定字）。 */
    private fun finalSentence(text: String) {
        if (text.isBlank()) return
        val id = board.add(text)
        queue.offer(LiveTranslate.Item(id, text, LiveTranslate.target(text, dir)))
        signal.trySend(Unit)
    }

    private fun startTranslator() {
        val tr = container.translator
        translateJob = scope.launch {
            for (s in signal) {
                while (true) {
                    val item = queue.take() ?: break
                    val src = LiveTranslate.source(item.target)
                    when (val e = LiveTranslate.engine(tr.packInstalled(src, item.target), tr.modelReady(), tr.modelBusy())) {
                        LiveTranslate.Engine.NONE -> if (!hinted) {
                            hinted = true
                            if (tr.modelReady()) notice(R.string.b405_lt_model_busy)
                            else notice(R.string.b405_lt_no_tr) { openApp(QuickNav.TRANSLATE_PAGE) }
                        }
                        else -> try {
                            tr.translateWith(item.text, src, item.target, offline = e == LiveTranslate.Engine.OFFLINE).collect { t ->
                                board.translate(item.merged, t.trim()); render()
                            }
                        } catch (c: kotlinx.coroutines.CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            Log.w(TAG, "translate failed", t)
                            if (!hinted) { hinted = true; notice(t.message ?: I18n.s(R.string.v30_fl_failed)) }
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- controls

    private fun setPaused(p: Boolean) {
        paused = p
        if (p) { stopCapture(); flushReq.set(true) } else if (ready) startCapture()
        pauseBtn?.text = I18n.s(if (p) R.string.b405_lt_resume else R.string.b405_lt_pause)
        if (ready) setStatus(if (p) R.string.b405_lt_paused else R.string.b405_lt_listening)
    }

    private fun cycleDirection() {
        dir = dir.next()
        dirBtn?.text = dirLabel()
    }

    private fun dirLabel(): String = I18n.s(when (dir) {
        LiveTranslate.Direction.AUTO -> R.string.b405_lt_dir_auto
        LiveTranslate.Direction.ZH_EN -> R.string.b405_lt_dir_zhen
        LiveTranslate.Direction.EN_ZH -> R.string.b405_lt_dir_enzh
    })

    private fun toggleSource() {
        if (source == LiveTranslate.Source.PLAYBACK) { switchToMic(); return }
        if (!LiveTranslate.canCapturePlayback(Build.VERSION.SDK_INT)) { notice(R.string.b405_lt_play_fail); return }
        runCatching { LiveTranslateActivity.askPlayback(this) }.onFailure { notice(R.string.b405_lt_play_fail) }
    }

    /** 用户在同意框里点了允许：前台服务加上 mediaProjection 类型后再拿投屏令牌（Android 14 的顺序要求）。 */
    private fun usePlayback(code: Int, data: Intent) {
        if (!foreground(withProjection = true)) { notice(R.string.b405_lt_play_fail); return }
        val p = runCatching { getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data) }.getOrNull()
        if (p == null) { foreground(withProjection = false); notice(R.string.b405_lt_play_fail); return }
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { main.post { if (projection === p) { projection = null; if (source == LiveTranslate.Source.PLAYBACK) switchToMic() } } }
        }, main)
        projection?.stop()
        projection = p
        source = LiveTranslate.Source.PLAYBACK
        srcBtn?.text = I18n.s(R.string.b405_lt_src_play)
        clearNotice()
        flushReq.set(true)
        if (ready && !paused) startCapture()
    }

    private fun switchToMic() {
        source = LiveTranslate.Source.MIC
        srcBtn?.text = I18n.s(R.string.b405_lt_src_mic)
        val p = projection; projection = null
        runCatching { p?.stop() }
        foreground(withProjection = false)
        flushReq.set(true)
        if (ready && !paused) startCapture()
    }

    private fun openApp(page: String?) {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (page != null) i.putExtra(QuickNav.EXTRA_PAGE, page)
        runCatching { startActivity(i) }
    }

    private fun closeAll() {
        if (closing) return
        cleanup()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 停录音、停识别和翻译、收窗口；这次才加载的识别 / 离线翻译模型释放掉（不占内存）。可重复调用。 */
    private fun cleanup() {
        if (closing) return
        closing = true
        captureJob?.cancel(); translateJob?.cancel()
        val loop = loopJob
        loop?.cancel()
        signal.close()
        queue.clear()
        runCatching { projection?.stop() }; projection = null
        root?.let { runCatching { wm.removeView(it) } }; root = null
        val rec = container.recognizer
        val tr = container.translator
        val releaseAsr = ready && !asrWasLoaded
        val releaseTr = ready && !trWasLoaded
        container.scope.launch {
            loop?.join()
            if (releaseAsr) runCatching { rec.release() }
            if (releaseTr && tr.isLoaded) tr.release()
        }
        scope.cancel()
    }

    // ---------------------------------------------------------------- window

    private class Look(val surface: Int, val text: Int, val sub: Int, val accent: Int, val chip: Int, val dark: Boolean)

    /** 和悬浮球一样取 App 当前主题（深浅色 + 配色）。 */
    private fun look(): Look {
        val s = container.settings.current
        val sysDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (s.themeMode) { ThemeMode.LIGHT -> false; ThemeMode.DARK -> true; else -> sysDark }
        val c = IrisPalette.of(s.themePalette).colors(dark)
        val base = if (dark) c.surfaceElevated.toArgb() else android.graphics.Color.WHITE
        return Look(ColorUtils.setAlphaComponent(base, 0xEE), c.text.toArgb(), c.textSecondary.toArgb(), c.accent.toArgb(), c.surfaceVariant.toArgb(), dark)
    }

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun showWindow(): Boolean {
        val l = look()
        val dm = resources.displayMetrics
        val w = minOf(dm.widthPixels - dp(24f), dp(520f))
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(12f); setPadding(p, dp(8f), p, p)
            background = GradientDrawable().apply {
                cornerRadius = dp(20f).toFloat(); setColor(l.surface)
                setStroke(dp(0.8f).coerceAtLeast(1), ColorUtils.setAlphaComponent(android.graphics.Color.WHITE, if (l.dark) 0x26 else 0x99))
            }
            elevation = dp(8f).toFloat()
        }
        // 顶栏：拖动把手（收起后就是一条细栏）
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(32f) }
        val d = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(l.sub) } }
        head.addView(d, LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(8f) })
        val t = TextView(this).apply {
            text = I18n.s(R.string.b405_lt); setTextColor(l.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        head.addView(t)
        val st = TextView(this).apply { setTextColor(l.sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); text = I18n.s(statusRes); maxLines = 1 }
        head.addView(st, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8f) })
        val b = TextView(this).apply {
            setTextColor(l.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); maxLines = 1; ellipsize = TextUtils.TruncateAt.START; visibility = View.GONE
        }
        head.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val fold = TextView(this).apply {
            text = "—"; setTextColor(l.sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); gravity = Gravity.CENTER
            contentDescription = I18n.s(R.string.b405_lt_collapse)
            setOnClickListener { setCollapsed(!collapsed) }
        }
        head.addView(fold, LinearLayout.LayoutParams(dp(36f), dp(32f)))
        val x = TextView(this).apply {
            text = "✕"; setTextColor(l.sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); gravity = Gravity.CENTER
            contentDescription = I18n.s(R.string.b405_lt_close); visibility = View.GONE
            setOnClickListener { closeAll() }
        }
        head.addView(x, LinearLayout.LayoutParams(dp(32f), dp(32f)))
        r.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val src = TextView(this).apply { setTextColor(l.sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); maxLines = 2; setLineSpacing(0f, 1.1f) }
        r.addView(src, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
        val tr = TextView(this).apply {
            setTextColor(l.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); maxLines = 6; setLineSpacing(0f, 1.15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        r.addView(tr, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })

        val nr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
        val nt = TextView(this).apply { setTextColor(l.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); maxLines = 2 }
        nr.addView(nt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val ng = chip(I18n.s(R.string.b405_lt_go), l, primary = true) {}
        ng.visibility = View.GONE
        nr.addView(ng)
        r.addView(nr, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pb = chip(I18n.s(R.string.b405_lt_pause), l) { setPaused(!paused) }
        val db = chip(dirLabel(), l) { cycleDirection() }
        val sb = chip(I18n.s(R.string.b405_lt_src_mic), l) { toggleSource() }
        val cb = chip(I18n.s(R.string.b405_lt_close), l, primary = true) { closeAll() }
        for ((i, v) in listOf(pb, db, sb, cb).withIndex()) row.addView(v, LinearLayout.LayoutParams(0, dp(34f), 1f).apply { if (i > 0) marginStart = dp(6f) })
        r.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) })

        val params = WindowManager.LayoutParams(
            w, ViewGroup.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; this.x = (dm.widthPixels - w) / 2; y = dp(72f) }

        // 拖动顶栏移动窗口；轻点顶栏（收起时）展开
        var downX = 0f; var downY = 0f; var sx = 0; var sy = 0; var moved = false
        head.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; sx = params.x; sy = params.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && abs(dx) + abs(dy) > dp(6f)) moved = true
                    if (moved) {
                        params.x = (sx + dx.toInt()).coerceIn(-w / 2, dm.widthPixels - w / 2)
                        params.y = (sy + dy.toInt()).coerceIn(0, dm.heightPixels - dp(48f))
                        runCatching { wm.updateViewLayout(r, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved && collapsed) setCollapsed(false); true }
                else -> false
            }
        }
        if (runCatching { wm.addView(r, params) }.onFailure { Log.w(TAG, "addView failed: ${it.message}") }.isFailure) return false
        root = r; lp = params; dot = d; title = t; status = st; bar = b; srcView = src; trView = tr
        noticeRow = nr; noticeText = nt; noticeGo = ng; buttons = row; pauseBtn = pb; dirBtn = db; srcBtn = sb; foldBtn = fold
        closeX = x
        r.alpha = 0f; r.translationY = -dp(12f).toFloat()
        r.animate().alpha(1f).translationY(0f).setDuration(220).start()
        render()
        return true
    }

    private var closeX: TextView? = null

    private fun chip(label: String, l: Look, primary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        val fill = if (primary) AccentFill.onWhite(l.accent.toLong() and 0xFFFFFFFFL).toInt() else l.chip
        setTextColor(if (primary) android.graphics.Color.WHITE else l.text)
        background = GradientDrawable().apply { cornerRadius = dp(17f).toFloat(); setColor(fill) }
        setPadding(dp(10f), 0, dp(10f), 0)
        setOnClickListener { onClick() }
    }

    private fun setCollapsed(c: Boolean) {
        collapsed = c
        val full = if (c) View.GONE else View.VISIBLE
        srcView?.visibility = full; trView?.visibility = full; buttons?.visibility = full
        title?.visibility = full; status?.visibility = full
        if (c) noticeRow?.visibility = View.GONE else if (!noticeText?.text.isNullOrEmpty()) noticeRow?.visibility = View.VISIBLE
        bar?.visibility = if (c) View.VISIBLE else View.GONE
        closeX?.visibility = if (c) View.VISIBLE else View.GONE
        foldBtn?.text = if (c) "＋" else "—"
        foldBtn?.contentDescription = I18n.s(if (c) R.string.b405_lt_expand else R.string.b405_lt_collapse)
        root?.let { v -> lp?.let { runCatching { wm.updateViewLayout(v, it) } } }
        render()
    }

    private fun setStatus(res: Int) { statusRes = res; status?.text = I18n.s(res) }

    private fun notice(res: Int, go: (() -> Unit)? = null) = notice(I18n.s(res), go)

    private fun notice(text: String, go: (() -> Unit)? = null) {
        main.post {
            noticeText?.text = text
            noticeGo?.visibility = if (go != null) View.VISIBLE else View.GONE
            noticeGo?.setOnClickListener { go?.invoke() }
            if (!collapsed) noticeRow?.visibility = View.VISIBLE
        }
    }

    private fun clearNotice() { noticeText?.text = ""; noticeRow?.visibility = View.GONE }

    private val renderQueued = AtomicBoolean(false)

    /** 刷新字幕（任何线程都能调，合并到主线程一次）。 */
    private fun render() {
        if (!renderQueued.compareAndSet(false, true)) return
        main.post {
            renderQueued.set(false)
            val src = srcView ?: return@post
            val width = (lp?.width ?: 0) - dp(24f)
            src.text = LiveTranslate.tail(board.sourceText(), LiveTranslate.unitsFor(width, src.textSize, 2))
            trView?.text = board.translationText(3)
            bar?.text = board.lastTranslation().ifEmpty { LiveTranslate.tail(board.sourceText(), LiveTranslate.unitsFor(width, src.textSize, 1)) }
            val active = ready && !paused
            dot?.alpha = if (active) (0.45f + level * 6f).coerceAtMost(1f) else 0.35f
            ((dot?.background) as? GradientDrawable)?.setColor(if (active) look().accent else look().sub)
        }
    }

    // ---------------------------------------------------------------- foreground

    /** 进入 / 更新前台：麦克风类型；[withProjection] 时加 mediaProjection。失败返回 false。 */
    private fun foreground(withProjection: Boolean): Boolean = try {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.s(R.string.b405_lt), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 2, Intent(this, LiveTranslateService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_iris)
            .setContentTitle(I18n.s(R.string.b405_lt))
            .setContentText(I18n.s(R.string.b405_lt_notif))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, I18n.s(R.string.b405_lt_close), stop).build())
            .setOngoing(true)
            .build()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (withProjection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        startForeground(NOTIF_ID, n, type)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "startForeground failed (projection=$withProjection)", t)
        false
    }

    companion object {
        private const val TAG = "IrisLiveTranslate"
        private const val CHANNEL = "live_translate"
        private const val NOTIF_ID = 3002
        private const val ACTION_STOP = "iris.live.stop"
        private const val ACTION_PROJECTION = "iris.live.projection"
        private const val ACTION_DENIED = "iris.live.projection_denied"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        /** 识别刷新间隔（和语音输入一样）。 */
        private const val PARTIAL_MS = 700L
        /** 最多积压 20 s 没识别的音频（512 样本一帧）。 */
        private const val MAX_BACKLOG = 20 * 16_000 / 512

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        /** 由 [LiveTranslateActivity] 在权限齐了之后调用（App 在前台，Android 14 才允许带麦克风类型的前台服务）。 */
        fun start(ctx: Context) {
            runCatching { ctx.startForegroundService(Intent(ctx, LiveTranslateService::class.java)) }
                .onFailure { Log.w(TAG, "start failed", it) }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, LiveTranslateService::class.java)) }

        fun sendProjection(ctx: Context, code: Int, data: Intent) {
            if (!running.value) return
            runCatching { ctx.startService(Intent(ctx, LiveTranslateService::class.java).setAction(ACTION_PROJECTION).putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)) }
        }

        fun sendProjectionDenied(ctx: Context) {
            if (!running.value) return
            runCatching { ctx.startService(Intent(ctx, LiveTranslateService::class.java).setAction(ACTION_DENIED)) }
        }
    }
}
