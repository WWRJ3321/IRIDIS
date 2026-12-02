package com.iris.localai.ui.settings

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.AppSettings
import com.iris.localai.ui.components.IrisRadio
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.voice.TTS_ENGINE_LOCAL
import com.iris.localai.voice.TTS_ENGINE_SYSTEM
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisProgressBar
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SegmentedRow
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SliderRow
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.components.irisTextFieldColors
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.voice.ClonedVoice
import com.iris.localai.voice.PackState
import com.iris.localai.voice.VoicePack
import java.util.Locale

/**
 * which read-aloud voice is in force, and the settings changes for a pick (pure; unit-tested).
 * Cloned voices are spoken by ZONOS3 only (3.2.3 vc330: the old clone-only model was removed).
 */
object VoiceChoice {
    fun pickPack(s: AppSettings, packId: String): AppSettings =
        s.copy(ttsPack = packId, cloneVoiceId = "", ttsEngine = TTS_ENGINE_LOCAL)

    fun pickCustom(s: AppSettings, packId: String): AppSettings = pickPack(s, packId)

    /** 点一个克隆音色：装了 ZONOS3 → 切到 ZONOS3 并模仿它；没装则不改。 */
    fun pickCloneVoice(s: AppSettings, id: String, zonosInstalled: Boolean): AppSettings =
        if (zonosInstalled) s.copy(ttsPack = VoicePack.TTS_ZONOS3.id, zonosClone = id, cloneVoiceId = "", ttsEngine = TTS_ENGINE_LOCAL)
        else s

    /** ZONOS3 正在模仿 [s].zonosClone（选的是 ZONOS3、克隆音色还在、没用系统 TTS）。 */
    fun zonosCloneActive(s: AppSettings, voiceIds: Collection<String>, zonosActive: Boolean): Boolean =
        zonosActive && s.ttsEngine != TTS_ENGINE_SYSTEM && s.zonosClone.isNotEmpty() && s.zonosClone in voiceIds

    /**
     * 3.2.3 vc330：旧版选中的克隆音色（[AppSettings.cloneVoiceId]，靠已移除的克隆模型）——
     * 音色还在且装了 ZONOS3 就改由 ZONOS3 模仿；否则清掉，朗读回到所选模型（没有就用第一个装好的）。
     */
    fun migrateLegacyClone(s: AppSettings, cloneExists: Boolean, zonosInstalled: Boolean): AppSettings = when {
        s.cloneVoiceId.isEmpty() -> s
        cloneExists && zonosInstalled && s.ttsEngine != TTS_ENGINE_SYSTEM ->
            s.copy(ttsPack = VoicePack.TTS_ZONOS3.id, zonosClone = s.cloneVoiceId, cloneVoiceId = "")
        else -> s.copy(cloneVoiceId = "")
    }
}

/**
 * 设置 › 语音 › 克隆音色: saved voices (pick / 试听 / delete) and a new voice from a recording or an
 * audio file. Shown only with ZONOS3 installed — it is what speaks the cloned voices.
 */
@Composable
internal fun CloneVoiceSection(vm: SettingsViewModel) {
    val c = Iris.colors
    val s by vm.settings.collectAsStateWithLifecycle()
    val packs by vm.voicePacks.collectAsStateWithLifecycle()
    val voices by vm.cloneVoices.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val previewTarget by vm.previewTarget.collectAsStateWithLifecycle()
    val zonosInstalled = packs[VoicePack.TTS_ZONOS3] == PackState.Installed
    if (!zonosInstalled) return
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ClonedVoice?>(null) }
    // selected = the voice ZONOS3 really mimics (a deleted voice id no longer shows as chosen).
    val customOn = remember(s.ttsPack) { vm.activeCustomTts() } != null
    val zonosActive = !customOn && remember(packs, s.ttsPack) { vm.activePack(com.iris.localai.voice.VoiceKind.TTS) } == VoicePack.TTS_ZONOS3
    val zonosClone = VoiceChoice.zonosCloneActive(s, voices.map { it.id }, zonosActive)

    SectionTitle(I18n.s(R.string.settings_2c548f))
    SettingsGroup {
        run {
            // no 「不用克隆音色」 row — picking a model above turns the cloned voice off (VoiceChoice.pickPack).
            voices.forEachIndexed { i, v ->
                if (i > 0) Divider()
                val playing = previewTarget == v.id && preview != SettingsViewModel.Preview.Idle && preview !is SettingsViewModel.Preview.Failed
                VoiceChoiceRow(
                    title = v.name,
                    subtitle = if (previewTarget == v.id && preview is SettingsViewModel.Preview.Failed)
                        (preview as SettingsViewModel.Preview.Failed).message
                    else String.format(Locale.US, I18n.s(R.string.settings_56de7d), v.durationMs / 1000f) + v.text,
                    selected = zonosClone && s.zonosClone == v.id,
                    onSelect = { vm.useCloneVoice(v.id) },
                ) {
                    if (playing && preview == SettingsViewModel.Preview.Loading) TypingDots(Modifier.padding(horizontal = IrisDimens.space8))
                    else PressableIcon(
                        if (playing) Icons.Outlined.StopCircle else Icons.Outlined.PlayArrow, if (playing) I18n.s(R.string.service_095e93) else I18n.s(R.string.settings_f4a352),
                        iconSize = 22.dp, tint = c.text,
                    ) { vm.previewVoice(v) }
                    PressableIcon(Icons.Outlined.DeleteOutline, I18n.s(R.string.chat_2f4aad), iconSize = IrisDimens.space20, tint = c.textSecondary) { deleting = v }
                }
            }
            if (voices.isNotEmpty()) Divider()
            SettingsRow(I18n.s(R.string.settings_fc271e), subtitle = I18n.s(R.string.settings_4d9193), titleColor = c.accent, onClick = { creating = true })
        }
    }

    if (creating) CloneDialog(vm, onClose = { creating = false; vm.discardCloneDraft() }, onSaved = { creating = false })
    deleting?.let { v ->
        ConfirmDialog(
            title = I18n.s(R.string.settings_77062e, v.name), message = I18n.s(R.string.settings_61763a), confirmText = I18n.s(R.string.chat_2f4aad),
            onConfirm = { vm.deleteClone(v.id) }, onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun VoiceChoiceRow(
    title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = Iris.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(start = IrisDimens.space4, end = IrisDimens.space4, top = IrisDimens.space6, bottom = IrisDimens.space6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IrisRadio(selected)
        Column(Modifier.weight(1f)) {
            Text(title, style = IrisType.rowStrong, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = IrisType.caption, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
private fun CloneDialog(vm: SettingsViewModel, onClose: () -> Unit, onSaved: () -> Unit) {
    val c = Iris.colors
    val context = LocalContext.current
    val draft by vm.cloneDraft.collectAsStateWithLifecycle()
    val voices by vm.cloneVoices.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var textFor by remember { mutableStateOf<Any?>(null) }
    val ready = draft as? SettingsViewModel.CloneDraft.Ready
    // Fill the transcript once per new clip; the user's edits are kept afterwards.
    if (ready != null && textFor !== ready) { textFor = ready; text = ready.text }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.startCloneRecording() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importCloneAudio) }

    IrisDialog(
        onDismiss = onClose,
        title = I18n.s(R.string.settings_fc271e),
        confirmText = I18n.s(R.string.settings_e8ba81),
        confirmEnabled = ready != null && text.isNotBlank(),
        onConfirm = {
            vm.saveClone(name.ifBlank { I18n.s(R.string.settings_8c687c, voices.size + 1) }, text)
            onSaved()
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(IrisSpace.S)) {
            Text(
                I18n.s(R.string.settings_d2e526),
                style = IrisType.secondary, color = c.textSecondary,
            )
            when (val d = draft) {
                is SettingsViewModel.CloneDraft.Recording -> {
                    Text(String.format(Locale.US, I18n.s(R.string.settings_479b73), d.seconds), style = IrisType.rowStrong, color = c.text)
                    IrisProgressBar(progress = (d.seconds / 15f).coerceIn(0f, 1f))
                    IrisButton(I18n.s(R.string.settings_2d6864), vm::stopCloneRecording, icon = Icons.Outlined.StopCircle, modifier = Modifier.fillMaxWidth())
                }
                is SettingsViewModel.CloneDraft.Processing -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TypingDots(); Spacer(Modifier.width(IrisDimens.space8))
                        Text(d.message, style = IrisType.secondary, color = c.text)
                    }
                }
                else -> {
                    if (d is SettingsViewModel.CloneDraft.Failed) Text(d.message, style = IrisType.secondary, color = c.danger)
                    Row(horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                        IrisButton(
                            if (ready != null) I18n.s(R.string.settings_385595) else I18n.s(R.string.settings_beacda), {
                                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.startCloneRecording()
                                else mic.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            icon = Icons.Outlined.Mic, style = if (ready != null) IrisButtonStyle.Outline else IrisButtonStyle.Primary,
                            modifier = Modifier.weight(1f),
                        )
                        IrisButton(
                            I18n.s(R.string.settings_71f07b), { pick.launch(arrayOf("audio/*")) }, icon = Icons.Outlined.AudioFile,
                            style = IrisButtonStyle.Outline, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (ready != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(String.format(Locale.US, I18n.s(R.string.settings_d8a081), ready.seconds), style = IrisType.rowStrong, color = c.text, modifier = Modifier.weight(1f))
                    IrisButton(I18n.s(R.string.settings_ab387f), vm::playDraft, icon = Icons.Outlined.PlayArrow, style = IrisButtonStyle.Text, compact = true)
                }
                ready.note?.let { Text(it, style = IrisType.caption, color = c.textTertiary) }
                OutlinedTextField(
                    text, { text = it }, label = { Text(I18n.s(R.string.settings_3e3f34)) },
                    textStyle = IrisType.body.copy(color = c.text), shape = IrisRadius.mediumShape, colors = irisTextFieldColors(),
                    minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(I18n.s(R.string.settings_05e288), style = IrisType.caption) },
                )
                OutlinedTextField(
                    name, { name = it.take(20) }, label = { Text(I18n.s(R.string.settings_2682ee)) }, singleLine = true,
                    placeholder = { Text(I18n.s(R.string.settings_8c687c, voices.size + 1)) },
                    textStyle = IrisType.body.copy(color = c.text), shape = IrisRadius.mediumShape, colors = irisTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(IrisDimens.space2))
        }
    }
}
