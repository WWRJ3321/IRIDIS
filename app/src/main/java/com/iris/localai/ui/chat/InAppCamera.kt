package com.iris.localai.ui.chat

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.outlined.PhotoLibrary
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
 * 3.6.0（RJ 12-13 计划「自带相机」）：附件抽屉「拍照」先开 App 自己的相机（取景 → 快门 → 预览「重拍 / 用这张」），
 * 不再跳到系统相机；长按「拍照」仍用系统相机。相机打不开（没有相机、被占用、绑定失败）时 [onFallback] 交给系统相机。
 * 照片写到 [file]（cache/camera/），确认后 [onDone]。界面固定黑底白字（取景器惯例，不跟主题）。
 *
 * 3.6.2（RJ 12-13 录屏：小米相机那样，丝滑变焦）：3:4 取景 + 九宫格；取景下面一排倍数（[CameraZoom.presets]），
 * 点一下平滑切过去；按住倍数左右拖（或在刻度盘上拖）弹出半圆刻度盘连续变焦，越过档位轻震；双指捏合也能变焦；
 * 点画面对焦（黄色角框）；左上角闪光灯 关 / 自动 / 开。
 */
@Composable
internal fun InAppCamera(file: File, onDone: (File) -> Unit, onCancel: () -> Unit, onFallback: () -> Unit, onGallery: (() -> Unit)? = null) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val haptic = rememberIrisFeedback()
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val accent = com.iris.localai.ui.theme.Iris.colors.accent
    var front by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(ImageCapture.FLASH_MODE_OFF) }
    val ratio = remember {
        androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
            .setAspectRatioStrategy(androidx.camera.core.resolutionselector.AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
    }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setResolutionSelector(ratio).build() }
    // COMPATIBLE（TextureView）：换镜头时能截一张定格画面盖住硬切
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    // 变焦：zoom 是目标倍数（拖动 / 捏合直接改，点档位时动画过去），每次变化交给相机
    var zMin by remember { mutableStateOf(1f) }
    var zMax by remember { mutableStateOf(1f) }
    var zoom by remember { mutableStateOf(1f) } // 显示 / 交给相机的倍数（每帧向 target 平滑靠拢）
    var target by remember { mutableStateOf(1f) } // 手势和档位改的目标倍数
    var freeze by remember { mutableStateOf<android.graphics.Bitmap?>(null) } // 换镜头时的定格画面
    var freezeZoom by remember { mutableStateOf(1f) } // 定格画面拍下时的倍数（叠化时按 zoom/freezeZoom 放大，跟着继续变焦）
    var spare by remember { mutableStateOf<android.graphics.Bitmap?>(null) } // 接近换镜头区间时提前留的画面
    var spareZoom by remember { mutableStateOf(1f) }
    var spareAt by remember { mutableStateOf(0L) }
    var lensId by remember { mutableStateOf<String?>(null) } // 当前真正在出图的物理镜头（相机支持时）
    var animating by remember { mutableStateOf(false) }
    val stab = remember { CameraStab.State() }
    var stabTick by remember { mutableStateOf(0) } // 陀螺仪每来一帧 +1，只让取景那一层重画
    DisposableEffect(shot == null) { // 3.6.4：预览照片时停掉陀螺仪
        if (shot != null) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val g = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)
        var lastNs = 0L
        val l = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val dt = if (lastNs == 0L) 0f else (e.timestamp - lastNs) / 1e6f
                lastNs = e.timestamp
                CameraStab.feed(stab, e.values, dt); stabTick++
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        if (g != null) sm.registerListener(l, g, android.hardware.SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(l) }
    }
    var settled by remember { mutableStateOf(true) } // 当前镜头亮度 / 色温已经稳住（换镜头后的「闪」就是没稳）
    val freezeAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    val anim = remember { androidx.compose.animation.core.Animatable(1f) }
    var dialAt by remember { mutableStateOf(0L) } // 刻度盘最后一次被拖的时刻（0 = 收起）
    var dragging by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var focusAt by remember { mutableStateOf(0L) }

    // 3.6.4（审查 5/6）：关掉之后的拍照失败回调不能再拉系统相机；变焦观察者挂在聊天页上，要自己摘掉
    val disposed = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        val f = ProcessCameraProvider.getInstance(context)
        f.addListener({ if (!disposed[0]) provider = runCatching { f.get() }.getOrNull() ?: run { onFallback(); null } }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed[0] = true
            runCatching { camera?.cameraInfo?.zoomState?.removeObservers(owner) }
            runCatching { provider?.unbindAll() }
        }
    }
    LaunchedEffect(provider, front, shot) {
        val p = provider ?: return@LaunchedEffect
        if (shot != null) { runCatching { camera?.cameraInfo?.zoomState?.removeObservers(owner) }; runCatching { p.unbindAll() }; camera = null; return@LaunchedEffect }
        val sel = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val ok = runCatching {
            if (!p.hasCamera(sel)) { if (front) { front = false; return@LaunchedEffect } else error("no camera") }
            val pb = Preview.Builder().setResolutionSelector(ratio)
            watchPhysicalLens(pb) { id, ok -> lensId = id; settled = ok }
            stabilize(pb, p.getCameraInfo(sel))
            val preview = pb.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            camera?.cameraInfo?.zoomState?.removeObservers(owner)
            p.unbindAll()
            val cam = p.bindToLifecycle(owner, sel, preview, capture)
            camera = cam
            val zs = cam.cameraInfo.zoomState.value
            zMin = zs?.minZoomRatio ?: 1f; zMax = zs?.maxZoomRatio ?: 1f
            // 刚绑定时范围可能还是 1~1，相机真正打开后再更新一次
            cam.cameraInfo.zoomState.observe(owner) { st -> if (st != null) { zMin = st.minZoomRatio; zMax = st.maxZoomRatio } }
            zoom = 1f.coerceIn(zMin, zMax); target = zoom; lensId = null
        }.isSuccess
        if (!ok) onFallback()
    }
    fun startCrossfade(b: android.graphics.Bitmap?, at: Float) {
        if (b == null || freeze != null) return
        freeze = b; freezeZoom = at
        scope.launch {
            freezeAlpha.snapTo(1f); kotlinx.coroutines.delay(60)
            // 3.6.2 第三次（RJ「降掉突切和闪」）：等新镜头亮度、色温稳了再淡出，最多等 450 ms
            if (lensId != null) kotlinx.coroutines.withTimeoutOrNull(450) { while (!settled) kotlinx.coroutines.delay(16) }
            freezeAlpha.animateTo(0f, androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); freeze = null
        }
    }
    // 每帧：zoom 向 target 平滑靠拢，变了才交给相机（不再把手势的跳变直接丢给相机）
    // 3.6.2 第三次：点档位的曲线动画直接走（不再叠一层跟随延迟）；拖动跟随更紧（40 ms）
    LaunchedEffect(shot == null) {
        var last = 0L
        var sent = 0f
        var sentNs = 0L
        while (shot == null) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 16f else (now - last) / 1e6f
                last = now
                val nz = if (animating) target else CameraZoom.follow(zoom, target, dt, if (dragging) 40f else 70f)
                if (nz != zoom) {
                    // 接近换镜头区间：每 150 ms 留一张备用画面
                    if (CameraZoom.nearSwitch(zoom, zMin) && freeze == null && System.currentTimeMillis() - spareAt > 600) {
                        spare = smallShot(previewView); spareZoom = zoom; spareAt = System.currentTimeMillis()
                    }
                    // 相机不告诉我们换没换镜头时，跨过 1× 就盖一层
                    if (lensId == null && CameraZoom.lensSwitch(zoom, nz, zMin)) startCrossfade(spare ?: smallShot(previewView), zoom)
                    zoom = nz
                }
                val cam = camera
                // 3.6.2 第四包（RJ 录屏「卡」）：交给相机限到约 30 次/秒（停下那一帧一定发），不再每帧塞一个请求
                if (cam != null && kotlin.math.abs(zoom - sent) > 1e-4f && (now - sentNs > 30_000_000L || zoom == target)) {
                    sent = zoom; sentNs = now; runCatching { cam.cameraControl.setZoomRatio(zoom) }
                }
            }
        }
    }
    // 真换了物理镜头（主摄 ↔ 超广角）：用换之前留的画面叠化过去（交叉渐变 + 少量模糊，像 iPhone）
    var prevLens by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lensId) {
        val id = lensId ?: return@LaunchedEffect
        val was = prevLens; prevLens = id
        if (was != null && was != id && freeze == null) startCrossfade(spare, spareZoom)
    }
    // 刻度盘：松手 1.2 s 后收起
    LaunchedEffect(dialAt, dragging) {
        if (dialAt == 0L || dragging) return@LaunchedEffect
        kotlinx.coroutines.delay(1200); dialAt = 0L
    }
    LaunchedEffect(focusAt) { if (focusAt != 0L) { kotlinx.coroutines.delay(1300); focus = null } }
    capture.flashMode = flash
    val presets = remember(zMin, zMax) { CameraZoom.presets(zMin, zMax) }
    fun setZoom(z: Float) {
        val nz = CameraZoom.clamp(z, zMin, zMax)
        if (CameraZoom.crossed(target, nz, presets) != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        target = nz
    }
    fun animateTo(to: Float) {
        val from = zoom
        val dest = CameraZoom.clamp(to, zMin, zMax)
        scope.launch {
            animating = true
            anim.snapTo(0f)
            // iOS 那种先快后稳的曲线，按对数插值
            anim.animateTo(1f, androidx.compose.animation.core.tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f))) {
                target = CameraZoom.logLerp(from, dest, value)
            }
            target = dest; animating = false
        }
        haptic.perform(FeedbackEvent.TOGGLE)
    }
    fun shoot() {
        capture.targetRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                    if (front) { busy = false; shot = file; return }
                    // 3.6.4：后置取景放大了一圈防抖余量，照片同样居中裁掉，所见即所得
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CameraStab.cropOverscan(file) }
                        busy = false; if (!disposed[0]) shot = file
                    }
                }
                override fun onError(e: ImageCaptureException) {
                    busy = false; file.delete()
                    if (!disposed[0] && e.imageCaptureError != ImageCapture.ERROR_CAMERA_CLOSED) onFallback()
                }
            },
        )
    }
    fun take() {
        if (busy) return
        busy = true
        haptic.perform(FeedbackEvent.TICK)
        scope.launch {
            // 稳拍：等手稳住再按下（最多 0.4 s）
            kotlinx.coroutines.withTimeoutOrNull(CameraStab.STEADY_WAIT_MS) { while (!CameraStab.steady(stab.rate)) kotlinx.coroutines.delay(10) }
            if (!disposed[0]) shoot()
        }
    }
    val dialShown = dialAt != 0L || dragging
    val dialAlpha by androidx.compose.animation.core.animateFloatAsState(if (dialShown) 1f else 0f, androidx.compose.animation.core.tween(180), label = "dial")
    // 档位行 + 刻度盘上的横向拖动
    val dragZoom = Modifier.pointerInput(zMin, zMax) {
        detectHorizontalDragGestures(
            onDragStart = { dragging = true; dialAt = System.currentTimeMillis(); scope.launch { anim.stop(); animating = false } },
            onDragEnd = { dragging = false; dialAt = System.currentTimeMillis() },
            onDragCancel = { dragging = false; dialAt = System.currentTimeMillis() },
        ) { ch, dx -> ch.consume(); setZoom(CameraZoom.dragTo(target, dx, view.width.toFloat().coerceAtLeast(size.width.toFloat()), zMin, zMax)) }
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // 3.6.2 第二包（RJ 录屏「位置不对、上面有空隙」）：Dialog 窗口默认不铺满，状态栏一条灰、快门压在导航条下。
        // 窗口拉满全屏、系统栏透明，再自己按 insets 留边。
        val dv = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            // 3.6.2 第三次（RJ 截图：顶上还是一条白）：Dialog 里的 LocalView 自己就是 DialogWindowProvider，之前取 parent 取空了，设置全没生效
            ((dv as? androidx.compose.ui.window.DialogWindowProvider) ?: (dv.parent as? androidx.compose.ui.window.DialogWindowProvider))?.window?.let { w ->
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                // 3.6.2 第四包（RJ 截图：顶上还是白的）：Dialog 是「浮动窗口」，系统默认把它摆在状态栏下面；
                // 让它不避让任何系统栏、可以画到屏幕外沿
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                w.setGravity(android.view.Gravity.TOP)
                if (android.os.Build.VERSION.SDK_INT >= 30) w.attributes = w.attributes.apply { fitInsetsTypes = 0; fitInsetsSides = 0 }
                w.decorView.setBackgroundColor(android.graphics.Color.BLACK)
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                w.setDimAmount(0f)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                @Suppress("DEPRECATION") run { w.statusBarColor = android.graphics.Color.TRANSPARENT; w.navigationBarColor = android.graphics.Color.TRANSPARENT }
                w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
            }
        }
        // 3.6.4（审查）：预览照片时按返回 = 重拍（和系统相机一样），不再直接关相机丢照片
        androidx.activity.compose.BackHandler(enabled = shot != null) { shot?.delete(); shot = null }
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color.Black)) {
            val s = shot
            // 顶部：关闭 · 闪光灯
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlatGlyph(Icons.Outlined.Close, I18n.s(R.string.chat_625fb2)) { onCancel() }
                if (s == null && !front) {
                    val (icon, label) = when (flash) {
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Outlined.FlashAuto to I18n.s(R.string.b362_flash_auto)
                        ImageCapture.FLASH_MODE_ON -> Icons.Outlined.FlashOn to I18n.s(R.string.b362_flash_on)
                        else -> Icons.Outlined.FlashOff to I18n.s(R.string.b362_flash_off)
                    }
                    FlatGlyph(icon, label, tint = if (flash == ImageCapture.FLASH_MODE_OFF) Color.White else accent) {
                        flash = when (flash) { ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO; ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON; else -> ImageCapture.FLASH_MODE_OFF }
                        haptic.perform(FeedbackEvent.TOGGLE)
                    }
                }
            }
            // 取景 3:4
            // 3.6.4（审查）：横屏 / 折叠屏内屏时 3:4 满宽会把快门挤没——按「宽」和「剩余高度」取小的，快门区至少留 160dp
            val conf = androidx.compose.ui.platform.LocalConfiguration.current
            val vfW = minOf(conf.screenWidthDp.toFloat(), (conf.screenHeightDp - 52 - 160).coerceAtLeast(160) * 0.75f).dp
            Box(Modifier.align(Alignment.CenterHorizontally).size(vfW, vfW * 4f / 3f).clip(androidx.compose.ui.graphics.RectangleShape)) {
                if (s == null) {
                    AndroidView({ previewView }, Modifier.fillMaxSize().graphicsLayer {
                        stabTick // 读一下：陀螺仪更新时只重画这一层
                        // 3.6.4：横屏时陀螺仪轴跟着转了，补偿会反向——只在竖屏补偿
                        if (!front) {
                            scaleX = CameraStab.OVERSCAN; scaleY = CameraStab.OVERSCAN
                            if (view.display?.rotation.let { it == null || it == android.view.Surface.ROTATION_0 }) {
                                val (dx, dy, rot) = CameraStab.offset(stab, size.width, size.height, zoom)
                                translationX = dx; translationY = dy; rotationZ = rot
                            }
                        }
                    })
                    Box(
                        Modifier.fillMaxSize()
                            .pointerInput(zMin, zMax) {
                                detectTransformGestures { _, _, z, _ ->
                                    if (z != 1f) { setZoom(target * z); dialAt = System.currentTimeMillis() }
                                }
                            }
                            .pointerInput(camera) {
                                detectTapGestures { pt ->
                                    val cam = camera ?: return@detectTapGestures
                                    val mp = previewView.meteringPointFactory.createPoint(pt.x, pt.y)
                                    runCatching { cam.cameraControl.startFocusAndMetering(androidx.camera.core.FocusMeteringAction.Builder(mp).build()) }
                                    focus = pt; focusAt = System.currentTimeMillis()
                                    haptic.perform(FeedbackEvent.TICK)
                                }
                            }
                            .drawBehind { drawGrid() },
                    )
                    // 换镜头那一下：定格画面模糊后渐隐，盖住硬切
                    freeze?.let { b ->
                        androidx.compose.foundation.Image(
                            b.asImageBitmap(), null,
                            Modifier.fillMaxSize().graphicsLayer {
                                alpha = freezeAlpha.value
                                val k = (zoom / freezeZoom).coerceIn(0.5f, 2f); scaleX = k; scaleY = k
                            }.blur((4f + 10f * (1f - freezeAlpha.value)).dp),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    focus?.let { FocusBox(it) }
                    if (dialAlpha > 0f) {
                        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 52.dp).fillMaxWidth().fillMaxHeight(0.3f).graphicsLayer { alpha = dialAlpha }.then(dragZoom)) {
                            ZoomDial({ zoom }, zMin, zMax, accent, Modifier.fillMaxSize())
                        }
                    }
                } else ShotPreview(context, s)
            // 倍数档位：叠在取景下沿（小米那样），不再单独占一行
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                if (s == null && presets.size > 1) {
                    ZoomPresetRow({ zoom }, presets, accent, dragZoom) { animateTo(it) }
                }
            }
            }
            // 快门区：取景下面剩下的空间里居中，避开导航条
            Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s == null) {
                    // 3.6.4：左下缩略图（RJ 12-13 录屏）：手机里最新一张照片，点开自带相册
                    if (onGallery != null) LatestThumb(context, shot, onGallery) else Box(Modifier.size(48.dp))
                    // 快门：白圈套白点，按下缩一下
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Box(
                        Modifier.size(76.dp).pressScale(interaction, 0.9f).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                            .clickable(interaction, indication = null, enabled = !busy) { take() }
                            .semantics { contentDescription = I18n.s(R.string.b360_shutter) },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(62.dp).clip(CircleShape).background(if (busy) Color.White.copy(alpha = 0.5f) else Color.White)) }
                    var turns by remember { mutableStateOf(0f) }
                    val rot by androidx.compose.animation.core.animateFloatAsState(turns, androidx.compose.animation.core.tween(380), label = "flip")
                    Box(Modifier.graphicsLayer { rotationZ = rot }) {
                        RoundGlyph(Icons.Outlined.FlipCameraAndroid, I18n.s(R.string.b360_flip)) { front = !front; turns += 180f }
                    }
                } else {
                    PillButton(Icons.Outlined.Refresh, I18n.s(R.string.b360_retake)) { s.delete(); shot = null }
                    PillButton(Icons.Outlined.Check, I18n.s(R.string.b360_use), primary = true) { onDone(s) }
                }
            }
            }
        }
    }
}

/** 九宫格细线。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGrid() {
    val c = Color.White.copy(alpha = 0.22f)
    for (k in 1..2) {
        val x = size.width * k / 3f; val y = size.height * k / 3f
        drawLine(c, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), strokeWidth = 1f)
        drawLine(c, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1f)
    }
}

/** 对焦框：黄色四角，出现时从大缩到正常。 */
@Composable
private fun FocusBox(at: androidx.compose.ui.geometry.Offset) {
    val sc = remember(at) { androidx.compose.animation.core.Animatable(1.4f) }
    LaunchedEffect(at) { sc.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f)) }
    val yellow = Color(0xFFFFC53D)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val half = 36.dp.toPx() * sc.value
        val arm = 12.dp.toPx() * sc.value
        val w = 1.5.dp.toPx()
        val l = at.x - half; val t = at.y - half; val r = at.x + half; val b = at.y + half
        fun seg(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(yellow, androidx.compose.ui.geometry.Offset(x1, y1), androidx.compose.ui.geometry.Offset(x2, y2), strokeWidth = w)
        seg(l, t, l + arm, t); seg(l, t, l, t + arm)
        seg(r, t, r - arm, t); seg(r, t, r, t + arm)
        seg(l, b, l + arm, b); seg(l, b, l, b - arm)
        seg(r, b, r - arm, b); seg(r, b, r, b - arm)
    }
}

/**
 * 半圆刻度盘：圆心在取景下边以下，露出上半段弧。刻度按对数排（[CameraZoom.angle]），档位是长刻度 + 倍数 + 焦距小字，
 * 正上方是当前倍数（主题色）。随 [zoom] 转动。
 */
@Composable
private fun ZoomDial(zoomOf: () -> Float, min: Float, max: Float, accent: Color, modifier: Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val ticks = remember(min, max) { CameraZoom.ticks(min, max) }
    val big = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = Color.White)
    val small = androidx.compose.ui.text.TextStyle(fontSize = 8.sp, color = Color.White.copy(alpha = 0.7f))
    val cur = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = accent, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    androidx.compose.foundation.Canvas(modifier) {
        val zoom = zoomOf() // 在绘制里读：变焦时只重画刻度盘，不重组整个相机页
        val r = size.width * 0.62f
        val cx = size.width / 2f
        val cy = size.height * 0.28f + r // 弧顶在盘区约 28% 高处
        drawCircle(Color.Black.copy(alpha = 0.45f), radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy))
        drawCircle(Color.White.copy(alpha = 0.18f), radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
        val limit = 1.3f
        for ((v, major) in ticks) {
            val a = CameraZoom.angle(v, zoom)
            if (kotlin.math.abs(a) > limit) continue
            val sin = kotlin.math.sin(a); val cos = kotlin.math.cos(a)
            val len = if (major) 14.dp.toPx() else 7.dp.toPx()
            val o = androidx.compose.ui.geometry.Offset(cx + sin * r, cy - cos * r)
            val i = androidx.compose.ui.geometry.Offset(cx + sin * (r - len), cy - cos * (r - len))
            drawLine(Color.White.copy(alpha = if (major) 0.9f else 0.45f), o, i, strokeWidth = if (major) 1.6f else 1f)
            if (major && kotlin.math.abs(a) > 0.12f) {
                val tr = r - 26.dp.toPx()
                val lab = measurer.measure(CameraZoom.label(v), big)
                val mm = measurer.measure("${CameraZoom.focalMm(v)}mm", small)
                val px = cx + sin * tr; val py = cy - cos * tr
                rotate(Math.toDegrees(a.toDouble()).toFloat(), androidx.compose.ui.geometry.Offset(px, py)) {
                    drawText(lab, topLeft = androidx.compose.ui.geometry.Offset(px - lab.size.width / 2f, py - lab.size.height / 2f))
                    drawText(mm, topLeft = androidx.compose.ui.geometry.Offset(px - mm.size.width / 2f, py + lab.size.height / 2f))
                }
            }
        }
        // 正上方：当前倍数
        val top = androidx.compose.ui.geometry.Offset(cx, cy - r)
        drawLine(accent, top, androidx.compose.ui.geometry.Offset(cx, cy - r + 18.dp.toPx()), strokeWidth = 2.5f)
        val now = measurer.measure(CameraZoom.label(zoom, selected = true), cur)
        val nmm = measurer.measure("${CameraZoom.focalMm(zoom)}mm", small.copy(color = accent))
        drawText(now, topLeft = androidx.compose.ui.geometry.Offset(cx - now.size.width / 2f, cy - r + 22.dp.toPx()))
        drawText(nmm, topLeft = androidx.compose.ui.geometry.Offset(cx - nmm.size.width / 2f, cy - r + 22.dp.toPx() + now.size.height))
    }
}

@Composable
private fun FlatGlyph(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun ShotPreview(context: Context, f: File) {
    // 3.6.4：大图解码挪到后台，拍完不卡一下
    val state = androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, f) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { InAppPhotos.decodeOriented(f, 2048) } }
    val bmp = state.value
    if (bmp != null) androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

/** 左下缩略图：有读照片权限时显示手机里最新一张（打开相机时查），没有时是相册图标；点了打开相册。 */
@Composable
private fun LatestThumb(context: android.content.Context, shot: File?, onClick: () -> Unit) {
    val label = I18n.s(R.string.b360_gallery_title)
    val granted = remember { InAppPhotos.permissions(android.os.Build.VERSION.SDK_INT).any { context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED } }
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(shot, granted) {
        if (!granted) return@LaunchedEffect
        val id = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { InAppPhotos.query(context).firstOrNull() } ?: return@LaunchedEffect
        bmp = InAppPhotos.thumb(context, id, 144)
    }
    val b = bmp
    if (b == null) { RoundGlyph(Icons.Outlined.PhotoLibrary, label, onClick); return }
    androidx.compose.foundation.Image(
        b.asImageBitmap(), label,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.size(48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .border(2.dp, Color.White, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick),
    )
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

/**
 * 3.6.2 第三次（RJ「换镜头还是割裂」）：读每帧结果里真正在出图的物理镜头（Android 10+ 多摄逻辑相机才有），
 * 换镜头的那一刻才叠化，不再靠「跨过 1×」去猜。拿不到就保持 null，退回按 1× 猜。
 */
@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
private fun watchPhysicalLens(b: Preview.Builder, onLens: (String, Boolean) -> Unit) {
    if (android.os.Build.VERSION.SDK_INT < 29) return
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    var last: String? = null
    var lastOk = true
    runCatching {
        androidx.camera.camera2.interop.Camera2Interop.Extender(b).setSessionCaptureCallback(object : android.hardware.camera2.CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: android.hardware.camera2.CameraCaptureSession, request: android.hardware.camera2.CaptureRequest, result: android.hardware.camera2.TotalCaptureResult) {
                val id = result.get(android.hardware.camera2.CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID) ?: return
                val ae = result.get(android.hardware.camera2.CaptureResult.CONTROL_AE_STATE)
                val awb = result.get(android.hardware.camera2.CaptureResult.CONTROL_AWB_STATE)
                val ok = (ae == null || ae != android.hardware.camera2.CaptureResult.CONTROL_AE_STATE_SEARCHING) &&
                    (awb == null || awb != android.hardware.camera2.CaptureResult.CONTROL_AWB_STATE_SEARCHING)
                // 刚换镜头那一帧一律当没稳
                val okNow = ok && id == last
                if (id != last || okNow != lastOk) { last = id; lastOk = okNow; main.post { onLens(id, okNow) } }
            }
        })
    }
}

/**
 * 3.6.2 第四包（RJ「没有防抖吗」「我们自己做一个防抖」）：镜头有光学防抖就打开；电子防抖用我们自己的 [CameraStab]
 * （不再开 CameraX 的预览防抖，免得两层一起抵消）。
 */
@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
private fun stabilize(b: Preview.Builder, info: androidx.camera.core.CameraInfo) {
    runCatching {
        val modes = androidx.camera.camera2.interop.Camera2CameraInfo.from(info)
            .getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        if (modes?.contains(android.hardware.camera2.CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true)
            androidx.camera.camera2.interop.Camera2Interop.Extender(b).setCaptureRequestOption(
                android.hardware.camera2.CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, android.hardware.camera2.CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
    }
}

/** 小尺寸截一张取景（1/3 边长），换镜头叠化用；全尺寸截图一张要几十毫秒，会卡。 */
private fun smallShot(pv: PreviewView): android.graphics.Bitmap? = runCatching {
    val tv = (0 until pv.childCount).map { pv.getChildAt(it) }.firstOrNull { it is android.view.TextureView } as? android.view.TextureView
    if (tv != null && tv.width > 0) tv.getBitmap(tv.width / 3, tv.height / 3) else pv.bitmap
}.getOrNull()

/** 倍数档位一排。倍数从 [zoomOf] 读，变焦时只重组这一排。 */
@Composable
private fun ZoomPresetRow(zoomOf: () -> Float, presets: List<Float>, accent: Color, dragZoom: Modifier, onPick: (Float) -> Unit) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.28f)).padding(horizontal = 4.dp, vertical = 2.dp)
                            .then(dragZoom).semantics { contentDescription = I18n.s(R.string.b362_zoom, CameraZoom.label(zoomOf())) },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val zoom = zoomOf()
                        val sel = CameraZoom.selected(zoom, presets)
                        // 不在档位上时，最近的较小档显示当前倍数（像小米那样「1.8×」）
                        val near = if (sel >= 0) sel else presets.indexOfLast { it <= zoom }.coerceAtLeast(0)
                        presets.forEachIndexed { i, p ->
                            val on = i == near
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable(onClickLabel = I18n.s(R.string.b362_zoom, CameraZoom.label(p))) { onPick(p) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (on) CameraZoom.label(if (sel >= 0) p else zoom, selected = true) else CameraZoom.label(p),
                                    style = IrisType.label, color = if (on) accent else Color.White.copy(alpha = 0.85f), maxLines = 1,
                                )
                            }
                        }
                    }
}
