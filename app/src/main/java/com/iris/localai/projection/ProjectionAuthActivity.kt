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
            val svc = Intent(this, ProjectionCaptureService::class.java).apply {
                putExtra("resultCode", result.resultCode)
                putExtra("resultData", result.data)
            }
            ContextCompat.startForegroundService(this, svc)
            // 授权成功：自动把 PROJECTION 加入悬浮球菜单
            (application as IrisApp).container.settings.update { st ->
                if (FloatingLogic.Mode.PROJECTION.name in st.floatItems) st
                else st.copy(floatItems = st.floatItems + FloatingLogic.Mode.PROJECTION.name)
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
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
