package com.iris.localai.ui.models

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.AppContainer
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.LocalModel
import com.iris.localai.engine.Backend
import com.iris.localai.engine.BackendCapabilities
import com.iris.localai.engine.EngineException
import com.iris.localai.engine.EngineState
import com.iris.localai.engine.SpeedTuneMath
import com.iris.localai.engine.SpeedTuneMath.Combo
import com.iris.localai.engine.SpeedTuneMath.Row as TuneRow
import com.iris.localai.engine.SpeedTuneMath.Skip
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.TypingDots
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 3.4.0「测最快配置」的执行者：依次换后端 / 批大小重新加载、换线程数测速；内存不足或加载不上的组合跳过。
 * 测完把模型设置恢复原样（用户点「应用」才写入最快组合）。可随时取消。
 */
object SpeedTuner {
    sealed interface State {
        data object Idle : State
        data class Confirm(val modelId: String) : State
        data class Running(val modelId: String, val done: Int, val total: Int, val now: String, val rows: List<TuneRow>) : State
        data class Done(val modelId: String, val rows: List<TuneRow>) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var job: Job? = null
    val running: Boolean get() = job?.isActive == true

    fun ask(model: LocalModel) { if (!running) _state.value = State.Confirm(model.id) }
    fun dismiss() { if (!running || _state.value is State.Done) _state.value = State.Idle }

    fun cancel(container: AppContainer) {
        job?.cancel()
        container.engine.cancelBenchmark()
    }

    fun label(c: Combo): String = buildString {
        append(c.backend.label)
        if (c.threads > 0) append(" · ").append(I18n.s(R.string.v340_tune_threads, c.threads))
        if (c.batch > 0) append(" · ").append(I18n.s(R.string.v340_tune_batch, c.batch))
    }

    fun start(container: AppContainer, model: LocalModel) {
        if (running) return
        val engine = container.engine
        val repo = container.modelConfigs
        job = container.scope.launch {
            val original = repo.get(model.id)
            val prev = engine.readyModel
            // 3.4.4：测试组合会临时写进设置；先留标记，进程在测速中被杀时下次启动写回原设置。
            repo.beginTune(model.id)
            val rows = ArrayList<TuneRow>()
            // 3.4.5（I-018）：结果框等恢复原设置、重新加载完再弹，避免恢复期间「关闭 / 应用」无效。
            var result: State = State.Idle
            var total = 0
            try {
                val options = engine.backendOptions(model).filter { it.available }.map { it.backend }
                val backends = SpeedTuneMath.backends(options, engine.crashMemory.crashed(model.id))
                val cores = Runtime.getRuntime().availableProcessors()
                val threadList = SpeedTuneMath.threadCandidates(engine.threadPolicy.performanceCores, cores)
                fun feats(b: Backend) = BackendCapabilities.features(model.format, model.fileName, b, engine.engineFor(model, backend = b))
                fun threadsFor(b: Backend) = if (b == Backend.CPU && feats(b).liveThreads) threadList else listOf(0)
                fun batchesFor(b: Backend) = if (b != Backend.NPU && feats(b).batchSize) SpeedTuneMath.BATCHES else emptyList()
                total = SpeedTuneMath.steps(backends, { threadsFor(it).size }, { batchesFor(it).size })
                var done = 0
                fun progress(now: Combo) { _state.value = State.Running(model.id, done, total, label(now), rows.toList()) }

                /** 按 [b] / [batch] 重新加载；成功 → null，否则跳过原因。 */
                suspend fun loadWith(b: Backend, batch: Int): Skip? = try {
                    if (lowMemory(container)) Skip.MEMORY else {
                        repo.update(model.id) { original.copy(backend = b.name, batchSize = if (batch > 0) batch else original.batchSize) }
                        if (engine.readyModel?.path == model.path) engine.reload() else engine.load(model)
                        when (val st = engine.state.value) {
                            is EngineState.Ready -> if (st.model.path == model.path && st.details.activeBackend == b) null else Skip.UNAVAILABLE
                            is EngineState.Failed -> if (SpeedTuneMath.looksLikeMemory(st.message)) Skip.MEMORY else Skip.FAILED
                            else -> Skip.FAILED
                        }
                    }
                } catch (e: OutOfMemoryError) { Skip.MEMORY }

                suspend fun measure(combo: Combo): TuneRow = try {
                    val r = engine.benchOnce(combo.threads)
                    if (r == null) TuneRow(combo, skip = Skip.FAILED) else TuneRow(combo, r.prefillTps, r.decodeTps)
                } catch (e: OutOfMemoryError) { TuneRow(combo, skip = Skip.MEMORY) }
                catch (e: EngineException) { TuneRow(combo, skip = if (SpeedTuneMath.looksLikeMemory(e.message)) Skip.MEMORY else Skip.FAILED) }

                for (b in backends) {
                    val threads = threadsFor(b)
                    progress(Combo(b))
                    val skip = loadWith(b, 0)
                    if (skip != null) {
                        rows += TuneRow(Combo(b), skip = skip)
                        done += threads.size + batchesFor(b).size
                        continue
                    }
                    for (t in threads) {
                        val combo = Combo(b, threads = t)
                        progress(combo)
                        rows += measure(combo); done++
                    }
                    val bestT = SpeedTuneMath.bestThreads(rows, b)
                    for (n in batchesFor(b)) {
                        val combo = Combo(b, threads = bestT, batch = n)
                        progress(combo)
                        val s = loadWith(b, n)
                        rows += if (s != null) TuneRow(combo, skip = s) else measure(combo)
                        done++
                    }
                }
                result = State.Done(model.id, rows.toList())
            } catch (e: kotlinx.coroutines.CancellationException) {
                result = if (rows.isEmpty()) State.Idle else State.Done(model.id, rows.toList())
                throw e
            } catch (t: Throwable) {
                result = State.Done(model.id, rows.toList())
            } finally {
                // 恢复原设置与原来加载的模型（应用最快组合由用户决定）
                withContext(NonCancellable) {
                    _state.value = State.Running(model.id, total, total, I18n.s(R.string.v345_tune_restoring), rows.toList())
                    repo.endTune(model.id, original)
                    runCatching {
                        // 3.4.4：被取消 / 最后一个组合加载失败时 readyModel 为空，reload() 会直接返回；
                        // 只有测的模型此刻正加载着（测试组合）才 reload，否则直接 load(prev)。
                        when (SpeedTuneMath.restoreStep(prev?.path, model.path, engine.readyModel?.path)) {
                            SpeedTuneMath.Restore.UNLOAD -> engine.unload()
                            SpeedTuneMath.Restore.RELOAD -> engine.reload()
                            SpeedTuneMath.Restore.LOAD_PREV -> prev?.let { engine.load(it) }
                        }
                    }
                    _state.value = result
                }
            }
        }
    }

    /** 把 [combo] 写进这个模型的设置并重新加载（当前正用这个模型时）。 */
    fun apply(container: AppContainer, model: LocalModel, combo: Combo) {
        val pending = job
        _state.value = State.Idle
        container.scope.launch {
            // 3.4.5（I-018）：等测速的恢复步骤彻底结束再写入，防止被恢复的旧设置覆盖。
            pending?.join()
            container.modelConfigs.update(model.id) { SpeedTuneMath.apply(it, combo) }
            if (container.engine.readyModel?.path == model.path) runCatching { container.engine.reload() }
        }
    }

    private fun lowMemory(container: AppContainer): Boolean = runCatching {
        val am = container.engine.appContextForTune.getSystemService(android.app.ActivityManager::class.java) ?: return false
        val mi = android.app.ActivityManager.MemoryInfo(); am.getMemoryInfo(mi); mi.lowMemory
    }.getOrDefault(false)
}

/** 确认 → 进度（可取消）→ 结果列表（最快的一行加粗，可一键应用）。 */
@Composable
internal fun SpeedTuneDialog(container: AppContainer, model: LocalModel) {
    val st by SpeedTuner.state.collectAsStateWithLifecycle()
    val s = st
    val c = Iris.colors
    fun f1(v: Float) = String.format(Locale.US, "%.1f", v)
    when (s) {
        is SpeedTuner.State.Idle -> return
        is SpeedTuner.State.Confirm -> if (s.modelId == model.id) IrisDialog(
            onDismiss = { SpeedTuner.dismiss() },
            title = I18n.s(R.string.v340_tune),
            confirmText = I18n.s(R.string.v340_tune_start),
            onConfirm = { SpeedTuner.start(container, model) },
            onDismissClick = { SpeedTuner.dismiss() },
        ) { Text(I18n.s(R.string.v340_tune_desc), style = IrisType.secondary, color = c.textSecondary) }
        is SpeedTuner.State.Running -> if (s.modelId == model.id) IrisDialog(
            onDismiss = {},
            title = I18n.s(R.string.v340_tune),
            confirmText = I18n.s(R.string.chat_625fb2),
            onConfirm = { SpeedTuner.cancel(container) },
            dismissText = null,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.s(R.string.v340_tune_step, s.done.coerceAtMost(s.total), s.total, s.now), style = IrisType.secondary, color = c.textSecondary)
                    Spacer(Modifier.size(IrisDimens.space6))
                    TypingDots()
                }
                if (s.rows.isNotEmpty()) TuneTable(s.rows, null) { f1(it) }
            }
        }
        is SpeedTuner.State.Done -> if (s.modelId == model.id) {
            val best = SpeedTuneMath.best(s.rows)
            IrisDialog(
                onDismiss = { SpeedTuner.dismiss() },
                title = I18n.s(R.string.v340_tune),
                confirmText = if (best != null) I18n.s(R.string.v340_tune_apply) else I18n.s(R.string.settings_ac2c8f),
                onConfirm = { if (best != null) SpeedTuner.apply(container, model, best.combo) else SpeedTuner.dismiss() },
                dismissText = if (best != null) I18n.s(R.string.ui_b15d91) else null,
                onDismissClick = { SpeedTuner.dismiss() },
            ) {
                Column {
                    if (best != null) Text(I18n.s(R.string.v340_tune_best, SpeedTuner.label(best.combo)), style = IrisType.label, color = c.text)
                    else Text(I18n.s(R.string.v340_tune_none), style = IrisType.secondary, color = c.textSecondary)
                    TuneTable(s.rows, best) { f1(it) }
                }
            }
        }
    }
}

@Composable
private fun TuneTable(rows: List<TuneRow>, best: TuneRow?, f1: (Float) -> String) {
    val c = Iris.colors
    Column(Modifier.padding(top = IrisDimens.space12).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth()) {
            Text(I18n.s(R.string.v340_tune_col_cfg), Modifier.weight(2f), style = IrisType.caption, color = c.textTertiary)
            Text(I18n.s(R.string.v340_tune_col_read), Modifier.weight(1f), style = IrisType.caption, color = c.textTertiary)
            Text(I18n.s(R.string.v340_tune_col_write), Modifier.weight(1f), style = IrisType.caption, color = c.textTertiary)
        }
        for (r in rows) {
            val hi = r == best
            val style = if (hi) IrisType.label else IrisType.secondary
            val color = if (hi) c.text else c.textSecondary
            Row(Modifier.fillMaxWidth().padding(top = IrisDimens.space6)) {
                Text(SpeedTuner.label(r.combo), Modifier.weight(2f), style = style, color = color)
                if (r.skip != null) {
                    Text(
                        when (r.skip) {
                            Skip.MEMORY -> I18n.s(R.string.v340_tune_skip_mem)
                            Skip.UNAVAILABLE -> I18n.s(R.string.v340_tune_skip_na)
                            Skip.FAILED -> I18n.s(R.string.v340_tune_skip_fail)
                        },
                        Modifier.weight(2f), style = IrisType.caption, color = c.textTertiary,
                    )
                } else {
                    Text(f1(r.prefillTps), Modifier.weight(1f), style = style, color = color)
                    Text(f1(r.decodeTps), Modifier.weight(1f), style = style, color = color)
                }
            }
        }
        Spacer(Modifier.height(IrisDimens.space8))
        Text(I18n.s(R.string.v340_tune_unit), style = IrisType.caption, color = c.textTertiary)
    }
}
