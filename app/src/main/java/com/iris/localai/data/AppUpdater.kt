package com.iris.localai.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.util.io.HttpDownload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 3.7.0 App 内更新：下载本机变体的安装包 → 校验（SHA256SUMS / GitHub digest + 签名证书）→ 交给系统安装器。
 *
 * - 下载用 [HttpDownload.fetchOnce]（`<文件>.part` 断点续传，大小不对不改名）；取消 = 停下，`.part` 留着，下次接着下。
 * - 设了镜像（AppSettings.updateMirror）先走镜像，不通回 GitHub；默认空 = 只用 GitHub。镜像来的包照样校验，签名不对就删。
 * - 签名证书必须 == [UpdateCheck.CERT_SHA256]，包名必须是本 App，版本号必须比现在新；任何一条不符都删掉文件，不安装。
 * - 只下载、校验安装包，不执行任何下载来的代码（没有热修复）。
 * 纯判断都在 [UpdateCheck]（单测）；这里是联网、文件、通知、安装器。
 */
object AppUpdater {
    private const val TAG = "IrisUpdate"
    const val CHANNEL = "app_update"
    private const val ID = 2301
    const val ACTION_CANCEL = "com.iris.localai.UPDATE_CANCEL"
    const val DIR = "updates"

    enum class Fail { NO_ASSET, NETWORK, BAD_SHA, BAD_SIGN, BAD_PACKAGE }

    sealed interface State {
        data object Idle : State
        data class Downloading(val version: String, val done: Long, val total: Long) : State
        data class Verifying(val version: String) : State
        data class Ready(val version: String, val file: File) : State
        /** 取消了：`.part` 还在，可以继续。 */
        data class Paused(val version: String, val done: Long, val total: Long) : State
        data class Failed(val version: String, val fail: Fail, val detail: String = "") : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var job: Job? = null

    fun dir(ctx: Context): File = File(ctx.filesDir, DIR).apply { mkdirs() }

    /** 本机装的是兼容版（带老芯片 GGUF 库）。安装包解压了原生库（useLegacyPackaging），看文件在不在。 */
    fun installedCompat(ctx: Context): Boolean =
        runCatching { File(ctx.applicationInfo.nativeLibraryDir, "libiris_llama_compat.so").exists() }.getOrDefault(false)

    val busy: Boolean get() = job?.isActive == true

    /** 开始（或继续）下载 [rel]。已经在下就什么也不做。 */
    fun start(context: Context, rel: UpdateCheck.Release, mirror: String) {
        if (busy) return
        val ctx = context.applicationContext
        val asset = UpdateCheck.pickAsset(rel.assets, installedCompat(ctx))
        if (asset == null) { _state.value = State.Failed(rel.version, Fail.NO_ASSET); return }
        job = scope.launch {
            val target = File(dir(ctx), asset.name)
            try {
                // 只留这一个安装包（和它的 .part），旧版本下载的都清掉
                dir(ctx).listFiles()?.forEach { f -> if (f.name != target.name && f.name != HttpDownload.partFile(target).name) f.delete() }
                val part = HttpDownload.partFile(target)
                _state.value = State.Downloading(rel.version, if (part.exists()) part.length() else 0L, asset.size)
                notifyProgress(ctx, rel.version, 0L, asset.size)
                val sums = UpdateCheck.sumsAsset(rel.assets)?.let { s -> fetchSums(s.url, mirror) }.orEmpty()
                val sha = UpdateCheck.expectedSha(asset, sums)
                if (!(target.exists() && target.length() == asset.size)) {
                    target.delete()
                    var last: Throwable? = null
                    var ok = false
                    for (url in UpdateCheck.downloadUrls(mirror, asset.url)) {
                        try {
                            HttpDownload.fetchOnce(url, target, asset.size, sha) { done ->
                                _state.value = State.Downloading(rel.version, done, asset.size)
                                notifyProgress(ctx, rel.version, done, asset.size)
                            }
                            ok = true; break
                        } catch (e: HttpDownload.ChecksumMismatch) {
                            throw e
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            Log.w(TAG, "download via ${URL(url).host} failed", e); last = e
                        }
                    }
                    if (!ok) throw last ?: IOException("download failed")
                }
                _state.value = State.Verifying(rel.version)
                // 已下好的整包（比如上次下完没装）也再核一次 sha
                if (sha != null && !HttpDownload.sha256Of(target).equals(sha, true)) { target.delete(); fail(ctx, rel.version, Fail.BAD_SHA); return@launch }
                val bad = checkApk(ctx, target)
                if (bad != null) { target.delete(); fail(ctx, rel.version, bad); return@launch }
                _state.value = State.Ready(rel.version, target)
                notifyReady(ctx, rel.version, target)
            } catch (e: CancellationException) {
                val part = HttpDownload.partFile(target)
                _state.value = State.Paused(rel.version, if (part.exists()) part.length() else 0L, asset.size)
                cancelNotification(ctx)
                throw e
            } catch (e: HttpDownload.ChecksumMismatch) {
                target.delete(); HttpDownload.partFile(target).delete()
                fail(ctx, rel.version, Fail.BAD_SHA)
            } catch (e: Throwable) {
                Log.w(TAG, "update download", e)
                fail(ctx, rel.version, Fail.NETWORK, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** 停下（`.part` 留着，下次「继续下载」接着下）。 */
    fun cancel() { job?.cancel() }

    /** 已经停下 / 失败 / 装好后把状态清回空闲（弹窗关掉时）。下载中不动。 */
    fun reset() { if (!busy && _state.value !is State.Ready) _state.value = State.Idle }

    private fun fail(ctx: Context, version: String, f: Fail, detail: String = "") {
        _state.value = State.Failed(version, f, detail)
        cancelNotification(ctx)
        runCatching {
            nm(ctx).notify(ID, NotificationCompat.Builder(ctx, channel(ctx))
                .setSmallIcon(R.drawable.ic_stat_iris)
                .setContentTitle(I18n.s(R.string.b370_upd_notif_fail))
                .setContentText(failText(f, detail))
                .setAutoCancel(true).build())
        }
    }

    fun failText(f: Fail, detail: String): String = when (f) {
        Fail.NO_ASSET -> I18n.s(R.string.b370_upd_no_asset)
        Fail.NETWORK -> I18n.s(R.string.b370_upd_failed, detail.take(120))
        Fail.BAD_SHA -> I18n.s(R.string.b370_upd_bad_sha)
        Fail.BAD_SIGN -> I18n.s(R.string.b370_upd_bad_sign)
        Fail.BAD_PACKAGE -> I18n.s(R.string.b370_upd_bad_pkg)
    }

    /** SHA256SUMS 很小：8 秒超时，最多 64 KB；拉不到就当没有（签名证书照样把关）。 */
    private fun fetchSums(url: String, mirror: String): Map<String, String>? {
        for (u in UpdateCheck.downloadUrls(mirror, url)) {
            val text = runCatching { httpText(u, 64 * 1024) }.getOrNull() ?: continue
            val m = UpdateCheck.parseSums(text)
            if (m.isNotEmpty()) return m
        }
        return null
    }

    /** 小文本 GET（跟随跳转，8 秒超时，限长）；非 200 抛错。 */
    fun httpText(url: String, max: Int): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = UpdateCheck.TIMEOUT_MS; readTimeout = UpdateCheck.TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "IRIDIS-Update")
        }
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.use { s ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = s.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) throw IOException("too large")
                }
                return out.toByteArray().decodeToString()
            }
        } finally { c.disconnect() }
    }

    /** 安装包能不能装：包名是本 App、版本更新、签名证书全是 IRIDIS 正式证书。能装返回 null，否则返回原因。 */
    @Suppress("DEPRECATION")
    private fun checkApk(ctx: Context, apk: File): Fail? {
        val pm = ctx.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 33) pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            else pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return Fail.BAD_PACKAGE
        if (info.packageName != ctx.packageName) return Fail.BAD_PACKAGE
        val current = runCatching { pm.getPackageInfo(ctx.packageName, 0).longVersionCode }.getOrDefault(0L)
        if (info.longVersionCode <= current) return Fail.BAD_PACKAGE
        val si = info.signingInfo ?: return Fail.BAD_SIGN
        val certs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        val prints = certs.orEmpty().map { sig -> MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }
        // 证书轮换时 history 里最后一张是现在的签名；全部都必须是 IRIDIS 正式证书（不认任何别的证书）
        return if (UpdateCheck.certOk(prints)) null else Fail.BAD_SIGN
    }

    /** 系统设置里是否允许了 IRIDIS「安装未知应用」。 */
    fun canInstall(ctx: Context): Boolean = runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** 打开系统「安装未知应用」设置页（本 App 那一项）。 */
    fun openInstallSettings(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    private fun installIntent(ctx: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 调系统安装器（同签名覆盖安装，数据不丢）。失败返回 false。 */
    fun install(ctx: Context, apk: File): Boolean = runCatching { ctx.startActivity(installIntent(ctx, apk)); true }.getOrDefault(false)

    // ---------------- 通知 ----------------

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    private fun channel(ctx: Context): String {
        runCatching { nm(ctx).createNotificationChannel(NotificationChannel(CHANNEL, I18n.s(R.string.b370_upd_channel), NotificationManager.IMPORTANCE_LOW)) }
        return CHANNEL
    }

    private var lastNotify = 0L

    private fun notifyProgress(ctx: Context, version: String, done: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (done in 1 until total && now - lastNotify < 800) return
        lastNotify = now
        runCatching {
            val cancel = PendingIntent.getBroadcast(
                ctx, 23, Intent(ctx, UpdateCancelReceiver::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
            nm(ctx).notify(ID, NotificationCompat.Builder(ctx, channel(ctx))
                .setSmallIcon(R.drawable.ic_stat_iris)
                .setContentTitle(I18n.s(R.string.b370_upd_notif_title, version))
                .setContentText("${Format.bytes(done)} / ${Format.bytes(total)}")
                .setProgress(100, pct, total <= 0)
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(0, I18n.s(R.string.b370_upd_cancel), cancel)
                .build())
        }
    }

    private fun notifyReady(ctx: Context, version: String, apk: File) {
        runCatching {
            val pi = PendingIntent.getActivity(ctx, 24, installIntent(ctx, apk), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm(ctx).notify(ID, NotificationCompat.Builder(ctx, channel(ctx))
                .setSmallIcon(R.drawable.ic_stat_iris)
                .setContentTitle(I18n.s(R.string.b370_upd_notif_done, version))
                .setAutoCancel(true).setContentIntent(pi)
                .build())
        }
    }

    private fun cancelNotification(ctx: Context) { runCatching { nm(ctx).cancel(ID) } }
}

/** 通知上的「取消下载」。 */
class UpdateCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AppUpdater.ACTION_CANCEL) AppUpdater.cancel()
    }
}
