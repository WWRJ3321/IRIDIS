package com.iris.localai.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.engine.remote.RemoteHttp
import com.iris.localai.engine.remote.RemotePresets
import com.iris.localai.engine.remote.RemoteProvider
import com.iris.localai.engine.remote.RemoteProviders
import com.iris.localai.engine.remote.RemoteUrls
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.GroupFootnote
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.IrisSheet
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SheetHeader
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.components.irisTextFieldColors
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.launch
import com.iris.localai.ui.icons.IrisIcons

/** 3.3.6：设置 › 外部模型——OpenAI 兼容的在线模型（地址 + 密钥 + 模型名）。 */
@Composable
fun RemoteModelsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as IrisApp).container.remote }
    val providers by store.providers.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<RemoteProvider?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<RemoteProvider?>(null) }
    val c = Iris.colors

    SubpageScaffold(I18n.s(R.string.rm336_title), onBack) {
        ScrollBody {
            Spacer(Modifier.height(IrisDimens.space8))
            IrisButton(I18n.s(R.string.rm336_add), { adding = true }, icon = IrisIcons.Plus, modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.groupGutter))
            if (providers.isEmpty()) {
                Text(I18n.s(R.string.rm336_empty), style = IrisType.secondary, color = c.textTertiary, modifier = Modifier.padding(horizontal = IrisDimens.groupGutter + IrisDimens.rowPadding, vertical = IrisDimens.space16))
            }
            providers.forEach { p ->
                SectionTitle(p.name)
                SettingsGroup {
                    SettingsRow(
                        p.models.joinToString("、").ifEmpty { I18n.s(R.string.rm336_no_models) },
                        subtitle = RemoteUrls.normalizeBase(p.baseUrl), subtitleMaxLines = 1,
                        onClick = { editing = p },
                    )
                    Divider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding, vertical = IrisDimens.space8), horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                        IrisButton(I18n.s(R.string.agent_95b351), { editing = p }, style = IrisButtonStyle.Tonal, compact = true, modifier = Modifier.weight(1f))
                        IrisButton(I18n.s(R.string.chat_2f4aad), { deleting = p }, style = IrisButtonStyle.Tonal, compact = true, destructive = true, modifier = Modifier.weight(1f))
                    }
                }
            }
            GroupFootnote(I18n.s(R.string.rm336_note))
            Spacer(Modifier.height(IrisDimens.space16))
        }
    }

    if (adding || editing != null) {
        RemoteEditSheet(editing, store, onDone = { adding = false; editing = null })
    }
    deleting?.let { p ->
        ConfirmDialog(I18n.s(R.string.rm336_delete_q, p.name), I18n.s(R.string.rm336_delete_msg), I18n.s(R.string.chat_2f4aad),
            onConfirm = { store.delete(p.id) }, onDismiss = { deleting = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteEditSheet(orig: RemoteProvider?, store: RemoteProviders, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val c = Iris.colors
    var name by remember { mutableStateOf(orig?.name.orEmpty()) }
    var base by remember { mutableStateOf(orig?.baseUrl.orEmpty()) }
    // 编辑时不把已存密钥放回输入框；留空 = 不改
    var key by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(orig?.models.orEmpty()) }
    var typed by remember { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var fetched by remember { mutableStateOf<List<String>?>(null) }
    val preset = RemotePresets.ALL.firstOrNull { RemoteUrls.normalizeBase(it.baseUrl).equals(RemoteUrls.normalizeBase(base), true) }
    val baseOk = RemoteUrls.valid(base)
    // Beta7：编辑时换了服务主机 → 不沿用原来的密钥，提示重新确认模型和密钥
    fun hostOf(u: String) = runCatching { java.net.URI(RemoteUrls.normalizeBase(u)).host?.lowercase() }.getOrNull()
    val hostChanged = orig != null && baseOk && hostOf(base) != hostOf(orig.baseUrl)
    var dupHint by remember { mutableStateOf(false) }
    val fieldMod = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space6)

    fun addTyped() {
        val t = typed.trim()
        if (t.isNotEmpty() && t in models) { dupHint = true; return }
        if (t.isNotEmpty()) models = models + t
        typed = ""
    }

    IrisSheet(onDismiss = onDone) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = IrisDimens.space4)) {
            SheetHeader(if (orig == null) I18n.s(R.string.rm336_add_title) else I18n.s(R.string.rm336_edit_title))
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space4),
                horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8),
            ) {
                RemotePresets.ALL.forEach { pr ->
                    RemotePill(pr.name, preset == pr) {
                        val oldPresetName = preset?.name
                        base = pr.baseUrl
                        if (name.isBlank() || name == oldPresetName || RemotePresets.ALL.any { it.name == name }) name = pr.name
                        fetched = null; fetchError = null
                    }
                }
                // Beta7：空表单时「自定义」就是选中的
                RemotePill(I18n.s(R.string.rm336_custom), preset == null) {
                    if (preset != null) { base = ""; if (name == preset.name) name = "" }
                }
            }
            OutlinedTextField(name, { name = it }, modifier = fieldMod, singleLine = true, label = { Text(I18n.s(R.string.b701_rm_name)) }, shape = IrisRadius.mediumShape, colors = irisTextFieldColors())
            OutlinedTextField(base, { base = it }, modifier = fieldMod, singleLine = true, label = { Text(I18n.s(R.string.b701_rm_base)) },
                isError = base.isNotBlank() && !baseOk,
                supportingText = if (base.isNotBlank() && !baseOk) { { Text(I18n.s(R.string.b701_rm_base_bad)) } } else null,
                placeholder = { Text("https://api.deepseek.com/v1") }, shape = IrisRadius.mediumShape, colors = irisTextFieldColors())
            if (RemoteUrls.insecure(base)) Text(I18n.s(R.string.rm336_http_warn), style = IrisType.secondary, color = c.danger, modifier = Modifier.padding(horizontal = IrisDimens.space16))
            OutlinedTextField(key, { key = it }, modifier = fieldMod, singleLine = true, label = { Text(I18n.s(R.string.b701_rm_key)) },
                supportingText = if (orig != null && !hostChanged) { { Text(I18n.s(R.string.rm336_key_keep)) } } else null,
                visualTransformation = PasswordVisualTransformation(), shape = IrisRadius.mediumShape, colors = irisTextFieldColors())
            if (hostChanged) Text(I18n.s(R.string.b701_rm_host_changed), style = IrisType.secondary, color = c.warning,
                modifier = Modifier.padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space4))
            // 模型：已选的点一下去掉；手填「加入」或「获取列表」挑
            Text(I18n.s(R.string.b701_rm_models), style = IrisType.caption, color = c.textSecondary,
                modifier = Modifier.padding(start = IrisDimens.space16, end = IrisDimens.space16, top = IrisDimens.space12))
            if (models.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space6),
                    horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8),
                ) {
                    models.forEach { m -> RemotePill("$m  ×", true, desc = I18n.s(R.string.b701_rm_remove, m)) { models = models - m } }
                }
            }
            Row(fieldMod, verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(typed, { typed = it; dupHint = false }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(I18n.s(R.string.rm336_model)) },
                    supportingText = if (dupHint) { { Text(I18n.s(R.string.b701_rm_dup)) } } else null,
                    shape = IrisRadius.mediumShape, colors = irisTextFieldColors())
                Spacer(Modifier.size(IrisDimens.space8))
                IrisButton(I18n.s(R.string.b701_rm_add), { addTyped() }, style = IrisButtonStyle.Tonal, compact = true, enabled = typed.isNotBlank())
            }
            IrisButton(
                if (fetching) I18n.s(R.string.rm336_fetching) else I18n.s(R.string.rm336_fetch),
                {
                    fetching = true; fetchError = null
                    val k = key.trim().ifEmpty { if (hostChanged) "" else orig?.let { store.key(it.id) }.orEmpty() }
                    val asked = base
                    scope.launch {
                        val r = runCatching { RemoteHttp.fetchModels(asked, k) }
                        fetching = false
                        // Beta7：请求期间改了地址 → 丢掉这次（迟到的）结果
                        if (asked != base) return@launch
                        r.onSuccess { if (it.isEmpty()) fetchError = I18n.s(R.string.rm336_fetch_none) else fetched = it }
                            .onFailure { fetchError = it.message ?: I18n.s(R.string.rm336_err_other) }
                    }
                },
                style = IrisButtonStyle.Tonal, enabled = baseOk && !fetching,
                modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space4),
            )
            fetchError?.let { Text(it, style = IrisType.secondary, color = c.danger, modifier = Modifier.padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space4)) }
            Spacer(Modifier.height(IrisDimens.space8))
            IrisButton(I18n.s(R.string.rm336_save), {
                addTyped()
                val id = orig?.id ?: RemoteProviders.newId()
                val n = name.trim().ifEmpty { runCatching { java.net.URI(RemoteUrls.normalizeBase(base)).host }.getOrNull() ?: "API" }
                store.upsert(RemoteProvider(id, n, RemoteUrls.normalizeBase(base), models), key.trim().takeIf { it.isNotEmpty() || orig == null || hostChanged })
                onDone()
            }, enabled = baseOk && (models.isNotEmpty() || typed.isNotBlank()), modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16))
            // Beta7：保存为什么点不了，直接写在按钮下面
            val why = when { !baseOk -> I18n.s(R.string.b701_rm_need_base); models.isEmpty() && typed.isBlank() -> I18n.s(R.string.b701_rm_need_model); else -> null }
            why?.let { Text(it, style = IrisType.caption, color = c.textTertiary, modifier = Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space16, vertical = IrisDimens.space6),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            Spacer(Modifier.height(IrisDimens.space8))
        }
    }

    fetched?.let { list ->
        var picked by remember(list) { mutableStateOf(models.toSet()) }
        IrisDialog(
            onDismiss = { fetched = null }, title = I18n.s(R.string.rm336_pick),
            confirmText = I18n.s(R.string.b701_rm_apply, picked.size),
            onConfirm = {
                // 保留列表里没有的手填模型，按列表顺序加上勾选的
                models = models.filter { it !in list || it in picked } + list.filter { it in picked && it !in models }
                fetched = null
            },
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                list.forEach { m ->
                    val on = m in picked
                    Row(
                        Modifier.fillMaxWidth().clip(IrisRadius.mediumShape).clickable { picked = if (on) picked - m else picked + m }
                            .padding(horizontal = IrisDimens.space8, vertical = IrisDimens.space8),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(m, style = IrisType.body, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Box(Modifier.size(18.dp)) { if (on) Icon(IrisIcons.Check, null, tint = c.accent, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemotePill(text: String, selected: Boolean, desc: String? = null, onClick: () -> Unit) {
    // Beta7：和全 App 一样用共享芯片（44 dp 可点、带选中语义）
    com.iris.localai.ui.components.IrisChip(text, selected = selected, onClick = onClick,
        modifier = if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier)
}
