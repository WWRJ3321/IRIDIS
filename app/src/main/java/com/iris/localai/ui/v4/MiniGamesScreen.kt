package com.iris.localai.ui.v4

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iris.localai.I18n
import com.iris.localai.IrisApp
import com.iris.localai.R
import com.iris.localai.data.ModelFormat
import com.iris.localai.engine.GenEvent
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.Requester
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.GroupFootnote
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.components.irisTextFieldColors
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.markdown.SandboxGameView
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 4.0.0 Beta4 工坊 › 小游戏：生成、保存、改、玩。 */
class MiniGamesViewModel(app: Application) : AndroidViewModel(app) {
    private val engine = (app as IrisApp).container.engine
    private val store = MiniGameStore(File(app.filesDir, MiniGames.DIR))

    data class Ui(
        val games: List<MiniGames.Meta> = emptyList(),
        val generating: Boolean = false,
        val continuing: Boolean = false,
        val chars: Int = 0,
        val message: String? = null,
        /** 正在玩的 HTML（null = 列表页）。 */
        val playing: String? = null,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()
    private var job: Job? = null

    init { refresh() }

    fun modelName(): String? = engine.readyModel?.displayName
    /** 已加载的模型偏小（< 4B 或文件 < 2.5 GB），外部模型不算。 */
    fun modelSmall(): Boolean = engine.readyModel?.let { MiniGames.isSmall(it.displayName + " " + it.fileName, it.sizeBytes, it.format == ModelFormat.REMOTE) } ?: false

    fun refresh() = viewModelScope.launch {
        val l = withContext(Dispatchers.IO) { runCatching { store.list() }.getOrDefault(emptyList()) }
        _ui.update { it.copy(games = l) }
    }

    fun dismissMessage() = _ui.update { it.copy(message = null) }

    fun play(id: String) = viewModelScope.launch {
        val h = withContext(Dispatchers.IO) { store.read(id) } ?: return@launch
        _ui.update { it.copy(playing = h) }
    }

    fun playSample(name: String) = viewModelScope.launch {
        val h = withContext(Dispatchers.IO) {
            runCatching { getApplication<Application>().assets.open(MiniGames.ASSET_DIR + "/" + name).bufferedReader().use { it.readText() } }.getOrNull()
        } ?: return@launch
        _ui.update { it.copy(playing = h) }
    }

    fun stopPlaying() = _ui.update { it.copy(playing = null) }

    fun rename(id: String, title: String) = viewModelScope.launch { withContext(Dispatchers.IO) { store.rename(id, title) }; refresh() }
    fun delete(id: String) = viewModelScope.launch { withContext(Dispatchers.IO) { store.delete(id) }; refresh() }

    fun cancel() { job?.cancel(); job = null; _ui.update { it.copy(generating = false, continuing = false) } }

    /** 新游戏：[desc] 一句话描述。 */
    fun generate(desc: String) = start(desc, listOf(PromptMessage(PromptMessage.USER, MiniGames.userPrompt(desc))), replaceId = null)

    /** 「让它改一下」：旧代码 + 修改要求，结果覆盖原游戏。 */
    fun revise(meta: MiniGames.Meta, change: String) = viewModelScope.launch {
        val old = withContext(Dispatchers.IO) { store.read(meta.id) } ?: return@launch
        start(meta.prompt.ifBlank { meta.title }, listOf(PromptMessage(PromptMessage.USER, MiniGames.revisePrompt(old, change))), replaceId = meta.id, keepTitle = meta.title)
    }

    private fun start(prompt: String, turn: List<PromptMessage>, replaceId: String?, keepTitle: String? = null) {
        if (_ui.value.generating) return
        if (engine.readyModel == null) { _ui.update { it.copy(message = I18n.s(R.string.b404_mg_no_model)) }; return }
        if (engine.busy.value != null) { _ui.update { it.copy(message = I18n.s(R.string.b404_mg_busy)) }; return }
        _ui.update { it.copy(generating = true, continuing = false, chars = 0, message = null) }
        job = viewModelScope.launch {
            // 引擎报的错（Done 带 error）记下来，失败时告诉用户
            val errs = mutableListOf<String>()
            val result = runCatching {
                val sys = PromptMessage(PromptMessage.SYSTEM, MiniGames.SYSTEM)
                val first = genOnce(listOf(sys) + turn, 0, errs)
                var html = MiniGames.extractHtml(first)
                if (!MiniGames.isComplete(html) && MiniGames.looksPlayable(html)) {
                    // 没写到 </html>：把写了的部分作为助手回复，再让它接着写一次
                    _ui.update { it.copy(continuing = true) }
                    val more = genOnce(listOf(sys) + turn + PromptMessage(PromptMessage.ASSISTANT, html) + PromptMessage(PromptMessage.USER, MiniGames.CONTINUE), html.length, errs)
                    html = MiniGames.merge(html, more)
                }
                html
            }
            val html = result.getOrNull()
            // 没写完整（没到 </html>）不保存，免得存下白屏的半截游戏
            if (html == null || !MiniGames.canSave(html)) {
                if (result.exceptionOrNull() is kotlinx.coroutines.CancellationException) return@launch
                val why = MiniGames.failReason(html, errs.lastOrNull() ?: result.exceptionOrNull()?.message)
                val msg = when (why) {
                    MiniGames.Fail.ERROR -> I18n.s(R.string.b710_mg_fail_why, errs.lastOrNull() ?: result.exceptionOrNull()?.message.orEmpty())
                    MiniGames.Fail.INCOMPLETE -> I18n.s(R.string.b710_mg_incomplete)
                    else -> I18n.s(R.string.b404_mg_fail)
                }
                _ui.update { it.copy(generating = false, continuing = false, message = msg) }
                return@launch
            }
            val title = keepTitle ?: MiniGames.titleFor(html, prompt, I18n.s(R.string.b404_mg_untitled))
            withContext(Dispatchers.IO) { store.save(html, title, prompt, System.currentTimeMillis(), replaceId) }
            refresh()
            _ui.update { it.copy(generating = false, continuing = false, message = I18n.s(R.string.b404_mg_saved), playing = html) }
        }
    }

    /** 一次生成（不思考），流式更新字数；[base] = 之前已写的字数。 */
    private suspend fun genOnce(messages: List<PromptMessage>, base: Int, errs: MutableList<String>): String {
        val s0 = engine.samplingFor(true)
        val sampling = s0.copy(maxNewTokens = s0.maxNewTokens.coerceAtLeast(MiniGames.MIN_NEW_TOKENS), contextShift = false)
        val sb = StringBuilder()
        engine.generate(messages, sampling, Requester.CHAT).collect { ev ->
            if (ev is GenEvent.Piece) { sb.append(ev.text); _ui.update { it.copy(chars = base + sb.length) } }
            else if (ev is GenEvent.Done) { val e = ev.error; if (!e.isNullOrBlank()) errs.add(e) }
        }
        return sb.toString()
    }

    override fun onCleared() { job?.cancel() }
}

@Composable
fun MiniGamesScreen(onBack: () -> Unit, vm: MiniGamesViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Iris.colors
    // 4000043：这个 ViewModel 跟整个界面同寿命——每次进来重读「我的游戏」（聊天里刚存的也在），
    // 离开时收起正在玩的那个，下次进来不会停在旧游戏上。
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refresh() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.stopPlaying() } }
    val playing = ui.playing
    if (playing != null) {
        // 全屏玩：返回键 / 关闭回到列表
        BackHandler { vm.stopPlaying() }
        Column(Modifier.fillMaxSize().background(c.background).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.space4), verticalAlignment = Alignment.CenterVertically) {
                PressableIcon(IrisIcons.Close, I18n.s(R.string.ui_b15d91), tint = c.text, onClick = { vm.stopPlaying() })
                Text(I18n.s(R.string.b404_mg), style = IrisType.body, color = c.text)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { SandboxGameView(playing, Modifier.fillMaxSize(), onGone = { vm.stopPlaying() }) }
        }
        return
    }
    var desc by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<MiniGames.Meta?>(null) }
    var deleting by remember { mutableStateOf<MiniGames.Meta?>(null) }
    var revising by remember { mutableStateOf<MiniGames.Meta?>(null) }
    var actionsFor by remember { mutableStateOf<MiniGames.Meta?>(null) }
    val model = remember(ui.generating) { vm.modelName() }
    val small = remember(ui.generating) { vm.modelSmall() }
    SubpageScaffold(I18n.s(R.string.b404_mg), onBack) {
        ScrollBody {
            Spacer(Modifier.height(IrisDimens.space8))
            Column(Modifier.fillMaxWidth().padding(horizontal = IrisDimens.groupGutter), verticalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                OutlinedTextField(
                    desc, { desc = it }, enabled = !ui.generating, minLines = 2, maxLines = 4,
                    textStyle = IrisType.body.copy(color = c.text),
                    placeholder = { Text(I18n.s(R.string.b404_mg_hint), style = IrisType.body, color = c.textTertiary) },
                    colors = irisTextFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(IrisDimens.space8)) {
                    if (ui.generating) {
                        IrisButton(I18n.s(R.string.b404_mg_stop), { vm.cancel() }, style = IrisButtonStyle.Tonal, compact = true)
                        Text(I18n.s(if (ui.continuing) R.string.b404_mg_continuing else R.string.b404_mg_writing, ui.chars), style = IrisType.secondary, color = c.textSecondary)
                    } else {
                        IrisButton(I18n.s(R.string.b404_mg_make), { if (desc.isNotBlank()) vm.generate(desc) }, enabled = desc.isNotBlank(), compact = true, icon = IrisIcons.Spark)
                    }
                }
                ui.message?.let { Text(it, style = IrisType.secondary, color = c.textSecondary) }
            }
            GroupFootnote(when {
                model == null -> I18n.s(R.string.b404_mg_no_model)
                small -> I18n.s(R.string.b404_mg_small, model)
                else -> I18n.s(R.string.b404_mg_using, model)
            })
            SectionTitle(I18n.s(R.string.b404_mg_mine))
            SettingsGroup {
                if (ui.games.isEmpty()) SettingsRow(I18n.s(R.string.b404_mg_empty), icon = IrisIcons.Info)
                ui.games.forEachIndexed { i, g ->
                    if (i > 0) Divider()
                    SettingsRow(g.title, subtitle = g.prompt.ifBlank { null }, subtitleMaxLines = 1, icon = IrisIcons.Spark,
                        onClick = { vm.play(g.id) },
                        trailing = { PressableIcon(IrisIcons.More, I18n.s(R.string.b404_mg_more), tint = c.textTertiary) { actionsFor = g } })
                }
            }
            SectionTitle(I18n.s(R.string.b404_mg_samples))
            SettingsGroup {
                listOf(R.string.b404_mg_s1, R.string.b404_mg_s2, R.string.b404_mg_s3).zip(MiniGames.SAMPLES).forEachIndexed { i, (t, file) ->
                    if (i > 0) Divider()
                    SettingsRow(I18n.s(t), subtitle = I18n.s(R.string.b404_mg_sample_sub), icon = IrisIcons.Game, onClick = { vm.playSample(file) })
                }
            }
            GroupFootnote(I18n.s(R.string.b404_mg_note))
            Spacer(Modifier.height(IrisDimens.space16))
        }
    }

    actionsFor?.let { g ->
        IrisDialog(onDismiss = { actionsFor = null }, title = g.title, actions = {
            IrisButton(I18n.s(R.string.b404_mg_play), { actionsFor = null; vm.play(g.id) }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
            IrisButton(I18n.s(R.string.b404_mg_revise), { actionsFor = null; revising = g }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
            IrisButton(I18n.s(R.string.b404_mg_rename), { actionsFor = null; renaming = g }, style = IrisButtonStyle.Text, modifier = Modifier.fillMaxWidth())
            IrisButton(I18n.s(R.string.b404_mg_delete), { actionsFor = null; deleting = g }, style = IrisButtonStyle.Text, destructive = true, modifier = Modifier.fillMaxWidth())
        })
    }
    renaming?.let { g ->
        var t by remember(g.id) { mutableStateOf(g.title) }
        IrisDialog(onDismiss = { renaming = null }, title = I18n.s(R.string.b404_mg_rename), confirmText = I18n.s(R.string.b404_mg_ok),
            onConfirm = { vm.rename(g.id, t); renaming = null }, confirmEnabled = t.isNotBlank()) {
            OutlinedTextField(t, { t = it }, singleLine = true, textStyle = IrisType.body.copy(color = c.text), colors = irisTextFieldColors(), modifier = Modifier.fillMaxWidth())
        }
    }
    revising?.let { g ->
        var t by remember(g.id) { mutableStateOf("") }
        IrisDialog(onDismiss = { revising = null }, title = I18n.s(R.string.b404_mg_revise), confirmText = I18n.s(R.string.b404_mg_make),
            onConfirm = { vm.revise(g, t); revising = null }, confirmEnabled = t.isNotBlank()) {
            OutlinedTextField(t, { t = it }, minLines = 2, maxLines = 4, textStyle = IrisType.body.copy(color = c.text),
                placeholder = { Text(I18n.s(R.string.b404_mg_revise_hint), style = IrisType.body, color = c.textTertiary) },
                colors = irisTextFieldColors(), modifier = Modifier.fillMaxWidth())
        }
    }
    deleting?.let { g ->
        IrisDialog(onDismiss = { deleting = null }, title = I18n.s(R.string.b404_mg_del_confirm, g.title), confirmText = I18n.s(R.string.b404_mg_delete),
            onConfirm = { vm.delete(g.id); deleting = null }, destructive = true)
    }
}
