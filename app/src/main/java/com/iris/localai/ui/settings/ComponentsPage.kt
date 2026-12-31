package com.iris.localai.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.components.Components
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.GroupFootnote
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import kotlinx.coroutines.launch

/** 4.0.0（RJ 12-20）：设置 › 组件下载。三个大引擎不进安装包，用到时在这里下（也可以提前下）。 */
object ComponentsText {
    fun title(id: Components.Id): String = when (id) {
        Components.Id.LITERT -> I18n.s(R.string.cmp_litert)
        Components.Id.VOICE -> I18n.s(R.string.cmp_voice)
        Components.Id.NPU -> I18n.s(R.string.cmp_npu)
        Components.Id.COMPAT -> I18n.s(R.string.b501_cmp_compat)
    }
    fun sub(id: Components.Id): String = when (id) {
        Components.Id.LITERT -> I18n.s(R.string.cmp_litert_sub)
        Components.Id.VOICE -> I18n.s(R.string.cmp_voice_sub)
        Components.Id.NPU -> I18n.s(R.string.cmp_npu_sub)
        Components.Id.COMPAT -> I18n.s(R.string.b501_cmp_compat_sub)
    }
    /** 每个组件版本只提示一次更新。 */
    fun askedKey(s: Components.Spec): String = "asked_${s.id.dir}_${s.version}"
    /** 9686086 → "9.7 MB"。Pure. */
    fun mb(bytes: Long): String = String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)
}

@Composable
fun ComponentsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val specs = remember { Components.listed() }
    var tick by remember { mutableIntStateOf(0) } // 装好 / 删除后刷新
    var removing by remember { mutableStateOf<Components.Spec?>(null) }
    val c = Iris.colors
    // 4.0.0 Beta5（#42）：下载总失败时，在浏览器从 Release 页下好 .gz 再导入（也认解压后的 .so），按 SHA-256 认文件、照样校验。
    val importer = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val app = context.applicationContext
        scope.launch {
            val msgs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                uris.map { uri ->
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "?"
                    val tmp = java.io.File(app.cacheDir, "cmp-import.tmp")
                    try {
                        app.contentResolver.openInputStream(uri)?.use { ins -> tmp.outputStream().use { ins.copyTo(it, 1 shl 20) } }
                        val spec = Components.importFile(app, tmp)
                        if (spec == null) I18n.s(R.string.b501_cmp_unknown, name) else I18n.s(R.string.b501_cmp_imported, ComponentsText.title(spec.id))
                    } catch (t: Throwable) { t.message ?: name } finally { tmp.delete() }
                }
            }
            tick++
            android.widget.Toast.makeText(app, msgs.distinct().joinToString("\n"), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    SubpageScaffold(I18n.s(R.string.cmp_nav), onBack) {
        ScrollBody {
            Spacer(Modifier.height(IrisDimens.space8))
            SettingsGroup {
                specs.forEachIndexed { i, s ->
                    if (i > 0) Divider()
                    val st by Components.state(s.id).collectAsStateWithLifecycle()
                    val ok = remember(tick, st) { Components.installed(context, s) }
                    val old = remember(tick, st) { Components.outdated(context, s) }
                    val notNeeded = s.id == Components.Id.COMPAT && !Components.needsCompat
                    val status = when {
                        ok -> I18n.s(R.string.cmp_installed, ComponentsText.mb(s.installedBytes))
                        notNeeded -> I18n.s(R.string.b502_cmp_not_needed)
                        old && st !is Components.State.Downloading && st !is Components.State.Failed -> I18n.s(R.string.b402_cmp_update_sub, s.version, ComponentsText.mb(s.downloadBytes))
                        st is Components.State.Downloading -> I18n.s(R.string.cmp_downloading, ((st as Components.State.Downloading).fraction * 100).toInt())
                        st is Components.State.Failed -> I18n.s(R.string.cmp_failed, (st as Components.State.Failed).message)
                        else -> I18n.s(R.string.cmp_size, ComponentsText.mb(s.downloadBytes))
                    }
                    SettingsRow(ComponentsText.title(s.id), subtitle = ComponentsText.sub(s.id) + "\n" + status)
                    (st as? Components.State.Downloading)?.let {
                        LinearProgressIndicator(progress = { it.fraction }, color = c.accent, trackColor = c.outline,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding))
                    }
                    if (!notNeeded || ok) Row(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding, vertical = IrisDimens.space8), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                        if (ok) {
                            IrisButton(I18n.s(R.string.cmp_remove), { removing = s }, style = IrisButtonStyle.Tonal, compact = true, destructive = true, modifier = Modifier.weight(1f))
                        } else {
                            IrisButton(
                                I18n.s(if (st is Components.State.Failed) R.string.cmp_retry else if (old) R.string.b402_cmp_update else R.string.cmp_download),
                                { Components.installAsync(context, s) { tick++ } },
                                style = IrisButtonStyle.Tonal, compact = true, enabled = st !is Components.State.Downloading, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            GroupFootnote(I18n.s(R.string.cmp_note))
            Row(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding, vertical = IrisDimens.space8), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                IrisButton(I18n.s(R.string.b501_cmp_import), { importer.launch(arrayOf("*/*")) }, style = IrisButtonStyle.Tonal, compact = true, modifier = Modifier.weight(1f))
                IrisButton(I18n.s(R.string.b501_cmp_page), {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(Components.RELEASE_PAGE))) }
                }, style = IrisButtonStyle.Tonal, compact = true, modifier = Modifier.weight(1f))
            }
            GroupFootnote(I18n.s(R.string.b501_cmp_import_note))
            Spacer(Modifier.height(IrisDimens.space16))
        }
    }
    removing?.let { s ->
        ConfirmDialog(I18n.s(R.string.cmp_remove_q, ComponentsText.title(s.id)), I18n.s(R.string.cmp_remove_msg), I18n.s(R.string.cmp_remove),
            onConfirm = { Components.remove(context, s); tick++ }, onDismiss = { removing = null })
    }
}

/**
 * 4.0.0 Beta2（RJ 16:19「组件下载里下的会让我更新吗」）：装着旧版组件时，回到主页弹一次「组件有更新」，一键下载。
 * 每个版本只问一次（点「以后再说」就不再问这一版）；组件页一直显示「有更新」。
 */
@Composable
fun ComponentUpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("components", android.content.Context.MODE_PRIVATE) }
    var list by remember { mutableStateOf<List<Components.Spec>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Components.outdatedAll(context).filter { !prefs.getBoolean(ComponentsText.askedKey(it), false) }
        }
    }
    if (list.isEmpty()) return
    val names = list.joinToString("、") { ComponentsText.title(it.id) }
    val mb = ComponentsText.mb(list.sumOf { it.downloadBytes })
    fun done() { prefs.edit().apply { list.forEach { putBoolean(ComponentsText.askedKey(it), true) } }.apply(); list = emptyList() }
    ConfirmDialog(
        I18n.s(R.string.b402_cmp_ask_title), I18n.s(R.string.b402_cmp_ask_msg, names, mb), I18n.s(R.string.b402_cmp_update),
        onConfirm = {
            val app = context.applicationContext
            val todo = list
            done()
            android.widget.Toast.makeText(app, I18n.s(R.string.b404_cmp_started, todo.joinToString("、") { ComponentsText.title(it.id) }), android.widget.Toast.LENGTH_LONG).show()
            todo.forEach { s ->
                Components.installAsync(app, s) { err ->
                    android.widget.Toast.makeText(app, if (err == null) I18n.s(R.string.b403_cmp_done, ComponentsText.title(s.id)) else err, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
        onDismiss = { done() },
        destructive = false,
    )
}

/**
 * 4.0.0 Beta3：用到某个功能却缺组件时弹一次「需要下载 XX（大小），现在下载吗？」，点下载在后台装好，装好再用一次就行。
 */
@Composable
fun ComponentMissingPrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id by Components.missing.collectAsStateWithLifecycle()
    val want = id ?: return
    val spec = Components.spec(want) ?: run { Components.answeredMissing(want, later = true); return }
    ConfirmDialog(
        I18n.s(R.string.b403_cmp_need_title),
        I18n.s(R.string.b403_cmp_need_msg, ComponentsText.title(want), ComponentsText.mb(spec.downloadBytes)),
        I18n.s(R.string.b403_cmp_download),
        onConfirm = {
            val app = context.applicationContext
            Components.answeredMissing(want, later = false)
            android.widget.Toast.makeText(app, I18n.s(R.string.b404_cmp_started, ComponentsText.title(want)), android.widget.Toast.LENGTH_SHORT).show()
            Components.installAsync(app, spec) { err ->
                android.widget.Toast.makeText(app, if (err == null) I18n.s(R.string.b403_cmp_done, ComponentsText.title(want)) else err, android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        // ConfirmDialog 点确认后也会走 onDismiss：那时 missing 已清空，不算「以后再说」
        onDismiss = { if (Components.missing.value == want) Components.answeredMissing(want, later = true) },
        destructive = false,
    )
}
