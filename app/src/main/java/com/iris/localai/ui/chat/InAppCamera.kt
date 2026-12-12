package com.iris.localai.ui.chat

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FlipCameraAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.pressScale
import com.iris.localai.ui.feedback.FeedbackEvent
import com.iris.localai.ui.feedback.rememberIrisFeedback
import com.iris.localai.ui.theme.IrisType
import java.io.File

/**
 * 3.6.0（RJ 12-13 计划「自带相机」）：附件抽屉「拍照」先开 App 自己的相机（全屏取景 → 快门 → 预览「重拍 / 用这张」），
 * 不再跳到系统相机；长按「拍照」仍用系统相机。相机打不开（没有相机、被占用、绑定失败）时 [onFallback] 交给系统相机。
 * 照片写到 [file]（cache/camera/），确认后 [onDone]。界面固定黑底白字（取景器惯例，不跟主题）。
 */
@Composable
internal fun InAppCamera(file: File, onDone: (File) -> Unit, onCancel: () -> Unit, onFallback: () -> Unit) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val haptic = rememberIrisFeedback()
    var front by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        val f = ProcessCameraProvider.getInstance(context)
        f.addListener({ provider = runCatching { f.get() }.getOrNull() ?: run { onFallback(); null } }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { provider?.unbindAll() } }
    }
    LaunchedEffect(provider, front, shot) {
        val p = provider ?: return@LaunchedEffect
        if (shot != null) { runCatching { p.unbindAll() }; return@LaunchedEffect }
        val sel = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val ok = runCatching {
            if (!p.hasCamera(sel)) { if (front) { front = false; return@LaunchedEffect } else error("no camera") }
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            p.unbindAll()
            p.bindToLifecycle(owner, sel, preview, capture)
        }.isSuccess
        if (!ok) onFallback()
    }
    fun take() {
        if (busy) return
        busy = true
        haptic.perform(FeedbackEvent.TICK)
        capture.targetRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(r: ImageCapture.OutputFileResults) { busy = false; shot = file }
                override fun onError(e: ImageCaptureException) { busy = false; file.delete(); onFallback() }
            },
        )
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val s = shot
            if (s == null) AndroidView({ previewView }, Modifier.fillMaxSize())
            else ShotPreview(context, s)
            // 顶部：关闭
            Box(Modifier.statusBarsPadding().padding(12.dp)) {
                RoundGlyph(Icons.Outlined.Close, I18n.s(R.string.chat_625fb2)) { onCancel() }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s == null) {
                    Box(Modifier.size(48.dp))
                    // 快门：白圈套白点，按下缩一下
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Box(
                        Modifier.size(76.dp).pressScale(interaction, 0.9f).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                            .clickable(interaction, indication = null, enabled = !busy) { take() }
                            .semantics { contentDescription = I18n.s(R.string.b360_shutter) },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(60.dp).clip(CircleShape).background(if (busy) Color.White.copy(alpha = 0.5f) else Color.White)) }
                    RoundGlyph(Icons.Outlined.FlipCameraAndroid, I18n.s(R.string.b360_flip)) { front = !front }
                } else {
                    PillButton(Icons.Outlined.Refresh, I18n.s(R.string.b360_retake)) { s.delete(); shot = null }
                    PillButton(Icons.Outlined.Check, I18n.s(R.string.b360_use), primary = true) { onDone(s) }
                }
            }
        }
    }
}

@Composable
private fun ShotPreview(context: Context, f: File) {
    val bmp = remember(f) { InAppPhotos.decodeOriented(f, 2048) }
    if (bmp != null) androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

@Composable
private fun RoundGlyph(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun PillButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (primary) Color.Black else Color.White
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text("  $label", style = IrisType.label, color = fg)
    }
}
