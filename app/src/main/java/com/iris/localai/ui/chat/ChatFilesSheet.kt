package com.iris.localai.ui.chat

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.data.ChatFiles
import com.iris.localai.data.Conversation
import com.iris.localai.data.Format
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisSheet
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.SheetHeader
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.markdown.ImageRefs
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 一个文件在手机上解析好的样子。 */
private data class Found(val ref: ChatFiles.Ref, val file: File)

/** 引用 → 手机上的文件：只认附件目录、智能体工作区（当前位置 / 私有目录）里的；找不到 → null。 */
private fun resolve(ctx: Context, ref: ChatFiles.Ref): File? = runCatching {
    val app = ctx.applicationContext as? IrisApp ?: return null
    val agent = app.container.agent
    ImageRefs.resolveLocal(ref.path, agent.workspace.value.root, listOf(agent.privateRoot, File(ctx.filesDir, "attachments")))
}.getOrNull()

private fun mime(name: String): String =
    android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ChatFiles.ext(name)) ?: "application/octet-stream"

private fun uriOf(ctx: Context, f: File) = runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f) }.getOrNull()

private fun share(ctx: Context, f: Found) {
    val uri = uriOf(ctx, f.file) ?: return
    val i = Intent(Intent.ACTION_SEND).setType(mime(f.ref.name)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(i, f.ref.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openExternal(ctx: Context, f: Found): Boolean {
    val uri = uriOf(ctx, f.file) ?: return false
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(f.ref.name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { ctx.startActivity(i); true }.getOrDefault(false)
}

/**
 * 3.7.0 聊天文件管理（☰ 下拉 › 本对话的文件）：按 图片 / 音频与视频 / 文档 / 智能体工作区 分组列出这个对话里
 * 发过的附件和生成的文件。点一下预览（图片、文本在 App 里看，其余交给别的应用），右边分享、删除（删除要确认）。
 * 只读现有存储，不改聊天记录：删掉的附件在聊天里显示为已不在。
 */
@Composable
internal fun ChatFilesSheet(conv: Conversation, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = Iris.colors
    var reload by remember { mutableIntStateOf(0) }
    val data by produceState<Pair<List<Pair<ChatFiles.Group, List<Found>>>, Int>?>(null, conv.id, conv.messages.size, reload) {
        value = withContext(Dispatchers.IO) {
            val refs = ChatFiles.collect(conv)
            // 4.0.0 Beta5：相对路径和绝对路径可能指同一个文件——按真实路径去重（否则列表 key 重复会闪退）
            val found = refs.mapNotNull { r -> resolve(ctx, r)?.let { Found(r, it) } }
                .distinctBy { runCatching { it.file.canonicalPath }.getOrDefault(it.file.path) }
            val byRef = found.associateBy { it.ref }
            ChatFiles.grouped(found.map { it.ref }).map { (g, list) -> g to list.mapNotNull { byRef[it] } } to (refs.size - found.size)
        }
    }
    var preview by remember { mutableStateOf<Found?>(null) }
    var deleting by remember { mutableStateOf<Found?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    IrisSheet(onDismiss) {
        SheetHeader(I18n.s(R.string.b370_files_title))
        val d = data
        when {
            d == null -> Box(Modifier.fillMaxWidth().padding(IrisDimens.space24), contentAlignment = Alignment.Center) {
                com.iris.localai.ui.components.TypingDots()
            }
            d.first.isEmpty() -> Text(
                I18n.s(R.string.b370_files_empty) + if (d.second > 0) "\n" + I18n.s(R.string.b370_files_missing, d.second) else "",
                style = IrisType.secondary, color = c.textSecondary,
                modifier = Modifier.padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space16),
            )
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                for ((g, list) in d.first) {
                    item(key = "h-" + g.name) {
                        Text(
                            groupTitle(g) + " · " + list.size, style = IrisType.label, color = c.textTertiary,
                            modifier = Modifier.padding(start = IrisDimens.space16, end = IrisDimens.space16, top = IrisDimens.space12, bottom = IrisDimens.space4),
                        )
                    }
                    items(list, key = { "f-" + it.file.path }) { f ->
                        FileRow(f, onOpen = {
                            if (ChatFiles.isImage(f.ref.name) || ChatFiles.textPreviewable(f.ref.name)) preview = f
                            else if (!openExternal(ctx, f)) message = I18n.s(R.string.b370_files_open_fail)
                        }, onShare = { share(ctx, f) }, onDelete = { deleting = f })
                    }
                }
                if (d.second > 0) item(key = "missing") {
                    Text(
                        I18n.s(R.string.b370_files_missing, d.second), style = IrisType.rowSummary, color = c.textTertiary,
                        modifier = Modifier.padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space12),
                    )
                }
            }
        }
    }
    preview?.let { f -> PreviewDialog(f, onDismiss = { preview = null }, onExternal = { if (!openExternal(ctx, f)) message = I18n.s(R.string.b370_files_open_fail) }) }
    deleting?.let { f ->
        ConfirmDialog(
            title = I18n.s(R.string.b370_files_del_title),
            message = I18n.s(R.string.b370_files_del_msg, f.ref.name),
            confirmText = I18n.s(R.string.b370_files_delete),
            onConfirm = { runCatching { f.file.delete() }; reload++ },
            onDismiss = { deleting = null },
        )
    }
    message?.let { m ->
        IrisDialog(onDismiss = { message = null }, title = m, confirmText = I18n.s(R.string.b370_notice_ok), onConfirm = { message = null }, dismissText = null)
    }
}

private fun groupTitle(g: ChatFiles.Group): String = I18n.s(when (g) {
    ChatFiles.Group.IMAGE -> R.string.b370_files_g_image
    ChatFiles.Group.MEDIA -> R.string.b370_files_g_media
    ChatFiles.Group.DOC -> R.string.b370_files_g_doc
    ChatFiles.Group.WORKSPACE -> R.string.b370_files_g_ws
})

/** 图片的小缩略图（IO 线程按 2 的幂缩小解码）。 */
@Composable
private fun thumb(file: File, side: Int): ImageBitmap? {
    val v by produceState<ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, o)
                val opts = BitmapFactory.Options().apply { inSampleSize = ImageRefs.sampleSize(o.outWidth, o.outHeight, side) }
                BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    return v
}

@Composable
private fun FileRow(f: Found, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val c = Iris.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(IrisRadius.smallShape).background(c.surfaceVariant), contentAlignment = Alignment.Center) {
            val bmp = if (ChatFiles.isImage(f.ref.name)) thumb(f.file, 132) else null
            if (bmp != null) Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp))
            else Icon(
                when (f.ref.group) {
                    ChatFiles.Group.IMAGE -> IrisIcons.Image
                    ChatFiles.Group.MEDIA -> IrisIcons.Voice
                    ChatFiles.Group.DOC -> IrisIcons.FileText
                    ChatFiles.Group.WORKSPACE -> IrisIcons.Folder
                }, null, tint = c.textSecondary, modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(IrisDimens.space12))
        Column(Modifier.weight(1f)) {
            Text(f.ref.name, style = IrisType.row, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                I18n.s(if (f.ref.origin == ChatFiles.Origin.SENT) R.string.b370_files_sent else R.string.b370_files_made) + " · " + Format.bytes(f.file.length()),
                style = IrisType.rowSummary, color = c.textTertiary, maxLines = 1,
            )
        }
        PressableIcon(IrisIcons.Share, I18n.s(R.string.b370_files_share), size = 40.dp, iconSize = 20.dp) { onShare() }
        PressableIcon(IrisIcons.Trash, I18n.s(R.string.b370_files_delete), size = 40.dp, iconSize = 20.dp) { onDelete() }
    }
}

/** 图片：整张看；文本：前 8000 字。都可以「用其他应用打开」。 */
@Composable
private fun PreviewDialog(f: Found, onDismiss: () -> Unit, onExternal: () -> Unit) {
    val c = Iris.colors
    val image = ChatFiles.isImage(f.ref.name)
    val text by produceState<String?>(null, f.file.path) {
        if (!image) value = withContext(Dispatchers.IO) {
            runCatching { f.file.inputStream().use { s -> val buf = ByteArray(32 * 1024); var n = 0; while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }; buf.copyOf(n).decodeToString() }.take(8000) }.getOrDefault("")
        }
    }
    IrisDialog(
        onDismiss = onDismiss, title = f.ref.name,
        confirmText = I18n.s(R.string.b370_files_open_with), onConfirm = { onExternal(); onDismiss() },
        dismissText = I18n.s(R.string.b370_notice_ok),
    ) {
        if (image) {
            val bmp = thumb(f.file, 1440)
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 480.dp), contentAlignment = Alignment.Center) {
                if (bmp != null) Image(bmp, f.ref.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().clip(IrisRadius.mediumShape))
                else com.iris.localai.ui.components.TypingDots()
            }
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(text ?: "", style = IrisType.monoSmall, color = c.textSecondary)
            }
        }
    }
}

/**
 * 4000043：智能体 send_file 发来的文件，画在步骤卡里。点一下预览（文本 / 图片，可用其他应用打开），
 * 右边分享；网页（html）多一个「存进小游戏」，到 工坊 › 小游戏 里直接玩。RJ 12-26。
 * 4000044：网页（html / htm）点卡片直接在 App 内全屏运行（[HtmlFileRunner]，同小游戏沙箱）；
 * 手柄按钮仍只负责存进小游戏；太大 / 读不出 / 空文件给提示，不白屏。
 */
@Composable
internal fun StepFileCard(path: String) {
    val ctx = LocalContext.current
    val c = Iris.colors
    val name = ChatFiles.nameOf(path)
    val ref = remember(path) { ChatFiles.Ref(name, path, ChatFiles.Group.WORKSPACE, ChatFiles.Origin.GENERATED, "", 0L) }
    val found by produceState<Found?>(null, path) { value = withContext(Dispatchers.IO) { resolve(ctx, ref)?.takeIf { it.isFile }?.let { Found(ref, it) } } }
    var preview by remember { mutableStateOf<Found?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val html = ChatFiles.runsInApp(name)
    Row(
        Modifier.padding(start = IrisDimens.space24, top = IrisDimens.space6).fillMaxWidth()
            .clip(IrisRadius.smallShape).background(c.surface)
            .clickable(enabled = found != null) {
                val f = found ?: return@clickable
                when (ChatFiles.tapAction(name)) {
                    ChatFiles.Tap.RUN -> scope.launch {
                        when (val r = readRunnable(f.file)) {
                            is RunLoad.Ok -> { running = r.html }
                            is RunLoad.TooBig -> { message = I18n.s(R.string.b705_run_big, Format.bytes(r.size)) }
                            RunLoad.Failed -> { message = I18n.s(R.string.b705_run_fail) }
                        }
                    }
                    ChatFiles.Tap.PREVIEW -> { preview = f }
                    ChatFiles.Tap.EXTERNAL -> { if (!openExternal(ctx, f)) message = I18n.s(R.string.b370_files_open_fail) }
                }
            }
            .padding(start = IrisDimens.space12, top = IrisDimens.space4, bottom = IrisDimens.space4, end = IrisDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(kindIcon(ChatFiles.kindOf(name)), null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(IrisDimens.space8))
        Column(Modifier.weight(1f)) {
            Text(name, style = IrisType.row, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(found?.let { Format.bytes(it.file.length()) } ?: I18n.s(R.string.b704_gone), style = IrisType.rowSummary, color = c.textTertiary, maxLines = 1)
        }
        val f = found
        if (f != null && html) PressableIcon(IrisIcons.Game, I18n.s(R.string.b704_game), size = 40.dp, iconSize = 20.dp) {
            // 4000049：和「点卡片运行」一样在 IO 线程读、超过 5 MB 不读，不再卡主线程
            scope.launch {
                when (val r = readRunnable(f.file)) {
                    is RunLoad.TooBig -> message = I18n.s(R.string.b705_run_big, Format.bytes(r.size))
                    RunLoad.Failed -> message = I18n.s(R.string.b370_files_open_fail)
                    is RunLoad.Ok -> {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { com.iris.localai.ui.v4.MiniGameSave.store(ctx, r.html, name.substringBeforeLast('.')) }.isSuccess
                        }
                        message = I18n.s(if (ok) R.string.b704_game_ok else R.string.b370_files_open_fail)
                    }
                }
            }
        }
        if (f != null) PressableIcon(IrisIcons.Share, I18n.s(R.string.b370_files_share), size = 40.dp, iconSize = 20.dp) { share(ctx, f) }
    }
    running?.let { doc ->
        com.iris.localai.ui.markdown.HtmlFileRunner(
            title = name, source = doc,
            onDismiss = { running = null },
            onGone = { running = null; message = I18n.s(R.string.b705_run_gone) },
            onSaveGame = { withContext(Dispatchers.IO) { runCatching { com.iris.localai.ui.v4.MiniGameSave.store(ctx, doc, name.substringBeforeLast('.')) }.isSuccess } },
        )
    }
    preview?.let { pf -> PreviewDialog(pf, onDismiss = { preview = null }, onExternal = { if (!openExternal(ctx, pf)) message = I18n.s(R.string.b370_files_open_fail) }) }
    message?.let { m ->
        IrisDialog(onDismiss = { message = null }, title = m, confirmText = I18n.s(R.string.b370_notice_ok), onConfirm = { message = null }, dismissText = null)
    }
}

/** 4000044：读要运行的网页（IO 线程）：先看大小，太大不读；空 / 读不出算失败。 */
private sealed interface RunLoad {
    data class Ok(val html: String) : RunLoad
    data class TooBig(val size: Long) : RunLoad
    data object Failed : RunLoad
}

private suspend fun readRunnable(file: File): RunLoad = withContext(Dispatchers.IO) {
    runCatching {
        val size = file.length()
        when (ChatFiles.runCheck(size)) {
            ChatFiles.RunCheck.TOO_BIG -> RunLoad.TooBig(size)
            ChatFiles.RunCheck.EMPTY -> RunLoad.Failed
            ChatFiles.RunCheck.OK -> file.readText().takeIf { it.isNotBlank() }?.let { RunLoad.Ok(it) } ?: RunLoad.Failed
        }
    }.getOrDefault(RunLoad.Failed)
}

/** 4000043：文件卡左侧图标（网页 = 地球；「存进小游戏」按钮才用手柄）。 */
private fun kindIcon(k: ChatFiles.Kind) = when (k) {
    ChatFiles.Kind.WEB -> IrisIcons.Globe
    ChatFiles.Kind.IMAGE -> IrisIcons.Image
    ChatFiles.Kind.AUDIO -> IrisIcons.FileAudio
    ChatFiles.Kind.VIDEO -> IrisIcons.Video
    ChatFiles.Kind.CODE -> IrisIcons.Code
    ChatFiles.Kind.ARCHIVE -> IrisIcons.Archive
    ChatFiles.Kind.TEXT -> IrisIcons.FileText
    ChatFiles.Kind.OTHER -> IrisIcons.File
}
