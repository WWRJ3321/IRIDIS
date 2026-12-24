package com.iris.localai.live

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.floating.FloatingService

/**
 * 4.0.0 Beta4 第 2 包：同声翻译的透明入口——补「显示在其他应用上层」和麦克风权限，
 * 选「手机声音」时弹系统的录屏 / 录音同意框，然后交给 [LiveTranslateService]，自己马上关掉。
 * 工坊和悬浮球菜单都从这里进（悬浮球没有 Activity，申请权限得先打开一个）。
 */
class LiveTranslateActivity : ComponentActivity() {

    private val mic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) proceed() else { toast(R.string.b405_lt_need_mic); finish() }
    }

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) LiveTranslateService.sendProjection(this, r.resultCode, data)
        else LiveTranslateService.sendProjectionDenied(this)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // 旋转等重建：结果回调仍会到
        if (!FloatingService.canDraw(this)) {
            toast(R.string.b405_lt_need_overlay)
            runCatching { startActivity(FloatingService.permissionIntent(this)) }
            finish(); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) mic.launch(Manifest.permission.RECORD_AUDIO)
        else proceed()
    }

    private fun proceed() {
        if (intent?.action == ACTION_PLAYBACK) {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            // Android 14+：只给「整个屏幕」选项（单个 App 的投屏录不到别的 App 的声音）
            val consent = if (Build.VERSION.SDK_INT >= 34) mpm.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
            else mpm.createScreenCaptureIntent()
            if (runCatching { projection.launch(consent) }.isFailure) { LiveTranslateService.sendProjectionDenied(this); finish() }
        } else {
            LiveTranslateService.start(this)
            // 4.0.0 Beta5：等服务真的进了前台再关自己（App 在后台时，Activity 先关掉会让麦克风前台服务失去资格而失败），最多等 2 秒
            lifecycleScope.launch {
                withTimeoutOrNull(2_000) { LiveTranslateService.running.first { it } }
                finish()
            }
        }
    }

    private fun toast(res: Int) = Toast.makeText(applicationContext, I18n.s(res), Toast.LENGTH_SHORT).show()

    companion object {
        const val ACTION_PLAYBACK = "iris.live.playback"

        /** 打开同声翻译（缺权限时先申请）。 */
        fun open(ctx: Context) {
            ctx.startActivity(Intent(ctx, LiveTranslateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }

        /** 切到「手机声音」：弹系统同意框。 */
        fun askPlayback(ctx: Context) {
            ctx.startActivity(Intent(ctx, LiveTranslateActivity::class.java).setAction(ACTION_PLAYBACK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }
}
