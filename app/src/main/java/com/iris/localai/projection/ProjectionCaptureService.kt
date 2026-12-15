package com.iris.localai.projection

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.iris.localai.I18n
import com.iris.localai.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference

/**
 * 3.6.8 投影翻译：持有一次 MediaProjection 授权，提供 [capture] 单帧截屏。
 *
 * 约束（Android 规范）：
 *  1. 先 startForeground（类型 mediaProjection），再 getMediaProjection()。
 *  2. ImageReader + VirtualDisplay 接收帧。
 *  3. Android 14+ 监听 onCapturedContentResize，尺寸变化后重建 ImageReader/VirtualDisplay。
 *  4. 截屏前由调用方隐藏悬浮层；服务层只负责取帧。
 *  5. acquireLatestImage() 取帧后及时 close() Image，并转成软件 ARGB_8888 Bitmap。
 *  6. 服务停止时释放 VirtualDisplay、ImageReader、回调与通知。
 *
 * 关键设计：常驻 listener 缓存最新帧，OCR 直接用缓存帧；
 * 仅首帧还没来时短等（1.5s）回退，静止画面不阻塞。
 *
 * 同进程单例持有，FloatingService 直接读 instance，无需 Binder。
 */
class ProjectionCaptureService : Service() {
    private val tag = "IrisProjection"
    private val handlerThread = HandlerThread("projection-capture").apply { start() }
    private val callbackHandler = Handler(handlerThread.looper)

    private var mediaProjection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var currentW = 0
    private var currentH = 0
    private var screenW = 0
    private var screenH = 0

    // 常驻缓存：最新帧 + 时间戳
    @Volatile private var latestFrame: Bitmap? = null
    @Volatile private var latestFrameAt = 0L

    override fun onCreate() {
        super.onCreate()
        val dm = resources.displayMetrics
        screenW = dm.widthPixels
        screenH = dm.heightPixels
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData = intent?.getParcelableExtra<Intent>("resultData")
        if (resultData == null || resultCode != Activity.RESULT_OK) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            mediaProjection = mgr.getMediaProjection(resultCode, resultData)
        } catch (t: Throwable) {
            Log.w(tag, "getMediaProjection failed", t)
            stopSelf()
            return START_NOT_STICKY
        }
        if (mediaProjection == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        currentW = screenW
        currentH = screenH
        mediaProjection?.registerCallback(projectionCallback, callbackHandler)
        createImageReaderAndVirtualDisplay(currentW, currentH)
        instance = this
        return START_STICKY
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onCapturedContentResize(width: Int, height: Int) {
            // Android 14+：尺寸变化后重建，保证不拉伸
            if (width > 0 && height > 0 && (width != currentW || height != currentH)) {
                createImageReaderAndVirtualDisplay(width, height)
            }
        }
        override fun onStop() { stopSelf() }
    }

    private fun createImageReaderAndVirtualDisplay(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        currentW = w
        currentH = h
        val dm = resources.displayMetrics
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        imageReader = reader
        // 常驻 listener：持续消费帧，只保留最新
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val bitmap = imageToBitmap(image)
                // 不 recycle 旧 Bitmap：OCR 线程可能仍在使用，只替换引用，交给 GC
                latestFrame = bitmap
                latestFrameAt = SystemClock.elapsedRealtime()
            } finally {
                image.close() // 关键：不 close 会耗尽 maxImages
            }
        }, callbackHandler)
        val display = (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "projection", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, null,
        )
    }

    /** 取最新帧：直接返回缓存帧；仅首帧还没来时短等 1.5s 回退 */
    suspend fun capture(): Bitmap? = if (latestFrame != null) {
        latestFrame  // 直接用缓存，屏幕没变就重复识别同一张
    } else {
        // 首帧还没来：短等 1.5s
        val deferred = CompletableDeferred<Bitmap?>()
        val listener = ImageReader.OnImageAvailableListener { r ->
            val img = r.acquireLatestImage() ?: return@OnImageAvailableListener
            try {
                val bmp = imageToBitmap(img)
                // 不 recycle 旧 Bitmap：OCR 线程可能仍在使用，只替换引用，交给 GC
                latestFrame = bmp
                latestFrameAt = SystemClock.elapsedRealtime()
                deferred.complete(bmp)
            } finally {
                img.close()
            }
        }
        imageReader?.setOnImageAvailableListener(listener, callbackHandler)
        val frame = withTimeoutOrNull(1500L) { deferred.await() }
        imageReader?.setOnImageAvailableListener(null, null)
        frame
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap? {
        val plane = image.planes.getOrNull(0) ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val bmpWidth = width + rowPadding / pixelStride
        val bmp = Bitmap.createBitmap(bmpWidth, height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) bmp
        else {
            val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
            if (cropped !== bmp) bmp.recycle()
            cropped
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.getOrNull(0) ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = image.width
        val height = image.height
        val rowPadding = rowStride - pixelStride * width
        val bmpWidth = width + rowPadding / pixelStride
        val bmp = Bitmap.createBitmap(bmpWidth, height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) bmp
        else {
            val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
            if (cropped !== bmp) bmp.recycle()
            cropped
        }
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel("projection", I18n.s(R.string.v36_fl_projection_notif), NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(channel)
        val n = NotificationCompat.Builder(this, "projection")
            .setSmallIcon(R.drawable.ic_iris_mark)
            .setContentTitle(I18n.s(R.string.v36_fl_projection_notif))
            .setContentText(I18n.s(R.string.v36_fl_projection_running))
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, 4101, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
    }

    override fun onDestroy() {
        instance = null
        // 不主动 recycle latestFrame，交给 GC，避免 OCR 正在使用导致崩溃
        latestFrame = null
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        runCatching { handlerThread.quitSafely() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile var instance: ProjectionCaptureService? = null
        fun isAuthorized(): Boolean = instance != null
    }
}