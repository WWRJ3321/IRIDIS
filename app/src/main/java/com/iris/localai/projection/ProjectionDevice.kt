package com.iris.localai.projection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.iris.localai.agent.gui.GuiObservation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Random

/**
 * 3.6.8 投影翻译：让投影通道也提供与无障碍通道相同的观察结果（GuiObservation），
 * 上层流程就能共用（tree = null，投影通道没有无障碍树）。
 */
class ProjectionDevice(private val context: Context) {
    suspend fun observe(): GuiObservation {
        val service = ProjectionCaptureService.instance
            ?: throw IllegalStateException("投影通道未授权")
        com.iris.localai.agent.gui.android.GuiOverlay.setHiddenForCapture(true)
        try {
            kotlinx.coroutines.delay(40)
            val bmp = service.capture() ?: return GuiObservation(null, 0, 0, null)
            // 深拷贝一份给 OCR 专用，避免原 bitmap 被 GC/替换导致 "cannot use recycled source"
            val ocrBmp = bmp.copy(Bitmap.Config.ARGB_8888, false)
            val (file, size) = saveBitmapForOcr(context, ocrBmp)
            ocrBmp.recycle()
            return GuiObservation(
                screenshot = file.absolutePath,
                width = size.first,
                height = size.second,
                tree = null,
                foregroundPkg = null,
            )
        } finally {
            com.iris.localai.agent.gui.android.GuiOverlay.setHiddenForCapture(false)
        }
    }
}

/**
 * Bitmap 落盘：最长边缩放至多 1280px、JPEG 质量 85、存入 cacheDir/gui/、只保留最近几张。
 * 返回 Pair<文件, 实际宽高>：OCR 的宽高必须传落盘后图片的尺寸，否则坐标系不一致。
 */
suspend fun saveBitmapForOcr(context: Context, bmp: Bitmap): Pair<File, Pair<Int, Int>> =
    withContext(Dispatchers.IO) {
        val scaled = scaleToMaxSide(bmp, 1280)
        val dir = File(context.cacheDir, "gui").apply { mkdirs() }
        val f = File(dir, "shot-${System.currentTimeMillis()}-${Random().nextInt()}.jpg")
        f.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        dir.listFiles()?.filter { it.name.startsWith("shot-") }?.sortedBy { it.lastModified() }
            ?.dropLast(2)?.forEach { it.delete() }
        if (scaled !== bmp) scaled.recycle()
        f to (scaled.width to scaled.height)
    }

private fun scaleToMaxSide(bmp: Bitmap, maxSide: Int): Bitmap {
    val longest = maxOf(bmp.width, bmp.height)
    if (longest <= maxSide) return bmp
    val r = maxSide.toFloat() / longest
    return Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt().coerceAtLeast(1), (bmp.height * r).toInt().coerceAtLeast(1), true)
}
