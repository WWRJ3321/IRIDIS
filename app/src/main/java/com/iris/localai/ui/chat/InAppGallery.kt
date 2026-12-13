package com.iris.localai.ui.chat

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 3.6.0 自带相册 / 相机的纯逻辑（单测）。 */
internal object InAppPhotos {
    /** 一次最多列多少张最近的照片。 */
    const val MAX_LIST = 600
    const val COLUMNS = 4

    /** 读照片要的权限：13+ 读图片（14+ 再带「只选部分」），12 读存储。 */
    fun permissions(sdk: Int): Array<String> = when {
        sdk >= 34 -> arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        sdk >= 33 -> arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** 授权结果里有任何一项给了就能列（14+ 只选部分 = 只列选中的那些）。 */
    fun granted(results: Map<String, Boolean>): Boolean = results.values.any { it }

    /** 点一张：已选 → 取消；没选且没满 → 加到末尾（序号 = 选的先后）；满了 → 不变。 */
    fun toggle(sel: List<Long>, id: Long, room: Int): List<Long> = when {
        id in sel -> sel - id
        sel.size >= room -> sel
        else -> sel + id
    }

    /** 缩略图 / 预览按 EXIF 摆正。 */
    fun decodeOriented(f: File, maxSide: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val deg = when (androidx.exifinterface.media.ExifInterface(f.path).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)) {
            6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
        }
        if (deg == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
    }.getOrNull()

    fun query(context: Context): List<Long> = runCatching {
        val out = ArrayList<Long>()
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
            null, null, MediaStore.Images.Media.DATE_ADDED + " DESC",
        )?.use { c -> while (c.moveToNext() && out.size < MAX_LIST) out.add(c.getLong(0)) }
        out
    }.getOrDefault(emptyList())

    fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    // lazy：单测里没有 Android 实现。3.6.4（审查 7）：按字节算（可用内存 1/8），key 带尺寸，免得相机小图和网格大图串用
    private val thumbs by lazy {
        object : android.util.LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }
    }
    fun thumbKey(id: Long, px: Int) = "$id@$px"
    suspend fun thumb(context: Context, id: Long, px: Int): Bitmap? {
        val key = thumbKey(id, px)
        thumbs.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri(id), android.util.Size(px, px), null) }.getOrNull()
        }?.also { thumbs.put(key, it) }
    }
}

/**
 * 3.6.0（RJ 12-13 计划「自带图库」）：附件抽屉「相册」先开 App 自己的照片网格（最近的照片，点选多张、角上显示序号，
 * 底部「添加 N 张」）；右上「系统相册」和长按「相册」仍用系统选择器。没有读照片权限时 [onSystem] 直接交给系统选择器。
 * 外观跟主题（页面底色、主色勾选）。
 */
@Composable
internal fun InAppGallery(room: Int, onPick: (List<Uri>) -> Unit, onSystem: () -> Unit, onCancel: () -> Unit) {
    val c = Iris.colors
    val context = LocalContext.current
    val ids by produceState<List<Long>?>(null) { value = withContext(Dispatchers.IO) { InAppPhotos.query(context) } }
    var sel by remember { mutableStateOf(listOf<Long>()) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbPx = with(density) { 120.dp.roundToPx() }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space8, vertical = IrisDimens.space8), verticalAlignment = Alignment.CenterVertically) {
                PressableIcon(Icons.Outlined.Close, I18n.s(R.string.chat_625fb2), tint = c.text) { onCancel() }
                Text(I18n.s(R.string.b360_gallery_title), style = IrisType.title, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Text(
                    I18n.s(R.string.b360_system_gallery), style = IrisType.label, color = c.accent,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onSystem() }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            val list = ids
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    list == null -> Unit
                    list.isEmpty() -> Text(I18n.s(R.string.b360_gallery_empty), style = IrisType.secondary, color = c.textTertiary, modifier = Modifier.align(Alignment.Center))
                    else -> LazyVerticalGrid(
                        GridCells.Fixed(InAppPhotos.COLUMNS),
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(list, key = { it }) { id ->
                            val order = sel.indexOf(id)
                            val bmp by produceState<Bitmap?>(null, id) { value = InAppPhotos.thumb(context, id, thumbPx) }
                            Box(
                                Modifier.aspectRatio(1f).background(c.surfaceVariant)
                                    .clickable { sel = InAppPhotos.toggle(sel, id, room) }
                                    .semantics { selected = order >= 0; contentDescription = I18n.s(R.string.b360_photo); if (order >= 0) stateDescription = I18n.s(R.string.b364_picked_n, order + 1) },
                            ) {
                                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                if (order >= 0) Box(Modifier.fillMaxSize().background(c.accent.copy(alpha = 0.18f)))
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                                        .background(if (order >= 0) c.accent else Color.Black.copy(alpha = 0.18f))
                                        .border(1.5.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) { if (order >= 0) Text("${order + 1}", style = IrisType.labelSmall, color = Color.White) }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(IrisDimens.space16)) {
                IrisButton(
                    if (sel.isEmpty()) I18n.s(R.string.b360_pick_none) else I18n.s(R.string.b360_pick_n, sel.size),
                    { onPick(sel.map(InAppPhotos::uri)) },
                    enabled = sel.isNotEmpty(),
                    style = IrisButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
