package com.iris.localai.projection

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.iris.localai.IrisApp
import com.iris.localai.floating.FloatingLogic
import com.iris.localai.floating.FloatingService

/**
 * 3.6.8 投影翻译：代理系统应用共享授权弹窗，拿到结果后启动
 * [ProjectionCaptureService]，然后立即 finish()。
 * 授权成功后自动在悬浮球菜单启用「投影翻译」。
 */
class ProjectionAuthActivity : ComponentActivity() {
    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val app = application as IrisApp
            val st = app.container.settings.current
            val menuOn = FloatingLogic.Mode.PROJECTION.name in st.floatItems
            val serviceOn = ProjectionCaptureService.isAuthorized()
            val ballOn = FloatingService.running.value
            // 授权成功：开着就不管，关着就一起打开
            if (!menuOn) {
                app.container.settings.update { s ->
                    s.copy(floatItems = s.floatItems + FloatingLogic.Mode.PROJECTION.name)
                }
            }
            if (!serviceOn) {
                val svc = Intent(this, ProjectionCaptureService::class.java).apply {
                    putExtra("resultCode", result.resultCode)
                    putExtra("resultData", result.data)
                }
                ContextCompat.startForegroundService(this, svc)
            }
            if (!ballOn) {
                FloatingService.start(applicationContext)
            }
            if (st.projectionPreloadTts) {
                ProjectionSpeak.prepare(applicationContext)
            }
        }
        // 授权失败/拒绝：不做任何联动，保持现状
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        // API 34+ 可让用户在系统弹窗里选全屏或单个应用；低版本只能全屏
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            mgr.createScreenCaptureIntent(
                android.media.projection.MediaProjectionConfig.createConfigForUserChoice()
            )
        } else {
            mgr.createScreenCaptureIntent()
        }
        projectionLauncher.launch(intent)
    }
}
