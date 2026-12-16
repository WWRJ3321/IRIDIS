package com.iris.localai.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.iris.localai.BuildConfig
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.data.AppUpdater
import com.iris.localai.data.Format
import com.iris.localai.data.RemoteNotice
import com.iris.localai.data.SettingsRepository
import com.iris.localai.data.UpdateCheck
import com.iris.localai.ui.components.Chevron
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisProgressBar
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SwitchRow
import com.iris.localai.ui.components.TextInputDialog
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.tourTarget
import kotlinx.coroutines.launch

/** 3.2.3 vc330：检查更新的界面状态。 */
private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Done(val result: UpdateCheck.Result) : UpdateUiState
}

private fun openUrl(ctx: android.content.Context, url: String) {
    runCatching {
        ctx.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun settingsRepo(): SettingsRepository? {
    val app = LocalContext.current.applicationContext
    return remember(app) { runCatching { (app as IrisApp).container.settings }.getOrNull() }
}

/** 关于页：「检查更新」+「自动检查更新」开关 + 3.7.0「下载镜像」。 */
@Composable
internal fun AboutUpdateSection() {
    val repo = settingsRepo() ?: return
    val s by repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var dialog by remember { mutableStateOf<UpdateCheck.Release?>(null) }
    var editMirror by remember { mutableStateOf(false) }
    val newer = ((state as? UpdateUiState.Done)?.result as? UpdateCheck.Result.Newer)?.release
    val dl by AppUpdater.state.collectAsState()
    val subtitle = when (val st = state) {
        UpdateUiState.Idle -> I18n.s(R.string.u330_check_sub)
        UpdateUiState.Checking -> I18n.s(R.string.u330_checking)
        is UpdateUiState.Done -> when (val r = st.result) {
            UpdateCheck.Result.UpToDate -> I18n.s(R.string.u330_latest)
            is UpdateCheck.Result.Newer -> statusLine(dl, r.release) ?: I18n.s(R.string.u330_new_sub, r.release.version)
            is UpdateCheck.Result.Failed -> I18n.s(R.string.u330_failed)
        }
    }
    SectionTitle(I18n.s(R.string.u330_check))
    SettingsGroup(Modifier.tourTarget(TourId.APP_UPDATE)) {
        SettingsRow(
            I18n.s(R.string.u330_check), subtitle = subtitle,
            subtitleColor = if (newer != null) Iris.colors.accent else Iris.colors.textTertiary,
            onClick = {
                when {
                    state == UpdateUiState.Checking -> Unit
                    newer != null -> dialog = newer
                    else -> {
                        state = UpdateUiState.Checking
                        scope.launch { state = UpdateUiState.Done(UpdateCheck.fetch(BuildConfig.VERSION_NAME)) }
                    }
                }
            },
            trailing = { if (state == UpdateUiState.Checking) TypingDots(Modifier.padding(horizontal = IrisDimens.space8)) else Chevron() },
        )
        Divider()
        SwitchRow(I18n.s(R.string.u330_auto), s.autoUpdateCheck, subtitle = I18n.s(R.string.u330_auto_sub)) { on ->
            repo.update { it.copy(autoUpdateCheck = on) }
        }
        Divider()
        SettingsRow(
            I18n.s(R.string.b370_upd_mirror),
            subtitle = s.updateMirror.ifBlank { I18n.s(R.string.b370_upd_mirror_none) },
            subtitleMaxLines = 2,
            onClick = { editMirror = true },
            trailing = { Chevron() },
        )
    }
    dialog?.let { rel -> UpdateDialog(rel, mirror = s.updateMirror, onDismiss = { dialog = null }) }
    if (editMirror) MirrorDialog(s.updateMirror, onSave = { v -> repo.update { it.copy(updateMirror = v.trim()) } }, onDismiss = { editMirror = false })
}

/** 镜像地址输入：说明在上、地址框在下；不是 https:// 开头不让保存。 */
@Composable
private fun MirrorDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(initial) }
    val ok = UpdateCheck.mirrorValid(value)
    IrisDialog(
        onDismiss = onDismiss, title = I18n.s(R.string.b370_upd_mirror),
        confirmText = I18n.s(R.string.components_38cf16), confirmEnabled = ok,
        onConfirm = { onSave(value); onDismiss() },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(I18n.s(R.string.b370_upd_mirror_hint), style = IrisType.secondary, color = Iris.colors.textSecondary)
            Spacer(Modifier.height(IrisDimens.space12))
            androidx.compose.material3.OutlinedTextField(
                value, { value = it }, singleLine = true,
                textStyle = IrisType.body.copy(color = Iris.colors.text),
                placeholder = { Text("https://", style = IrisType.body, color = Iris.colors.textTertiary) },
                isError = !ok,
                shape = com.iris.localai.ui.theme.IrisRadius.mediumShape,
                colors = com.iris.localai.ui.components.irisTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            if (!ok) Text(I18n.s(R.string.b370_upd_mirror_bad), style = IrisType.rowSummary, color = Iris.colors.danger, modifier = Modifier.padding(top = IrisDimens.space4))
        }
    }
}

/** 下载状态的一行说明（属于这个版本时），否则 null。 */
private fun statusLine(st: AppUpdater.State, rel: UpdateCheck.Release): String? = when (st) {
    is AppUpdater.State.Downloading -> if (st.version == rel.version) I18n.s(R.string.b370_upd_downloading, Format.bytes(st.done), Format.bytes(st.total)) else null
    is AppUpdater.State.Paused -> if (st.version == rel.version) I18n.s(R.string.b370_upd_paused, Format.bytes(st.done), Format.bytes(st.total)) else null
    is AppUpdater.State.Verifying -> if (st.version == rel.version) I18n.s(R.string.b370_upd_verifying) else null
    is AppUpdater.State.Ready -> if (st.version == rel.version) I18n.s(R.string.b370_upd_ready) else null
    is AppUpdater.State.Failed -> if (st.version == rel.version) AppUpdater.failText(st.fail, st.detail) else null
    AppUpdater.State.Idle -> null
}

/**
 * 3.7.0：新版本弹窗——更新说明（Release 说明，可滚动）、下载进度，按钮随状态变：
 * 下载并安装 / 继续下载 → 取消下载 → 安装（没允许「安装未知应用」先引导去系统设置）。
 * [onSkip] 非空时多一个「忽略此版本」（自动检查弹出的才有）。「稍后」= 关掉弹窗，下载在后台继续（通知里有进度、可取消）。
 */
@Composable
internal fun UpdateDialog(rel: UpdateCheck.Release, mirror: String, onDismiss: () -> Unit, onSkip: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val c = Iris.colors
    val all by AppUpdater.state.collectAsState()
    val st = when (val x = all) {
        is AppUpdater.State.Downloading -> x.takeIf { it.version == rel.version }
        is AppUpdater.State.Paused -> x.takeIf { it.version == rel.version }
        is AppUpdater.State.Verifying -> x.takeIf { it.version == rel.version }
        is AppUpdater.State.Ready -> x.takeIf { it.version == rel.version }
        is AppUpdater.State.Failed -> x.takeIf { it.version == rel.version }
        AppUpdater.State.Idle -> null
    } ?: AppUpdater.State.Idle
    var askPermission by remember { mutableStateOf(false) }
    var installAfterPermission by remember { mutableStateOf(false) }
    // 从系统设置回来：允许了就接着装
    androidx.lifecycle.compose.LifecycleResumeEffect(installAfterPermission) {
        val r = AppUpdater.state.value
        if (installAfterPermission && AppUpdater.canInstall(ctx) && r is AppUpdater.State.Ready) {
            installAfterPermission = false
            AppUpdater.install(ctx, r.file)
        }
        onPauseOrDispose { }
    }
    fun install(file: java.io.File) {
        if (AppUpdater.canInstall(ctx)) AppUpdater.install(ctx, file) else askPermission = true
    }
    val noAsset = UpdateCheck.pickAsset(rel.assets, AppUpdater.installedCompat(ctx)) == null
    IrisDialog(
        onDismiss = { AppUpdater.reset(); onDismiss() },
        title = I18n.s(R.string.u330_new, rel.version),
        actions = {
            when {
                st is AppUpdater.State.Ready -> IrisButton(I18n.s(R.string.b370_upd_install), { install(st.file) }, modifier = Modifier.fillMaxWidth())
                st is AppUpdater.State.Downloading || st is AppUpdater.State.Verifying ->
                    IrisButton(I18n.s(R.string.b370_upd_cancel), { AppUpdater.cancel() }, style = IrisButtonStyle.Tonal, enabled = st is AppUpdater.State.Downloading, modifier = Modifier.fillMaxWidth())
                noAsset || (st is AppUpdater.State.Failed && st.fail == AppUpdater.Fail.NO_ASSET) ->
                    IrisButton(I18n.s(R.string.b370_upd_browser), { openUrl(ctx, rel.url); onDismiss() }, modifier = Modifier.fillMaxWidth())
                else -> IrisButton(
                    I18n.s(if (st is AppUpdater.State.Paused) R.string.b370_upd_resume else R.string.b370_upd_download),
                    { AppUpdater.start(ctx, rel, mirror) }, modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onSkip != null && st !is AppUpdater.State.Downloading && st !is AppUpdater.State.Ready) {
                IrisButton(I18n.s(R.string.u330_skip), { onSkip(); onDismiss() }, style = IrisButtonStyle.Tonal, modifier = Modifier.fillMaxWidth())
            }
            if (st is AppUpdater.State.Failed && st.fail != AppUpdater.Fail.NO_ASSET) {
                IrisButton(I18n.s(R.string.b370_upd_browser), { openUrl(ctx, rel.url); onDismiss() }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
            }
            IrisButton(I18n.s(R.string.u330_later), { AppUpdater.reset(); onDismiss() }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            val notes = UpdateCheck.notesText(rel.body)
            Text(I18n.s(R.string.b370_upd_notes), style = IrisType.label, color = c.text)
            Spacer(Modifier.height(IrisDimens.space4))
            Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                Text(notes.ifEmpty { I18n.s(R.string.u330_dialog_body) }, style = IrisType.secondary, color = c.textSecondary)
            }
            statusLine(st, rel)?.let { line ->
                Spacer(Modifier.height(IrisDimens.space12))
                if (st is AppUpdater.State.Downloading || st is AppUpdater.State.Paused) {
                    val (done, total) = when (st) { is AppUpdater.State.Downloading -> st.done to st.total; is AppUpdater.State.Paused -> st.done to st.total; else -> 0L to 0L }
                    IrisProgressBar(if (total > 0) done.toFloat() / total else null)
                    Spacer(Modifier.height(IrisDimens.space6))
                }
                if (st is AppUpdater.State.Verifying) { IrisProgressBar(null); Spacer(Modifier.height(IrisDimens.space6)) }
                Text(line, style = IrisType.rowSummary, color = if (st is AppUpdater.State.Failed) c.danger else c.textTertiary)
            }
        }
    }
    if (askPermission) {
        IrisDialog(
            onDismiss = { askPermission = false },
            title = I18n.s(R.string.b370_upd_perm_title),
            confirmText = I18n.s(R.string.b370_upd_perm_go),
            onConfirm = { askPermission = false; installAfterPermission = true; AppUpdater.openInstallSettings(ctx) },
        ) {
            Text(I18n.s(R.string.b370_upd_perm_body), style = IrisType.secondary, color = c.textSecondary)
        }
    }
}

/** 系统语言 → 远程公告用的语言键（zh / zh-TW / en / ja / de / es）。 */
private fun noticeLang(ctx: android.content.Context): String {
    val l = ctx.resources.configuration.locales[0]
    return if (l.language == "zh") (if (l.script == "Hant" || l.country in setOf("TW", "HK", "MO")) "zh-TW" else "zh") else l.language
}

/**
 * 启动时自动检查（每 24 小时最多一次，后台、失败不出声）；发现没被忽略的新版本弹 [UpdateDialog]。
 * 3.7.0：同一个开关下顺带拉远程公告（docs/remote.json），有没看过的弹一个小窗（只有文字和一个链接）。
 */
@Composable
internal fun AutoUpdatePrompt() {
    val ctx = LocalContext.current
    val repo = settingsRepo() ?: return
    var found by remember { mutableStateOf<UpdateCheck.Release?>(null) }
    var notice by remember { mutableStateOf<RemoteNotice.Notice?>(null) }
    LaunchedEffect(Unit) {
        val s = repo.current
        val now = System.currentTimeMillis()
        if (UpdateCheck.autoDue(s.autoUpdateCheck, s.lastUpdateCheck, now)) {
            repo.update { it.copy(lastUpdateCheck = now) }
            val r = UpdateCheck.fetch(BuildConfig.VERSION_NAME)
            if (UpdateCheck.shouldPrompt(r, repo.current.skippedUpdateTag) && repo.current.autoUpdateCheck) {
                found = (r as UpdateCheck.Result.Newer).release
            }
        }
        if (UpdateCheck.autoDue(repo.current.autoUpdateCheck, repo.current.lastNoticeCheck, now)) {
            repo.update { it.copy(lastNoticeCheck = now) }
            val list = runCatching { RemoteNotice.fetch(repo.current.updateMirror) }.getOrDefault(emptyList())
            notice = RemoteNotice.next(list, repo.current.noticesSeen, UpdateCheck.normalize(BuildConfig.VERSION_NAME), now)
        }
    }
    val rel = found
    if (rel != null) {
        UpdateDialog(
            rel, mirror = repo.current.updateMirror, onDismiss = { found = null },
            onSkip = { repo.update { it.copy(skippedUpdateTag = rel.tag) } },
        )
        return
    }
    val n = notice ?: return
    val lang = remember { noticeLang(ctx) }
    fun seen() { repo.update { it.copy(noticesSeen = it.noticesSeen + n.id) }; notice = null }
    IrisDialog(
        onDismiss = { seen() },
        title = n.title(lang),
        actions = {
            n.url?.let { u -> IrisButton(I18n.s(R.string.b370_notice_open), { openUrl(ctx, u); seen() }, modifier = Modifier.fillMaxWidth()) }
            IrisButton(I18n.s(R.string.b370_notice_ok), { seen() }, style = if (n.url != null) IrisButtonStyle.Text else IrisButtonStyle.Primary, modifier = Modifier.fillMaxWidth())
        },
    ) {
        val body = n.body(lang)
        if (body.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            Text(body, style = IrisType.secondary, color = Iris.colors.textSecondary)
        }
    }
}
