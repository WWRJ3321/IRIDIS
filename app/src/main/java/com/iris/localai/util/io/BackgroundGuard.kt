package com.iris.localai.util.io

import com.iris.localai.util.*
import com.iris.localai.util.diagnostics.*
import com.iris.localai.util.streaming.*
import com.iris.localai.util.thinking.*
import com.iris.localai.I18n
import com.iris.localai.R
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * background generation needs the system to leave IRIS alone. The foreground service +
 * wake lock (GenerationService) is not enough on HyperOS / MIUI with 省电策略 = 智能限制: the app is
 * frozen anyway and the reply only continues when it is reopened.
 */
object BackgroundGuard {
    /** A reply counts as paused in the background when it produced (almost) nothing for this long. */
    const val STALL_MS = 20_000L
    const val STALL_MAX_PIECES = 2L

    val STALL_NOTICE: String get() = I18n.s(R.string.b710_stall)

    fun isExempt(context: Context): Boolean =
        runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)


    /** The system dialog「允许 IRIS 始终在后台运行？」. */
    fun requestIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))

    /** App info page (HyperOS: 省电策略 / 自启动 live there). */
    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens the best page: the system request when not yet exempt, else the app info page. */
    fun open(context: Context) {
        val first = if (!isExempt(context)) requestIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else appDetailsIntent(context)
        runCatching { context.startActivity(first) }.onFailure { runCatching { context.startActivity(appDetailsIntent(context)) } }
    }

    /** Pure: was the reply stalled while the app was away? (unit-tested) */
    /** 4.0.0 Beta4 第3包：设置 › 性能与资源「后台运行」那一行只在开了后台生成且还没被允许时显示（单测）。 */
    fun showExemptRow(backgroundGeneration: Boolean, exempt: Boolean): Boolean = backgroundGeneration && !exempt

    fun stalled(awayMs: Long, piecesWhileAway: Long, stillRunning: Boolean): Boolean =
        stillRunning && awayMs >= STALL_MS && piecesWhileAway <= STALL_MAX_PIECES
}
