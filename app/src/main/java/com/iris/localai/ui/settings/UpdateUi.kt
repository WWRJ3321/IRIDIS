package com.iris.localai.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.iris.localai.BuildConfig
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.data.SettingsRepository
import com.iris.localai.data.UpdateCheck
import com.iris.localai.ui.components.Chevron
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SwitchRow
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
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

/** 关于页：「检查更新」+「自动检查更新」开关。 */
@Composable
internal fun AboutUpdateSection() {
    val ctx = LocalContext.current
    val repo = settingsRepo() ?: return
    val s by repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    val newer = ((state as? UpdateUiState.Done)?.result as? UpdateCheck.Result.Newer)?.release
    val subtitle = when (val st = state) {
        UpdateUiState.Idle -> I18n.s(R.string.u330_check_sub)
        UpdateUiState.Checking -> I18n.s(R.string.u330_checking)
        is UpdateUiState.Done -> when (val r = st.result) {
            UpdateCheck.Result.UpToDate -> I18n.s(R.string.u330_latest)
            is UpdateCheck.Result.Newer -> I18n.s(R.string.u330_new_sub, r.release.version)
            is UpdateCheck.Result.Failed -> I18n.s(R.string.u330_failed)
        }
    }
    SectionTitle(I18n.s(R.string.u330_check))
    SettingsGroup {
        SettingsRow(
            I18n.s(R.string.u330_check), subtitle = subtitle,
            subtitleColor = if (newer != null) Iris.colors.accent else Iris.colors.textTertiary,
            onClick = {
                when {
                    state == UpdateUiState.Checking -> Unit
                    newer != null -> openUrl(ctx, newer.url)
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
    }
}

/**
 * 启动时自动检查（每 24 小时最多一次，后台、失败不出声）；发现没被忽略的新版本弹一个小窗：
 * 去下载 / 忽略此版本 / 稍后。
 */
@Composable
internal fun AutoUpdatePrompt() {
    val ctx = LocalContext.current
    val repo = settingsRepo() ?: return
    var found by remember { mutableStateOf<UpdateCheck.Release?>(null) }
    LaunchedEffect(Unit) {
        val s = repo.current
        val now = System.currentTimeMillis()
        if (!UpdateCheck.autoDue(s.autoUpdateCheck, s.lastUpdateCheck, now)) return@LaunchedEffect
        repo.update { it.copy(lastUpdateCheck = now) }
        val r = UpdateCheck.fetch(BuildConfig.VERSION_NAME)
        if (UpdateCheck.shouldPrompt(r, repo.current.skippedUpdateTag) && repo.current.autoUpdateCheck) {
            found = (r as UpdateCheck.Result.Newer).release
        }
    }
    val rel = found ?: return
    IrisDialog(
        onDismiss = { found = null },
        title = I18n.s(R.string.u330_new, rel.version),
        actions = {
            IrisButton(I18n.s(R.string.u330_download), { openUrl(ctx, rel.url); found = null }, modifier = Modifier.fillMaxWidth())
            IrisButton(I18n.s(R.string.u330_skip), {
                repo.update { it.copy(skippedUpdateTag = rel.tag) }; found = null
            }, style = IrisButtonStyle.Tonal, modifier = Modifier.fillMaxWidth())
            IrisButton(I18n.s(R.string.u330_later), { found = null }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(I18n.s(R.string.u330_dialog_body), style = IrisType.secondary, color = Iris.colors.textSecondary)
        }
    }
}
