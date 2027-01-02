package com.iris.localai.engine

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.EffectiveModelConfig
import com.iris.localai.data.ModelConfigRepository
import com.iris.localai.data.TokenLimit
import com.iris.localai.engine.geniex.GenieX
import com.iris.localai.engine.geniex.GgufEngineRule
import com.iris.localai.engine.llama.LlamaNative
import com.iris.localai.engine.llama.MmprojPairing
import com.iris.localai.util.AppRestart
import com.iris.localai.util.HintLog
import com.iris.localai.util.diagnostics.CrashReporter
import com.iris.localai.util.thinking.ReplyAccounting
import com.iris.localai.engine.load.*
import com.iris.localai.engine.resources.*
import android.content.Context
import android.util.Log
import com.iris.localai.data.AppSettings
import com.iris.localai.data.GenerationStats
import com.iris.localai.data.LocalModel
import com.iris.localai.data.ModelFormat
import com.iris.localai.data.ModelRepository
import com.iris.localai.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** when the idle timer may unload the model (pure, unit-tested in V178Test). */
object IdleUnloadRule {
    fun canUnload(generating: Boolean, generationLocked: Boolean, registeredRequests: Int, reloading: Boolean): Boolean =
        !generating && !generationLocked && registeredRequests == 0 && !reloading
}

sealed interface EngineState {
    data object Idle : EngineState
    data class Loading(
        val model: LocalModel,
        val progress: Float,
        val since: Long = System.currentTimeMillis(),
        /** non-null while the same model is reloaded to apply this resource tier. */
        val applyingTier: ResourceTier? = null,
        /** the backend being tried right now (null = not chosen yet); drives [SlowLoadHint]. */
        val backend: Backend? = null,
        /** Stable while queued, unloading the old engine, loading and warming up. */
        val request: InFlightLoad.Entry = InFlightLoad.Entry(model.path),
    ) : EngineState
    data class Ready(val model: LocalModel, val details: ModelDetails) : EngineState
    data class Failed(val model: LocalModel?, val message: String) : EngineState
}

/** Who asked for a generation; shown in the UI while the engine is busy. */
enum class Requester { CHAT, VOICE, API }

/**
 * identifies who may stop a generation. Before, [EngineManager.cancel] stopped whatever
 * ran, so a chat 停止 ended an API client's reply (and vice versa). Now a generation is tagged with
 * its owner and [EngineManager.cancel] only stops it for that same owner. One owner may be reused
 * for many generations (ChatViewModel keeps one); [EngineManager.generate] without one uses a fresh
 * owner nobody else holds (API requests: they stop by cancelling their own collection).
 */
class GenOwner(val name: String) {
    private val id = ids.incrementAndGet()
    override fun toString(): String = "$name#$id"
    private companion object { val ids = java.util.concurrent.atomic.AtomicLong() }
}

/**
 * which owner's generation holds the engine (pure; unit-tested in V1143FixTest).
 * [begin] / [end] run under EngineManager's generation lock; [cancel] / [cancelAll] may come from
 * any thread. [stopEngine] is the engine's own (global) cancel; it is only called under [lock] so
 * the running generation cannot end and another owner's begin in between.
 */
class GenerationOwnership(private val stopEngine: () -> Unit) {
    /** One running generation. [stopRequested]: a cancel reached it (repeated on the next piece). */
    class Run internal constructor(val owner: GenOwner) {
        @Volatile var stopRequested: Boolean = false
            internal set
    }

    private val lock = Any()
    private var active: Run? = null

    val currentOwner: GenOwner? get() = synchronized(lock) { active?.owner }

    fun begin(owner: GenOwner): Run = synchronized(lock) { Run(owner).also { active = it } }

    fun end(run: Run) {
        synchronized(lock) { if (active === run) active = null }
    }

    /**
     * Stops the running generation only when it belongs to [owner]; a no-op (false) when another
     * owner's generation runs or nothing runs. True = the engine was asked to stop.
     */
    fun cancel(owner: GenOwner): Boolean = synchronized(lock) {
        val a = active
        if (a == null || a.owner !== owner) return@synchronized false
        a.stopRequested = true
        runCatching { stopEngine() }
        true
    }

    /** Load / unload: stops whatever runs (the old global cancel). Returns the owner it hit. */
    fun cancelAll(): GenOwner? = synchronized(lock) {
        val a = active
        a?.stopRequested = true
        runCatching { stopEngine() }
        a?.owner
    }
}

/** One row of the built-in speed test. [threads] 0 = the backend picks (LiteRT / NPU). */
data class BenchResult(val threads: Int, val promptTokens: Int, val prefillTps: Float, val decodeTps: Float, val firstTokenMs: Long)

/** 3.1：测速的长提示预填充（约 1500 token，空 KV）与前后温度。 */
data class BenchExtra(val longTokens: Int = 0, val longPrefillTps: Float = 0f, val longFirstMs: Long = 0, val tempStart: Float = Float.NaN, val tempEnd: Float = Float.NaN)

/**
 * Single owner of the loaded model. Chat, voice mode and the HTTP API all go through here, so:
 *  - only one model is ever resident;
 *  - generations are serialised (an API call waits for a chat reply instead of racing it);
 *  - the model is unloaded after a configurable idle period to free RAM and let the SoC sleep.
 */
class EngineManager(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val models: ModelRepository,
    val modelConfigs: ModelConfigRepository,
) {
    private val appContext = context.applicationContext
    /** 3.4.0 测最快配置读内存状态用。 */
    val appContextForTune: Context get() = appContext
    val threadPolicy = ThreadPolicy(appContext)
    val crashMemory = BackendCrashMemory(appContext)
    /** Native load deaths are not Java exceptions; this keeps the next start from loading again. */
    private val startupGuard = StartupLoadGuard(appContext)
    /** last load time + cache use per model / backend (model sheet, logcat IrisLoad). */
    val loadStats = LoadStatsStore(appContext)
    /** why the model was last unloaded (logged with the next load). */
    @Volatile private var lastUnload: String? = null

    /** Probed on demand: the NPU runtime can be installed while the app runs. */
    fun environment(): BackendEnvironment = BackendEnvironment.probe(appContext)

    /** projector paired with this GGUF file (same folder), or null = text-only. */
    fun mmprojFor(model: LocalModel, userPick: String?): String? = runCatching {
        val dir = java.io.File(model.path).parentFile ?: return null
        val names = dir.list()?.toList().orEmpty()
        MmprojPairing.pick(java.io.File(model.path).name, names, userPick)?.let { java.io.File(dir, it).absolutePath }
    }.getOrNull()

    fun backendOptions(model: LocalModel): List<BackendOption> =
        BackendCapabilities.options(model.format, model.fileName, environment())

    /**
     * which engine runs [model]. QAIRT folders: always GenieX. 2.1.3: GGUF follows the
     * backend ([com.iris.localai.engine.geniex.GgufEngineRule]): NPU → GenieX when it is usable,
     * GPU / CPU → llama.cpp. [backend] defaults to the backend a load starts with.
     */
    fun engineFor(
        model: LocalModel,
        cfg: EffectiveModelConfig = effective(model),
        backend: Backend? = null,
        options: List<BackendOption>? = null,
    ): String = when (model.format) {
        ModelFormat.QAIRT -> GenieX.ENGINE_GENIEX
        ModelFormat.GGUF -> {
            val opts = options ?: backendOptions(model)
            val b = backend ?: BackendCapabilities.preferred(cfg.backend, model.format, model.fileName, opts)
            GgufEngineRule.engineFor(
                b, hasGeniex && environment().geniexBlock == null && opts.any { it.backend == Backend.NPU && it.available },
            )
        }
        else -> GenieX.ENGINE_LLAMA
    }

    /** this build has the GenieX engine (full flavour). */
    val hasGeniex: Boolean get() = EngineFactory.geniex(appContext) != null

    /** "GenieX · NPU" for a model GenieX would run (the backend a load starts with), else null. */
    fun geniexTag(model: LocalModel): String? =
        if (engineFor(model) == GenieX.ENGINE_GENIEX)
            runCatching { GenieX.tag(preferredBackend(model)) }.getOrNull()
        else null

    /** Global defaults merged with [model]'s own overrides. */
    fun effective(model: LocalModel? = readyModel): EffectiveModelConfig =
        EffectiveModelConfig.resolve(settings.current, model?.format, modelConfigs.get(model?.id))

    val tier: ResourceTier get() = ResourceTier.of(settings.current.resourceTier)

    /**
     * The backend a load of [model] starts with (its own choice, the engine default, or 自动).
     * independent of the resource tier ([forTier] kept for callers; ignored) — the tier only
     * changes CPU resources, it never moves a model off the GPU the user picked.
     */
    @Suppress("UNUSED_PARAMETER")
    fun preferredBackend(
        model: LocalModel,
        cfg: EffectiveModelConfig = effective(model),
        forTier: ResourceTier = tier,
    ): Backend = BackendCapabilities.preferred(cfg.backend, model.format, model.fileName, backendOptions(model))

    /** 2.2.14 / 2.5.0 Beta6: free RAM (ActivityManager.availMem) vs. model file + mmproj + context. Blocking (file sizes). */
    private fun memoryVerdict(model: LocalModel, cfg: EffectiveModelConfig, backend: Backend): MemoryPreflight.Verdict =
        memoryPlan(model, cfg, backend).first

    /**
     * 内存预检 + 是否启用专家按需加载（MoE）。专家按需加载生效时，所需内存 = 非专家张量 + 专家张量 25% + KV
     * （[MemoryPreflight.needMoe]，专家字节按 GGUF 张量名含 `_exps` 统计）。
     */
    private fun memoryPlan(model: LocalModel, cfg0: EffectiveModelConfig, backend: Backend): Pair<MemoryPreflight.Verdict, Boolean> {
        val gpu = backend == Backend.GPU
        // 3.4.5（C-03）：按引擎实际用的上下文估（MNN 最多 32768；QAIRT / LiteRT NPU 固定在包里）
        val cfg = cfg0.copy(contextLength = EngineCtx.effective(model.format, backend, cfg0.contextLength))
        // 3.3.6：外部模型不占本机内存
        if (model.format == ModelFormat.REMOTE) return MemoryPreflight.Verdict(MemoryPreflight.Level.OK, 0, 0, null) to false
        // 3.4.5 / 4.0.3：MobiInfer 边用边从存储调专家，不整个进内存，按文件大小估会把 35B 算成 27 GB，也会误把上下文缩到 4096 以下
        if (model.format == ModelFormat.MOBI) return MemoryPreflight.Verdict(MemoryPreflight.Level.OK, 0, 0, null) to false
        val mi = android.app.ActivityManager.MemoryInfo()
        appContext.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(mi)
        // the vision projector (mmproj) is loaded too — count it.
        val proj = if (model.format == ModelFormat.GGUF) mmprojFor(model, cfg.mmproj)?.let { java.io.File(it).length() } ?: 0L else 0L
        val info = if (model.format == ModelFormat.GGUF) GgufQuant.of(java.io.File(model.path)) else null
        // 3.2.5：MoE 的 KV 按 GGUF 头真实算（按文件大小估对 MoE 偏大数倍）；稠密模型照旧
        val kv = if (info?.moe == true) info.kvBytesPerToken else 0L
        val bytes = model.sizeBytes + proj
        val plain = MemoryPreflight.check(mi.availMem, bytes, cfg.contextLength, gpu,
            needOverride = if (kv > 0) MemoryPreflight.need(bytes, cfg.contextLength, gpu, kv) else 0L)
        // 3.2.5 vc340：MiniCPM5 LCO 只走 CPU。vc341：与普通 MoE 同一常驻判定（总内存 60%）——放得下就整文件映射
        // + 专家 WILLNEED / 预读（中间模式同款，第二个返回值 false），放不下才槽位流式（LES，返回 true）。
        if (info != null && MoeLoad.lco(info)) {
            val resident = MemoryPreflight.residentNeed(bytes, cfg.contextLength, kv)
            val lowMemKilled = crashMemory.lowMemoryKilled(model.id)
            val fits = MemoryPreflight.fitsResident(resident, mi.availMem, mi.totalMem) && crashMemory.crashed(model.id).isEmpty() && !lowMemKilled
            val stream = MoeLoad.lesActive(cfg.les, info, moeActive = !fits)
            val topK = MoeLoad.expertUsed(cfg.expertUsed, info).takeIf { it > 0 } ?: info.expertUsed
            val need = if (stream) MoeLoad.lcoNeed(info, model.sizeBytes, proj, cfg.contextLength, topK) else resident
            Log.i(LoadTelemetry.TAG, "lco plan: ${if (stream) "streamed" else "mapped"} fits=$fits lowMemKilled=$lowMemKilled need=${MemoryPreflight.gb(need)} " +
                "avail=${MemoryPreflight.gb(mi.availMem)} total=${MemoryPreflight.gb(mi.totalMem)} layers=${info.lesLayers} experts=${info.expertCount}/$topK (file ${info.expertUsed})")
            val v = MemoryPreflight.check(mi.availMem, bytes, cfg.contextLength, false, needOverride = need)
            return (if (!stream && fits && v.level == MemoryPreflight.Level.SHORT) v.copy(level = MemoryPreflight.Level.TIGHT, message = null) else v) to stream
        }
        // 自动「专家按需加载」只在整模型放不下时开；这个模型上次加载就崩过则仍按需加载（保守）
        val resident = MemoryPreflight.residentNeed(bytes, cfg.contextLength, kv)
        // 3.2.5 vc335：常驻时被低内存杀过的模型也不再常驻（CPU 上改走中间模式：专家留映射，其余常驻）
        val lowMemKilled = info?.moe == true && crashMemory.lowMemoryKilled(model.id)
        val fits = MemoryPreflight.fitsResident(resident, mi.availMem, mi.totalMem) && crashMemory.crashed(model.id).isEmpty() && !lowMemKilled
        if (info?.moe == true) Log.i(LoadTelemetry.TAG, "moe fit: resident=${MemoryPreflight.gb(resident)} " +
            "avail=${MemoryPreflight.gb(mi.availMem)} total=${MemoryPreflight.gb(mi.totalMem)} kv/token=$kv lowMemKilled=$lowMemKilled fits=$fits")
        if (info?.moe == true && fits && cfg.moeCpu != true) {
            // 判定放得下就整模型常驻：提示按常驻需求算（GPU 不再算两份）；只因总内存才放得下时不弹「可能不够」
            val v = MemoryPreflight.check(mi.availMem, bytes, cfg.contextLength, gpu, needOverride = resident)
            return (if (v.level == MemoryPreflight.Level.SHORT) v.copy(level = MemoryPreflight.Level.TIGHT, message = null) else v) to false
        }
        if (!MoeLoad.active(cfg.moeCpu, info, fits) || info == null) return plain to false
        val need = MemoryPreflight.needMoe(MoeLoad.nonExpertBytes(info, model.sizeBytes), info.expsBytes, proj, cfg.contextLength, gpu, kv)
        return MemoryPreflight.check(mi.availMem, model.sizeBytes + proj, cfg.contextLength, gpu, needOverride = need) to true
    }

    /**
     * the check a user-started load asks first (off the main thread). A SHORT verdict makes the
     * UI ask 「仍要加载 / 取消」 — it never blocks. Errors count as OK.
     */
    suspend fun preflight(model: LocalModel): MemoryPreflight.Verdict = withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            if (ReloadRules.alreadyLoaded(state.value, model.path)) return@runCatching MemoryPreflight.Verdict(MemoryPreflight.Level.OK, 0, 0, null)
            val cfg = effective(model)
            memoryVerdict(model, cfg, preferredBackend(model, cfg))
        }.getOrDefault(MemoryPreflight.Verdict(MemoryPreflight.Level.OK, 0, 0, null))
    }

    /** Set after a successful non-CPU load: the first generation is still crash-guarded. */
    @Volatile private var guardFirstGeneration: Pair<String, Backend>? = null

    private val lifecycle = Mutex()
    private val generation = Mutex()
    /** Read by [cancel] / [cancelAll] from any thread; written only under [lifecycle] + [generation]. */
    @Volatile private var engine: InferenceEngine? = null
    @Volatile private var idleJob: Job? = null
    /** the owner of the generation holding the engine; per-owner cancel goes through it. */
    private val ownership = GenerationOwnership { engine?.cancel() }

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _busy = MutableStateFlow<Requester?>(null)
    /** Non-null while a generation is running. */
    val busy: StateFlow<Requester?> = _busy.asStateFlow()

    val readyModel: LocalModel? get() = (state.value as? EngineState.Ready)?.model
    val readyDetails: ModelDetails? get() = (state.value as? EngineState.Ready)?.details

    /** the plan / starting backend the resident model was loaded with (null = none loaded). */
    @Volatile private var loadedPlan: ResourcePlan? = null
    /**
     * vc339: [com.iris.localai.data.ModelOverrides.loadSignature] of the resident model as it was
     * loaded; 模型配置 shows 「重新加载以应用」 only when the current one differs ([com.iris.localai.data.ReloadHint]).
     */
    @Volatile var loadedSignature: List<Any?>? = null
        private set
    @Volatile private var loadedPreferred: Backend? = null

    /**
     * requests vs. tier reloads (see [ReloadGate]). A request is registered from its start
     * (ChatViewModel: before ensureLoaded) to its end; a reload only begins with none registered.
     */
    private val gate = ReloadGate()


    /** a model a failed tier reload left unloaded; the next request loads it again. */
    @Volatile private var lostByReload: LocalModel? = null

    /** one-off messages for the chat screen (reload failed / GPU fell back to CPU). */
    private val _notices = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    val notices: kotlinx.coroutines.flow.SharedFlow<String> = _notices

    /**
     * Skip-preload text held until the chat screen collects it. [notices] does not replay,
     * so a decision made before the UI subscribes would otherwise be dropped.
     */
    private val _preloadSkipNotice = MutableStateFlow<String?>(null)
    val preloadSkipNotice: StateFlow<String?> = _preloadSkipNotice.asStateFlow()

    fun clearPreloadSkipNotice() { _preloadSkipNotice.value = null }

    /** debounced "reload the same model with the new tier" for MNN / LiteRT. */
    private val tierReload = TierReloadScheduler(
        scope = scope,
        // a registered request counts as busy even before it holds the generation lock.
        isBusy = { _busy.value != null || gate.requests > 0 },
        decide = ::decideTierReload,
        reload = ::reloadForTier,
        log = { Log.i(RES_TAG, it) },
    )


    /** what the last tier change really did (null = none since launch). Drives the card status. */
    private val _tierApply = MutableStateFlow<TierApplyResult?>(null)
    val tierApply: StateFlow<TierApplyResult?> = _tierApply.asStateFlow()

    /** battery current / CPU evidence per tier, logcat only (IrisResource). */
    private val telemetry = ResourceTelemetry.android(appContext, scope) { Log.i(RES_TAG, it) }
    /** last reply's per-tier numbers for 设置 › 资源诊断. */
    val telemetryReport get() = telemetry.lastReport
    @Volatile private var lastAppliedTier: ResourceTier? = null

    init {
        // the user's 资源档配置 feed every plan.
        threadPolicy.profileSource = { settings.current.tierProfiles }
        // a reload deferred because a request was registered runs when the last one ends.
        gate.onIdle = { tierReload.onGenerationFinished() }
        // Every writer of the tier (composer card, model sheet, settings page) goes through the settings.
        // so does 资源档配置 — editing the profile of the tier in use is applied the same way
        // (live where possible, then the debounced, ReloadGate-guarded reload check).
        scope.launch {
            var lastTier = settings.current.resourceTier
            var lastProfiles = settings.current.tierProfiles
            settings.settings.map { it.resourceTier to it.tierProfiles }.distinctUntilChanged().drop(1).collect { (t, profiles) ->
                val next = ResourceTier.of(t)
                val tierChanged = t != lastTier
                lastTier = t
                val oldProfiles = lastProfiles
                lastProfiles = profiles
                val profileChanged = !tierChanged && ResourceBackendKind.entries.any { k ->
                    TierProfiles.resolve(oldProfiles, k, next, threadPolicy.topology) !=
                        TierProfiles.resolve(profiles, k, next, threadPolicy.topology)
                }
                if (!tierChanged && !profileChanged) return@collect // another tier's profile: nothing to do now
                // cores / nice reach a loaded MNN (CPU) model at once, idle or mid-reply;
                // then the debounced reload check only reloads for what could not be applied live.
                if (profileChanged || lastAppliedTier != next) applyTierLive(next)
                tierReload.onTierChanged(next.label + if (profileChanged) I18n.s(R.string.engine_b66fcc) else "")
            }
        }
    }

    /** a reply or native computation is running (an unload now waits for it). */
    val busyNow: Boolean get() = generation.isLocked || engine?.busyNative == true

    /** the load running / queued now; a message sent meanwhile waits for it ([ensureLoaded]). */
    private val inFlight = InFlightLoad()


    /**
     * [userConfirmedMemory]：3.4.5（C-06）用户已在「内存可能不足」里点了「仍要加载」——这次不缩上下文、不再重复内存提示。
     */
    suspend fun load(model: LocalModel, reason: String = I18n.s(R.string.chat_f2d373), userConfirmedMemory: Boolean = false): Boolean = inFlight.run(model.path) { request ->
        lifecycle.withLock {
            // the resident model is never reloaded by a plain load (same model = same backend
            // choice; a different backend / context only reloads through reload()).
            if (ReloadRules.alreadyLoaded(state.value, model.path)) {
                Log.i(LoadTelemetry.TAG, "load skipped ($reason): ${model.fileName} is already loaded")
                return@withLock true
            }
            // 终止温度: no new load while still over the cutoff; otherwise arm again (a reload
            // after a trip used to stay unprotected until the phone had cooled 2°C below the setting).
            ThermalCutoff.startOrRefuse()?.let { msg ->
                _notices.tryEmit(msg)
                if (engine == null) _state.value = EngineState.Failed(model, msg)
                return@withLock false
            }
            cancelAll()
            // switching models used to look like nothing happened — the old model kept showing
            // as loaded while its unload waited for an uninterruptible MNN prefill (warm-up or a just
            // stopped reply) to end. Show the new model as loading at once, and say why it waits.
            val prev = state.value
            val old = engine
            val waiting = EngineState.Loading(model, 0f, request = request)
            _state.value = waiting
            if (generation.isLocked || old?.busyNative == true) {
                _notices.tryEmit("等上一个任务停下后切到 ${model.displayName}")
            }
            try {
                // 3.3.4：排队等锁时被「取消加载」的，拿到锁后不再加载
                val ok = loadLocked(model, applyingTier = null, reason = reason, queued = waiting, memConfirmed = userConfirmedMemory)
                if (!ok && engine != null && engine === old && _state.value is EngineState.Idle) _state.value = prev
                ok
            } catch (c: kotlinx.coroutines.CancellationException) {
                // cancelled before the old engine was released: it is still loaded, show it again
                if (engine != null && engine === old && _state.value is EngineState.Loading) _state.value = prev
                throw c
            }
        }
    }

    /**
     * background preload of the last-used model at app start (setting
     * 「启动时预加载上次的模型」 = the existing `autoLoadLastModel` key, default on).
     */
    suspend fun preloadAtStart(): PreloadDecision {
        val s = settings.current
        // the previous process restarted because a GPU load hung → reload that model on CPU.
        crashMemory.takePendingCpuReload()?.let { file ->
            models.refresh()
            val pm = models.find(file)
            if (pm != null) {
                _preloadSkipNotice.value = GpuLoadWatchdog.HANG_NOTICE
                load(pm, reason = I18n.s(R.string.engine_827e10))
                return PreloadDecision.LOAD
            }
        }
        if (s.autoLoadLastModel && !s.lastModelFile.isNullOrBlank()) models.refresh()
        val m = models.find(s.lastModelFile)
        val blocked = startupGuard.blockAutoLoad()
        val d = PreloadPolicy.decide(s.autoLoadLastModel, s.lastModelFile, m != null, state.value is EngineState.Idle, blocked)
        Log.i(LoadTelemetry.TAG, "preload at start: $d${s.lastModelFile?.let { " ($it)" } ?: ""}")
        if (d == PreloadDecision.SKIP_AFTER_NATIVE_CRASH) _preloadSkipNotice.value = startupGuard.skipNotice()
        if (d == PreloadDecision.LOAD && m != null && CrashReporter.killStreak(appContext) >= 2) {
            // 3.3.2：连续两次以上在前台被系统结束 → 这次不自动加载，等用户手动加载。
            Log.i(LoadTelemetry.TAG, "preload at start: skipped (repeated kills)")
            _preloadSkipNotice.value = I18n.s(R.string.engine_b340_kills)
            return PreloadDecision.SKIP_REPEATED_KILLS
        }
        if (d == PreloadDecision.LOAD && m != null) {
            val low = runCatching { withContext(kotlinx.coroutines.Dispatchers.IO) { lowMemoryAtStart(m) } }.getOrNull()
            if (low != null) {
                Log.i(LoadTelemetry.TAG, "preload at start: skipped (low memory)")
                _preloadSkipNotice.value = low
                return PreloadDecision.SKIP_LOW_MEMORY
            }
            load(m, reason = I18n.s(R.string.engine_2feffd))
        }
        return d
    }

    /** 启动预加载前的内存检查（阻塞，IO）：该跳过时返回提示文字，否则 null。 */
    private fun lowMemoryAtStart(m: LocalModel): String? {
        val mi = android.app.ActivityManager.MemoryInfo()
        appContext.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(mi)
        val cfg = effective(m)
        val v = memoryPlan(m, cfg, preferredBackend(m, cfg)).first
        val died = NativeLoadCrash.breadcrumbShowsLoad(CrashReporter.lastBreadcrumb)
        if (!PreloadPolicy.lowMemorySkip(mi.lowMemory, v.level, died)) return null
        return PreloadPolicy.lowMemoryNotice(MemoryPreflight.gb(mi.availMem), v.needBytes.takeIf { it > 0 }?.let { MemoryPreflight.gb(it) })
    }

    /** Must hold [lifecycle]. Waits for a running reply (never cancels it: [load] cancels first). */
    private suspend fun loadLocked(
        model: LocalModel,
        applyingTier: ResourceTier?,
        /** load with this tier instead of the setting (restoring after a failed tier reload). */
        tierOverride: ResourceTier? = null,
        /** CPU only (the first reply on a freshly loaded GPU backend failed). */
        cpuOnly: Boolean = false,
        /** why this load happens (IrisLoad log). */
        reason: String = if (applyingTier != null) I18n.s(R.string.engine_883f2e) else I18n.s(R.string.models_4793ea),
        /** One identity across the wait for generation and every suspend point in this load. */
        queued: EngineState.Loading? = null,
        /** 3.4.5（C-06）：用户已确认内存风险（「仍要加载」）：不缩上下文、不再提示。 */
        memConfirmed: Boolean = false,
    ): Boolean =
        generation.withLock {
            val loading = queued ?: EngineState.Loading(model, 0f, applyingTier = applyingTier)
            fun abandoned() = (_state.value as? EngineState.Loading)?.request !== loading.request
            if (queued != null && abandoned()) return@withLock false
            engine?.unload()
            engine = null
            crashMemory.clearResidentMoe()
            loadedPlan = null
            loadedPreferred = null
            // unload() may suspend long enough for the user to cancel. Never publish a new
            // Loading state for a cancelled request, even when another load targets the same path.
            if (queued == null) _state.value = loading
            if (abandoned()) return@withLock false
            val since = loading.since
            val cfg = effective(model)
            val sigAtLoad = modelConfigs.get(model.id).loadSignature()
            val useTier = tierOverride ?: tier
            // CPU and GPU/NPU have separate profiles; the plan follows the backend being tried.
            var plan = threadPolicy.plan(useTier, cfg.threads, Backend.CPU)
            val options = backendOptions(model)
            // the previous load crashed the app → this one runs on CPU only and says so.
            val safeMode = crashMemory.takeSafeMode()
            if (safeMode) _preloadSkipNotice.value = SAFE_MODE_NOTICE
            // OpenCL hung on this device before → GGUF starts on CPU (retry in model settings).
            val clHung = model.format == ModelFormat.GGUF && crashMemory.openClHung
            // Bonsai: Q1_0 / Q2_0 GGUF never go to the NPU; unknown types (PrismML PQ2_0 / PTQ1_0) are refused below.
            val quant = if (model.format == ModelFormat.GGUF) withContext(kotlinx.coroutines.Dispatchers.IO) { GgufQuant.of(java.io.File(model.path)) } else null
            // 3.2.5 vc340：MiniCPM5 LCO 直接 CPU / llama.cpp（不先试 GenieX / HTP / GPU）
            val lco = model.format == ModelFormat.GGUF && MoeLoad.lco(quant)
            if (lco) Log.i(LoadTelemetry.TAG, "MiniCPM5 LCO: CPU / llama.cpp only (setting ${cfg.backend})")
            val preferred = if (cpuOnly || safeMode || lco) Backend.CPU
                else preferredBackend(model, cfg, useTier).let { if (clHung && it == Backend.GPU) Backend.CPU else it }
            // free RAM vs. model + context; warn (never block) before a likely OOM crash.
            // file reads (mmproj lookup, GGUF header) run on IO, never on the main thread.
            // 同一次预检决定是否启用专家按需加载（MoE）。
            var moeCpu = false
            var ctxLoad = cfg.contextLength
            runCatching {
                val (v, moe) = withContext(kotlinx.coroutines.Dispatchers.IO) { memoryPlan(model, cfg, preferred) }
                moeCpu = moe
                // 3.4.1：内存明显不够时按可用内存缩短这次的上下文（KV），不再加载后长输出时被系统杀掉
                // 3.4.5（C-02）：只缩真的能缩、缩了不用重编的引擎（GGUF、MNN）；LiteRT / QAIRT / MobiInfer 只提示
                // 3.4.5（C-06）：点了「仍要加载」按原上下文加载
                if (EngineCtx.shrinkOnLoad(model.format, preferred, moe, memConfirmed) && v.level == MemoryPreflight.Level.SHORT) {
                    val eff = EngineCtx.effective(model.format, preferred, cfg.contextLength)
                    val fit = MemoryGuard.fitContext(v.needBytes, v.availBytes, eff, MemoryPreflight.kvPerToken(model.sizeBytes))
                    if (EngineCtx.cutNotice(model.format, preferred, cfg.contextLength, fit)) {
                        ctxLoad = fit
                        Log.i(LoadTelemetry.TAG, "memory guard: context ${cfg.contextLength} -> $ctxLoad")
                        _notices.tryEmit(I18n.s(R.string.v341_ctx_cut, ctxLoad))
                    }
                }
                Log.i(LoadTelemetry.TAG, "memory preflight: ${v.level} need=${MemoryPreflight.gb(v.needBytes)} avail=${MemoryPreflight.gb(v.availBytes)} moe_cpu=$moe")
                // Beta2：只在明显不够（SHORT）时提示；「偏紧」多数能正常加载（系统会回收缓存与后台），只写日志
                // 3.4.5：「风险提示弹窗」关掉时也不显示这条提示（只写日志）
                // 3.4.5（C-06）：刚在弹窗里确认过的，不再重复同一条提示
                if (EngineCtx.warnOnLoad(v.level == MemoryPreflight.Level.SHORT, settings.current.warnPopups, memConfirmed)) v.message?.let { _notices.tryEmit(I18n.s(R.string.chat_b9fef6, model.displayName, it)) }
            }
            val crashed = crashMemory.crashed(model.id)
            val chain = GgufQuant.chainFor(if (safeMode || lco) listOf(Backend.CPU) else BackendPlanner.chain(preferred, options, crashed), quant, moeCpu)
            if (moeCpu && preferred == Backend.NPU && Backend.NPU !in chain) Log.i(LoadTelemetry.TAG, "moe_cpu: NPU skipped (CPU/HTP split)")
            val errors = StringBuilder()
            options.firstOrNull { it.backend == preferred && !it.available }?.let {
                errors.append("[${preferred.label}] ${it.reason}\n")
            }
            if (preferred in crashed) errors.append(I18n.s(R.string.engine_ed0bfe, preferred.label))
            var e: InferenceEngine? = null
            // Survives a SIGSEGV (the finally below does not run) so the next start can skip auto-load.
            CrashReporter.breadcrumb("加载模型 ${model.fileName}")
            try {
            try {
                quant?.takeIf { it.unknown.isNotEmpty() }?.let { q ->
                    throw EngineException(if (q.prism) I18n.s(R.string.eng232_prism, q.label) else I18n.s(R.string.eng232_unknown, q.unknown.sorted().joinToString()))
                }
                if (quant?.lowBit == true && preferred == Backend.NPU) _notices.tryEmit(I18n.s(R.string.eng232_lowbit, quant.label))
                if (chain.isEmpty()) throw EngineException(I18n.s(R.string.engine_214c8c) + options.joinToString("\n") { I18n.s(R.string.chat_b9fef6, it.backend.label, it.reason ?: I18n.s(R.string.engine_ad6b70)) })
                var details: ModelDetails? = null
                // a GGUF on the NPU may get two tries — GenieX, then the built-in llama.cpp Hexagon runtime.
                val env = environment()
                val attempts = chain.flatMap { b ->
                    if (model.format == ModelFormat.GGUF && b == Backend.NPU)
                        GgufEngineRule.npuEngines(hasGeniex && env.geniexBlock == null, env.htpReady)
                            .ifEmpty { listOf(engineFor(model, cfg, b, options)) }.map { b to it }
                    else listOf(b to engineFor(model, cfg, b, options))
                }
                for ((backend, engineId) in attempts) {
                    if (abandoned()) break
                    plan = threadPolicy.plan(useTier, cfg.threads, backend)
                    if (!publishLoad(loading) { it.copy(backend = backend) }) break
                    e = EngineFactory.create(appContext, model.format, engineId)
                    crashMemory.arm(model.id, backend)
                    // 3.2.5 vc335：整模型常驻的 MoE 走 CPU → 标记（被低内存杀后下次改中间模式）
                    if (model.format == ModelFormat.GGUF && MoeLowMemoryKill.shouldMark(quant?.moe == true, moeCpu, backend == Backend.CPU))
                        crashMemory.markResidentMoe(model.id)
                    else crashMemory.clearResidentMoe()
                    val loadStart = System.currentTimeMillis()
                    // GPU compile-cache guards — a load that never finished last time, too little space.
                    val marker = gpuLoadMarker(model, backend)
                    val watchdog = if (model.format == ModelFormat.GGUF && backend == Backend.GPU) startGpuWatchdog(model) else null
                    try {
                        details = e.load(
                            model,
                            LoadConfig(
                                contextLength = ctxLoad,
                                threads = plan.threads,
                                flashAttention = cfg.flashAttention,
                                backend = backend,
                                kvCacheType = if (cfg.flashAttention) cfg.kvCacheType else 0,
                                batchSize = cfg.batchSize.takeIf { it > 0 } ?: plan.batch,
                                // 专家按需加载依赖 mmap
                                useMmap = (cfg.useMmap || (moeCpu && model.format == ModelFormat.GGUF)) && !settings.current.mnnForceNoMmap,
                                noVisual = settings.current.mnnNoVisual,
                                resources = plan,
                                mmprojPath = if (model.format == ModelFormat.GGUF) mmprojFor(model, cfg.mmproj) else null,
                                mmprojGpu = settings.current.visionGpu,
                                // never after a crash (safe mode). 2.5.0-beta10: CPU and GPU (experimental), not NPU.
                                mtpDraft = if (safeMode || lco || model.format != ModelFormat.GGUF) 0 else GgufQuant.mtpDraft(cfg.mtp, quant, backend),
                                // LiteRT-LM speculative decoding (built-in drafter), same switch.
                                litertMtp = LiteRtMtp.enabled(cfg.mtp, safeMode, model.format == ModelFormat.LITERT, backend),
                                // MoE 专家按需加载 / 激活专家数（只对 GGUF MoE 生效）
                                moeCpu = moeCpu && model.format == ModelFormat.GGUF,
                                // vc341：LCO 也用激活专家数（1..模型自带值，原生在上下文上设置）
                                expertUsed = if (model.format == ModelFormat.GGUF) MoeLoad.expertUsed(cfg.expertUsed, quant) else 0,
                                // LES 前瞻专家调度（安全模式不开）
                                les = !safeMode && model.format == ModelFormat.GGUF && MoeLoad.lesActive(cfg.les, quant, moeCpu, gpu = backend == Backend.GPU),
                                // 3.1：系统提示 KV 落盘（安全模式、NPU 不开）
                                // vc340：MiniCPM5 LCO 暂不落盘
                                prefixCacheDir = if (safeMode || lco || model.format != ModelFormat.GGUF || backend == Backend.NPU || !settings.current.kvDiskCache) null
                                    else KvPrefixCache.dir(appContext).path,
                            ),
                        ) { p ->
                            // Native loaders report progress very often; only publish visible changes.
                            publishLoad(loading) { cur ->
                                if (p - cur.progress >= 0.01f || p >= 1f) cur.copy(progress = p, backend = backend) else cur
                            }
                        }
                        watchdog?.cancel()
                        crashMemory.disarm()
                        marker?.let { runCatching { it.delete() } }
                        recordLoad(model, backend, System.currentTimeMillis() - loadStart, details, ok = true, reason = reason)
                        guardFirstGeneration = if (backend != Backend.CPU) model.id to backend else null
                        break
                    } catch (t: Throwable) {
                        watchdog?.cancel()
                        crashMemory.disarm()
                        crashMemory.clearResidentMoe()
                        marker?.let { runCatching { it.delete() } }
                        if (t !is CancellationException) recordLoad(model, backend, System.currentTimeMillis() - loadStart, null, ok = false, reason = reason)
                        withContext(NonCancellable) { runCatching { e?.unload() } }
                        e = null
                        if (t is CancellationException) throw t
                        Log.w(TAG, "load on $backend failed", t)
                        errors.append("[${backend.label}] ").append(t.message ?: t.javaClass.simpleName).append('\n')
                    }
                }
                if (abandoned()) {
                    // the user cancelled while the native call ran — release what it built.
                    Log.i(LoadTelemetry.TAG, "cancelled load returned after ${(System.currentTimeMillis() - since) / 1000}s: released")
                    withContext(NonCancellable) { runCatching { e?.unload() } }
                    crashMemory.clearResidentMoe()
                    guardFirstGeneration = null
                    if (_state.value is EngineState.Idle) _notices.tryEmit(LoadCancel.RELEASED)
                    return@withLock false
                }
                val d = details ?: throw EngineException(errors.toString().trim().ifEmpty { I18n.s(R.string.engine_866b79) })
                val note = if (d.activeBackend != preferred) I18n.s(R.string.engine_ed13cd, preferred.label, d.activeBackend.label) +
                    errors.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().substringAfter("] ") else null
                // never fall back silently (user rule) — log it and tell the chat screen.
                if (note != null) {
                    Log.w(RES_TAG, "backend FALLBACK: ${model.fileName} wanted ${preferred.label}, running ${d.activeBackend.label} " +
                        "(tier ${useTier.short}${if (applyingTier != null) ", tier reload" else ""}): ${errors.toString().trim().replace('\n', ' ')}")
                    _notices.tryEmit(I18n.s(R.string.chat_b9fef6, model.displayName, note))
                }
                // bounded warm-up (WarmUpGuard): a first generation that never answers no longer
                // keeps the load in flight forever; its own cancellation propagates (no runCatching).
                // 3.3.6：外部模型不预热（预热会真的发一次请求）
                if (cfg.warmup && model.format != ModelFormat.REMOTE) {
                    val w = WarmUpGuard.run(onTimeout = { e?.cancel() }) { warmUp(e!!) }
                    if (w == WarmUpGuard.Outcome.TIMED_OUT) {
                        Log.w(TAG, "warm-up timed out after ${WarmUpGuard.TIMEOUT_MS}ms: ${model.fileName}")
                        _notices.tryEmit(WarmUpGuard.timeoutNotice(model.displayName))
                    }
                }
                // Cancellation and publication of a fully initialized engine are mutually exclusive.
                val accepted = publishLoad(loading) {
                    engine = e
                    lostByReload = null
                    loadedPlan = plan
                    loadedPreferred = preferred
                    loadedSignature = sigAtLoad
                    lastAppliedTier = plan.tier
                    if (applyingTier == null) _tierApply.value = null   // a fresh model: no stale status
                    EngineState.Ready(model, d.copy(fallbackNote = listOfNotNull(note, d.fallbackNote).joinToString(I18n.s(R.string.settings_c4530d)).ifEmpty { null }))
                }
                if (!accepted) {
                    withContext(NonCancellable) { runCatching { e?.unload() } }
                    crashMemory.clearResidentMoe()
                    guardFirstGeneration = null
                    return@withLock false
                }
                settings.update { it.copy(lastModelFile = model.fileName) }
                startupGuard.noteLoadSucceeded()
                scheduleIdleUnload()
                true
            } catch (t: Throwable) {
                Log.w(TAG, "load failed", t)
                withContext(NonCancellable) { runCatching { e?.unload() } }
                crashMemory.clearResidentMoe()
                if (t is CancellationException) {
                    _state.value = EngineState.Idle
                    throw t
                }
                publishLoad(loading) { EngineState.Failed(model, t.message ?: t.javaClass.simpleName) }
                false
            }
            } finally {
                CrashReporter.breadcrumb(null)
            }
        }

    /**
     * before a LiteRT GPU load: warn when the previous GPU load of this model never finished
     * (its marker is still there — the app was killed / frozen mid-compile, so the runtime rebuilds)
     * or when there is too little space for the GPU weight cache; then write the marker for this
     * load. Deleted when the load returns (success or failure); only a dead process leaves it.
     */
    private fun gpuLoadMarker(model: LocalModel, backend: Backend): java.io.File? {
        if (model.format != ModelFormat.LITERT || backend != Backend.GPU) return null
        return runCatching {
            val dir = java.io.File(appContext.filesDir, GpuCacheDiag.CACHE_DIR).apply { mkdirs() }
            val marker = java.io.File(dir, GpuCacheDiag.loadingMarker(model.fileName, backend))
            if (marker.exists()) {
                Log.w(LoadTelemetry.TAG, "previous GPU load of ${model.fileName} did not finish (marker from ${marker.readText().trim()}): the runtime will rebuild its cache")
                _notices.tryEmit(I18n.s(R.string.chat_b9fef6, model.displayName, GpuCacheDiag.INTERRUPTED_NOTICE))
            }
            val free = dir.usableSpace
            if (GpuCacheDiag.lowSpace(free, model.sizeBytes)) {
                Log.w(LoadTelemetry.TAG, "low space for GPU cache: free=${LoadTelemetry.mb(free)} model=${LoadTelemetry.mb(model.sizeBytes)}")
                _notices.tryEmit(GpuCacheDiag.lowSpaceNotice(model.displayName, free, model.sizeBytes))
            }
            marker.writeText(System.currentTimeMillis().toString())
            marker
        }.getOrNull()
    }

    /**
     * watches a llama.cpp GPU load. The JNI call cannot be interrupted and holds the one
     * native thread, so a hang (no progress for [GpuLoadWatchdog.TIMEOUT_MS]) is handled by
     * remembering it, restarting the process and reloading the model on CPU at the next start.
     */
    private fun startGpuWatchdog(model: LocalModel): Job = scope.launch {
        val wd = GpuLoadWatchdog()
        val cacheDir = java.io.File(appContext.cacheDir, "opencl")
        fun sig(): Long = GpuLoadWatchdog.signature(
            (_state.value as? EngineState.Loading)?.progress ?: 0f,
            LlamaNative.gpuTicks(),
            cacheDir.list()?.size ?: 0,
        )
        wd.start(System.currentTimeMillis(), sig())
        while (true) {
            kotlinx.coroutines.delay(1000)
            val now = System.currentTimeMillis()
            if (!wd.observe(now, sig())) continue
            val detail = GpuLoadWatchdog.hangDetail(
                LlamaNative.gpuTicks(),
                LlamaNative.gpuLastLog(), wd.stalledFor(now),
            )
            Log.w(LoadTelemetry.TAG, "GPU load hang: ${model.fileName}: $detail")
            crashMemory.markOpenClHung(detail, model.fileName)
            CrashReporter.breadcrumb(null)
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                HintLog.add(GpuLoadWatchdog.HANG_NOTICE, HintLog.Source.MODEL)
                runCatching { android.widget.Toast.makeText(appContext, GpuLoadWatchdog.HANG_NOTICE, android.widget.Toast.LENGTH_LONG).show() }
            }
            kotlinx.coroutines.delay(1200)
            AppRestart.restart(appContext)
            break
        }
    }

    /** stores + logs one load (adb logcat -s IrisLoad). */
    private fun recordLoad(model: LocalModel, backend: Backend, ms: Long, d: ModelDetails?, ok: Boolean, reason: String) {
        val r = LoadRecord(
            modelId = model.id,
            backend = backend.label,
            ms = ms,
            cache = LoadTelemetry.classify(backend, d?.cacheBefore),
            before = d?.cacheBefore,
            after = d?.cacheAfter,
            maxNumTokens = if (model.format == ModelFormat.LITERT) d?.contextLength ?: 0 else 0,
            ok = ok,
            at = System.currentTimeMillis(),
            reason = reason + (lastUnload?.let { I18n.s(R.string.engine_d7aeae, it) } ?: ""),
        )
        lastUnload = null
        if (ok) loadStats.put(r)
        val free = runCatching { android.os.StatFs(appContext.filesDir.path).availableBytes }.getOrNull()
        Log.i(LoadTelemetry.TAG, LoadTelemetry.logLine(model.fileName, r, free))
    }

    /** One greedy token, then forget it: pages the weights in and builds kernels before the first real reply. */
    private suspend fun warmUp(e: InferenceEngine) {
        e.generate(
            listOf(PromptMessage(PromptMessage.USER, "你好")),
            SamplingConfig(temperature = 0f, topP = 1f, topK = 1, minP = 0f, repeatPenalty = 1f, maxNewTokens = 1, disableThinking = true),
        ).collect {}
        e.resetContext()
    }

    suspend fun unload(reason: String = I18n.s(R.string.engine_c5271c)) = lifecycle.withLock {
        cancelAll()
        if (engine != null) {
            lastUnload = reason
            Log.i(LoadTelemetry.TAG, "unload: ${readyModel?.fileName ?: "?"} ($reason)")
        }
        generation.withLock {
            engine?.unload()
            engine = null
            crashMemory.clearResidentMoe()
            loadedPlan = null
            loadedPreferred = null
            idleJob?.cancel()
            _state.value = EngineState.Idle
        }
    }

    /** Reloads the current model, e.g. after changing context length or threads. */
    suspend fun reload() {
        val m = readyModel ?: return
        // 3.3.4：卸载→等内存→加载 整段登记为加载中，期间发消息会等它，不会先加载别的模型
        inFlight.run(m.path) {
            unload(I18n.s(R.string.engine_64ca9b))
            awaitMemorySettled()
            load(m, reason = I18n.s(R.string.engine_64ca9b))
        }
    }

    /** 3.3.1：重载时卸载后先等系统把内存还回来（最多约 3 秒），再按新参数做内存预检与加载。 */
    private suspend fun awaitMemorySettled() {
        val am = appContext.getSystemService(android.app.ActivityManager::class.java) ?: return
        var prev = -1L
        repeat(ReloadSettle.MAX_POLLS) {
            delay(ReloadSettle.STEP_MS)
            val mi = android.app.ActivityManager.MemoryInfo()
            runCatching { am.getMemoryInfo(mi) }.onFailure { return }
            if (ReloadSettle.settled(prev, mi.availMem)) {
                Log.i(LoadTelemetry.TAG, "reload: memory settled avail=${MemoryPreflight.gb(mi.availMem)}")
                return
            }
            prev = mi.availMem
        }
    }

    /** Loads the last used model if nothing is loaded (used by auto-load and the API). */
    suspend fun ensureLoaded(preferredFileName: String? = null, modeDefault: String? = null): Boolean {
        if (preferredFileName == null) {
            // a load is running (any model) → wait for it and answer with that model; never
            // cancel it to reload the previously used one. Follows a newer load started meanwhile.
            val awaited = inFlight.awaitInFlight()
            if (awaited != null) return awaited && state.value is EngineState.Ready
            if (state.value is EngineState.Ready) return true
        }
        models.refresh()
        val target = models.find(preferredFileName)
            ?: readyModel
            ?: models.find(modeDefault?.takeIf { it.isNotBlank() }) // 3.1.2 聊天 / 智能体默认模型（不在了 → 原逻辑）
            ?: defaultModel()
            ?: com.iris.localai.data.GetStarted.fallback(models.models.value, { it.fileName }, com.iris.localai.knowledge.KbEmbedModels::isEmbedFile) // Beta4：刚下载完、从没选过也能直接发
            ?: return false
        return load(target, reason = I18n.s(R.string.engine_4978ec))
    }

    /**
     * 4.0.0 Beta8：[ensureLoaded] 找不到任何可加载的聊天模型（已扫描过目录、没在加载、没有默认 / 上次 / 刚下载的）。
     * 发送前用它把消息留在输入框，不再先写进历史再报「请先加载模型」。拿不准时返回 false（照旧发送）。
     */
    fun nothingToLoad(modeDefault: String?): Boolean {
        if (!models.scanned) return false
        val st = state.value
        if (st is EngineState.Ready || st is EngineState.Loading || readyModel != null) return false
        return models.find(modeDefault?.takeIf { it.isNotBlank() }) == null && defaultModel() == null &&
            com.iris.localai.data.GetStarted.fallback(models.models.value, { it.fileName }, com.iris.localai.knowledge.KbEmbedModels::isEmbedFile) == null
    }

    /** 「默认模型」: the chosen default if still installed, else the last used model. */
    fun defaultModel(): LocalModel? =
        settings.current.defaultModelFile.takeIf { it.isNotBlank() }?.let { models.find(it) }
            ?: models.find(settings.current.lastModelFile)

    /**
     * Sampling for the loaded model: its own settings over the global defaults, and the resource
     * tier's threads / cores / priority. No pacing: speed is whatever those resources give.
     */
    fun samplingFor(
        disableThinking: Boolean,
        cfg: EffectiveModelConfig = effective(),
        contextShift: Boolean = false,
        keepTokens: Int = 4,
    ): SamplingConfig {
        // the plan of the backend the model really runs on (CPU or GPU/NPU profile set).
        var plan = threadPolicy.plan(tier, cfg.threads, readyDetails?.activeBackend)
        // 3.1：没手动指定线程、llama.cpp 跑 CPU、没发热 → 自动线程数（前几次回复轮流试）
        val m = readyModel
        val tuneKey = if (cfg.threads <= 0 && settings.current.autoThreads && m?.format == ModelFormat.GGUF &&
            readyDetails?.activeBackend == Backend.CPU && threadPolicy.thermalStatus == 0) "${m.fileName}|${tier.name}" else null
        val tuneBase = plan.threads
        val tuneMax = threadPolicy.performanceCores.coerceAtLeast(plan.threads)
        if (tuneKey != null) {
            val t = AutoThreads.threadsFor(tuneKey, tuneBase, tuneMax)
            if (t != plan.threads) plan = threadPolicy.plan(tier, t, readyDetails?.activeBackend)
        }
        return SamplingConfig(
            temperature = cfg.temperature,
            topP = cfg.topP,
            topK = cfg.topK,
            minP = cfg.minP,
            repeatPenalty = cfg.repeatPenalty,
            // 3.7.0：「过热暂停」及其「接近上限少算」整套删除（RJ 12-16），输出上限不再随温度收紧
            maxNewTokens = TokenLimit.resolve(cfg.maxNewTokens, cfg.contextLength, readyModel?.format == ModelFormat.GGUF),
            disableThinking = disableThinking,
            // 3.6.7：外部模型（thinkEffort = "remote"）的档位原样交给服务端，手机发热不影响云端
            thinkEffort = if (disableThinking) 0 else ThinkLevel.effort(settings.current.thinkLevel, readyDetails?.thinkEffort.orEmpty()),
            threads = plan.threads,
            repeatLastN = cfg.repeatLastN,
            presencePenalty = cfg.presencePenalty,
            frequencyPenalty = cfg.frequencyPenalty,
            seed = cfg.seed,
            contextShift = contextShift,
            keepTokens = keepTokens,
            resources = plan,
            autoTuneKey = tuneKey, autoTuneBase = tuneBase, autoTuneMax = tuneMax,
        )
    }

    /**
     * runs [block] as one registered request (see [ReloadGate]): a tier reload cannot start
     * while it runs, and if one is running it waits for it first ([onWaiting] true/false).
     * ChatViewModel wraps ensureLoaded → plan → generate in this so the reload can never slip in
     * between them.
     */
    suspend fun <T> request(onWaiting: (Boolean) -> Unit = {}, block: suspend () -> T): T =
        gate.request(onWaiting, block)

    /**
     * Runs one generation. Requests queue behind each other; collection cancellation stops the
     * native work promptly. 1.7.7: registered with [gate] (waits for a running tier reload, then
     * starts by itself); a model a failed reload left unloaded is loaded again first; a first reply
     * on a freshly loaded GPU/NPU backend that fails before any output is retried once on the CPU.
     * [owner] is who may stop it with [cancel] (default: a fresh owner, i.e. only collection
     * cancellation or [cancelAll] stop it).
     */
    fun generate(
        history: List<PromptMessage>,
        params: SamplingConfig,
        requester: Requester,
        owner: GenOwner = GenOwner(requester.name),
    ): Flow<GenEvent> = flow {
        ThermalCutoff.startOrRefuse()?.let { msg -> emit(GenEvent.Done(StopReason.ERROR, null, msg)); return@flow }
        gate.request(onWaiting = { w ->
            if (w) Log.i(RES_TAG, "request ($requester) queued: tier reload in progress, starts when it ends")
            else Log.i(RES_TAG, "request ($requester) released: tier reload finished, state=${state.value.javaClass.simpleName}")
        }) {
            recoverAfterFailedReload(requester)
            visionFallbackIfNeeded(history)
            var cpuRetried = false
            var degenRetried = false
            while (true) {
                var stopped = false
                var memPieces = 0
                // 3.4.1：开头先攒住（最多 32 个字），确认不是「HHHH…」再放出去；第二次（重试）不再检测
                val degen = if (degenRetried) null else CacheGuard.Degenerate()
                val held = ArrayList<GenEvent>()
                var degenerate = false
                val retryOnCpu = generateOnce(history, params, requester, owner, allowCpuRetry = !cpuRetried) { ev ->
                    if (degenerate) return@generateOnce // 取消后的剩余输出与结束事件都不要
                    if (degen != null && !degen.decided) {
                        if (ev is GenEvent.Piece) {
                            held += ev
                            if (degen.feed(ev.text)) {
                                degenerate = true
                                Log.w(GEN_TAG, "degenerate output at reply start (\"${ev.text.take(8)}\"…) → clear caches, reload, retry once")
                                runCatching { engine?.cancel() }
                                return@generateOnce
                            }
                            if (!degen.decided) return@generateOnce
                        } else {
                            degen.close()
                            held += ev
                        }
                        val out = held.toList(); held.clear()
                        for (x in out) emit(x)
                        return@generateOnce
                    }
                    // 3.4.1：生成途中每 32 段查一次内存，快不够时安全结束（保留已输出的），不让系统杀掉整个 App
                    if (!stopped && ev is GenEvent.Piece && ++memPieces % MemoryGuard.CHECK_EVERY == 0 && lowMemoryNow()) {
                        stopped = true
                        Log.w(GEN_TAG, "memory guard: low memory mid-reply → stop")
                        _notices.tryEmit(I18n.s(R.string.v341_lowmem_stop))
                        runCatching { engine?.cancel() }
                    }
                    emit(ev)
                }
                if (degenerate) {
                    degenRetried = true
                    val freed = runCatching { CacheGuard.clearAll(appContext.cacheDir) }.getOrDefault(0L)
                    Log.w(GEN_TAG, "degenerate: cleared ${freed shr 10} KB of kvprefix/opencl/les caches")
                    _notices.tryEmit(I18n.s(R.string.v341_degen_retry))
                    val m = readyModel
                    if (m != null) lifecycle.withLock { loadLocked(m, applyingTier = null, reason = I18n.s(R.string.v341_degen_retry)) }
                    continue
                }
                if (!retryOnCpu) break
                cpuRetried = true
                val m = readyModel
                val from = readyDetails?.activeBackend
                val ok = m != null && lifecycle.withLock { loadLocked(m, applyingTier = null, cpuOnly = true, reason = I18n.s(R.string.engine_d24275)) }
                if (!ok) {
                    emit(GenEvent.Done(StopReason.ERROR, null, "${from?.label ?: "GPU"} 上首次生成失败，回退 CPU 也失败：" +
                        ((state.value as? EngineState.Failed)?.message ?: I18n.s(R.string.chat_5d0468))))
                    break
                }
                Log.w(GEN_TAG, "first reply on ${from?.label} failed before any output → reloaded on CPU, retrying the same request")
                Log.w(RES_TAG, "backend FALLBACK: first reply on ${from?.label} failed before any output → now on CPU (this model's next reload tries ${from?.label} again)")
                _notices.tryEmit("${from?.label ?: "GPU"} 生成失败，已改用 CPU 重试")
            }
        }
    }

    /**
     * 3.4.1：带视觉投影（mmproj）的 GGUF 在 NPU（内置 llama.cpp NPU 运行库只能聊天）上收到图片时，
     * 自动改在 CPU 上重新加载（识图走 CPU），这一轮就能看图；之后重新加载会照常回到原设置。
     */
    private suspend fun visionFallbackIfNeeded(history: List<PromptMessage>) {
        val m = readyModel ?: return
        val d = readyDetails ?: return
        val hasProj = m.format == ModelFormat.GGUF && runCatching { mmprojFor(m, effective(m).mmproj) != null }.getOrDefault(false)
        if (!VisionRoute.needCpu(history.any { it.images.isNotEmpty() }, d.supportsVision, hasProj, d.activeBackend)) return
        Log.i(GEN_TAG, "vision: ${d.activeBackend.label} cannot read images → reloading ${m.fileName} on CPU for this picture")
        _notices.tryEmit(I18n.s(R.string.v341_vision_cpu))
        lifecycle.withLock { loadLocked(m, applyingTier = null, cpuOnly = true, reason = I18n.s(R.string.v341_vision_cpu)) }
    }

    /** 3.4.1：此刻内存是否快不够（[MemoryGuard.lowNow]）。外部模型不查。 */
    private fun lowMemoryNow(): Boolean = runCatching {
        if (readyModel?.format == ModelFormat.REMOTE) return@runCatching false
        val mi = android.app.ActivityManager.MemoryInfo()
        appContext.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(mi)
        MemoryGuard.lowNow(mi.availMem, mi.threshold, mi.lowMemory)
    }.getOrDefault(false)

    /** a failed tier reload (and failed restore) left no model: load it again for this request. */
    private suspend fun recoverAfterFailedReload(requester: Requester) {
        if (engine != null && state.value is EngineState.Ready) return
        val m = lostByReload ?: return
        Log.w(RES_TAG, "request ($requester): the last tier reload left no model loaded → loading ${m.fileName} again")
        load(m, reason = I18n.s(R.string.engine_689775))
    }

    /**
     * One attempt. Returns true when the caller should reload on the CPU and try again: the first
     * reply after a non-CPU load ended in ERROR before any output (that Done is then not emitted).
     */
    private suspend fun generateOnce(
        history: List<PromptMessage>,
        params: SamplingConfig,
        requester: Requester,
        owner: GenOwner,
        allowCpuRetry: Boolean,
        emit: suspend (GenEvent) -> Unit,
    ): Boolean = generation.withLock {
        val e = engine
        if (e == null) {
            val why = (state.value as? EngineState.Failed)?.message?.let { I18n.s(R.string.chat_fedfea, it) } ?: I18n.s(R.string.chat_5d0468)
            Log.w(GEN_TAG, "request ($requester) rejected: $why")
            emit(GenEvent.Done(StopReason.ERROR, null, why))
            return@withLock false
        }
        idleJob?.cancel()
        _busy.value = requester
        val guard = guardFirstGeneration
        if (guard != null) crashMemory.arm(guard.first, guard.second)
        crashMemory.residentMoeGenerating(true)
        // power / CPU evidence for this reply (logcat only).
        val plan = params.resources
        if (plan != null) telemetry.begin(plan.tier.short) { e.resourceThreadIds() }
        var tokens: Int? = null
        var tokPerSec: Float? = null
        // why the reply ended + reasoning vs. answer tokens, under logcat tag IrisGen.
        val acct = ReplyAccounting(
            startInThinking = readyDetails?.thinkingPrefilled == true && !params.disableThinking,
        )
        var pieces = 0
        var done: GenEvent.Done? = null
        var retry = false
        val t0 = System.currentTimeMillis()
        val run = ownership.begin(owner) // ended in the finally below
        try {
            e.generate(history, params).collect { ev ->
                when (ev) {
                    is GenEvent.Piece -> {
                        // a cancel that reached the engine before its native call started can
                        // be lost (MNN / LiteRT clear the flag at start): repeat it for this run only.
                        if (run.stopRequested) runCatching { e.cancel() }
                        pieces++; acct.onPiece(ev.text); telemetry.piece(); emit(ev)
                    }
                    is GenEvent.Done -> {
                        tokens = ev.stats?.generatedTokens; tokPerSec = ev.stats?.tokensPerSecond
                        done = ev
                        // an NPU-only file cannot be reloaded on the CPU; report the native error
                        // ("NPU 上首次生成失败：…") instead of a doomed CPU retry that hid it.
                        val npuOnly = readyModel?.let { it.format == ModelFormat.LITERT && BackendCapabilities.npuTarget(it.fileName) != null } == true
                        when (val d = FirstReplyFallback.decide(
                            allowRetry = allowCpuRetry, guardedBackend = guard?.second,
                            failedBeforeOutput = ev.reason == StopReason.ERROR && pieces == 0,
                            npuOnlyModel = npuOnly, error = ev.error,
                        )) {
                            FirstReplyFallback.Decision.RetryOnCpu -> retry = true
                            FirstReplyFallback.Decision.PassThrough -> emit(ev)
                            is FirstReplyFallback.Decision.Report -> {
                                Log.w(GEN_TAG, "first reply on NPU failed before any output (NPU-only model, no CPU fallback): ${ev.error}")
                                val reported = GenEvent.Done(ev.reason, ev.stats, d.message)
                                done = reported
                                emit(reported)
                            }
                        }
                    }
                }
            }
        } finally {
            ownership.end(run)
            val d = done
            Log.i(
                GEN_TAG,
                "[$owner/$requester ${readyDetails?.activeBackend?.label ?: "?"} ${System.currentTimeMillis() - t0}ms] " +
                    if (d == null) "reply end: reason=CANCELLED (collector gone) ${acct.describe(StopReason.CANCELLED, null, params.maxNewTokens, null)}"
                    else acct.describe(d.reason, d.stats?.generatedTokens, params.maxNewTokens, d.error) +
                        if (retry) " → retrying on CPU" else "",
            )
            if (plan != null) telemetry.end(tokens, tokPerSec)
            // 3.1：自动线程数记一次速度（只记正常结束、没降频的回复）
            params.autoTuneKey?.let { k ->
                if (done?.reason == StopReason.END || done?.reason == StopReason.MAX_TOKENS)
                    if (threadPolicy.thermalStatus == 0) runCatching { AutoThreads.report(k, params.autoTuneBase, params.autoTuneMax, params.threads, tokens, tokPerSec) }
            }
            // one line per reply for comparing tiers / backends on the phone (adb logcat -s IrisResource).
            Log.i(RES_TAG, ResourceLog.perReply(
                backend = readyDetails?.backend ?: "?", active = readyDetails?.activeBackend, plan = plan,
                loadedThreads = loadedPlan?.threads, engineLive = runCatching { e.livePolicy() }.getOrNull(),
                reason = done?.reason, tokens = tokens, tokPerSec = tokPerSec, gpuHint = readyDetails?.gpuHint,
            ))
            if (guard != null) { crashMemory.disarm(); guardFirstGeneration = null }
            crashMemory.residentMoeGenerating(false)
            _busy.value = null
            scheduleIdleUnload()
            tierReload.onGenerationFinished() // a deferred tier reload runs now
        }
        retry
    }

    /**
     * stops the running generation only if it belongs to [owner]; another owner's generation
     * (chat vs. API vs. speed test) is left alone, and a still-queued one is not touched (its owner
     * cancels its collection). True = the engine was asked to stop.
     */
    fun cancel(owner: GenOwner): Boolean = ownership.cancel(owner)

    /** the old global cancel, for load / unload only (whoever runs is stopped). */
    fun cancelAll() {
        ownership.cancelAll()?.let { Log.i(GEN_TAG, "cancelAll: stopped ($it)") }
    }

    /** owner of the speed test's generations ([benchmark]). */
    private val benchOwner = GenOwner("bench")

    /** 设置 › 测速 「停止」: stops only the speed test's own generation. */
    fun cancelBenchmark(): Boolean = cancel(benchOwner)

    /**
     * Kept for 设置 › 测速 「停止」 (SettingsViewModel.cancelBenchmark), its only remaining caller.
     * no longer global — stops the speed test's generation only.
     */
    @Deprecated("Not global any more: use cancel(owner), cancelBenchmark() or cancelAll()", ReplaceWith("cancelBenchmark()"))
    fun cancel() { cancelBenchmark() }

    private val loadGuard = Any()

    private inline fun publishLoad(
        owner: EngineState.Loading,
        update: (EngineState.Loading) -> EngineState,
    ): Boolean = synchronized(loadGuard) {
        val current = _state.value as? EngineState.Loading ?: return false
        if (current.request !== owner.request) return false
        _state.value = update(current)
        true
    }

    /**
     * 「取消加载」. The native load call itself cannot be interrupted, so the load is
     * abandoned: the UI is free at once (state Idle), nothing else may use the result, and when the
     * native call returns the half-loaded model is released immediately. A new load waits for that.
     */
    fun cancelLoad(): Boolean {
        val st = _state.value as? EngineState.Loading ?: return false
        if (st.applyingTier != null) return false   // a tier reload restores the model; never strand it
        if (!publishLoad(st) { EngineState.Idle }) return false
        Log.i(LoadTelemetry.TAG, "load cancelled by user: ${st.model.fileName} after ${(System.currentTimeMillis() - st.since) / 1000}s")
        // A second request for the same path may already be waiting on lifecycle.
        inFlight.end(st.request, false)
        _notices.tryEmit(LoadCancel.NOTICE)
        return true
    }

    /** how a tier change reaches the loaded model while it generates. */
    fun liveApplyMode(): LiveApply {
        val ready = state.value as? EngineState.Ready ?: return LiveApply.NEXT_REPLY
        // Both must agree: the format/backend rule and what the engine itself reports.
        val byRule = LiveResourcePolicy.mode(ready.model.format, ready.details.activeBackend)
        return LiveResourcePolicy.combine(byRule, engine?.liveApplyMode())
    }

    /**
     * called after the user picked [newTier] while a reply runs. Applies threads / cores /
     * priority to that reply when the engine supports it (GGUF on the CPU); otherwise the new tier
     * is only in the settings and takes effect with the next reply (or the next load).
     */
    fun applyTierLive(newTier: ResourceTier): TierApplyResult {
        val from = lastAppliedTier ?: loadedPlan?.tier
        lastAppliedTier = newTier
        val st = state.value
        val result = when {
            st is EngineState.Loading && st.applyingTier != null -> TierApplyResult.RELOADING
            st !is EngineState.Ready -> TierApplyResult.NO_MODEL
            else -> {
                val mode = liveApplyMode()
                val generating = _busy.value != null
                val plan = threadPolicy.plan(newTier, effective().threads, st.details.activeBackend)
                val e = engine
                // GGUF/CPU: only a running reply can take it; 1.7.5 MNN/CPU: idle or running.
                val attempt = mode == LiveApply.LIVE_POLICY || (mode == LiveApply.IMMEDIATE && generating)
                val liveOk = if (attempt && e != null) e.applyResourcesLive(plan) else null
                val threadsDiffer = loadedPlan?.threads != plan.threads
                // LiteRT-LM on the GPU / NPU is not reloaded for a speed change (see
                // ReloadRules.tierReloadsLiteRt) — the new tier is used by its next load.
                LiveResourcePolicy.result(mode, generating, liveOk, threadsDiffer).let { r ->
                    if (r == TierApplyResult.RELOAD && st.model.format == ModelFormat.LITERT &&
                        !ReloadRules.tierReloadsLiteRt(st.details.activeBackend)) TierApplyResult.NEXT_LOAD else r
                }
            }
        }
        Log.i(RES_TAG, "tier change ${from?.short ?: "?"}→${newTier.short}: ${result.name} (${LiveResourcePolicy.statusText(result)})")
        telemetry.tierChanged(from?.short ?: "?", newTier.short, result)
        _tierApply.value = result
        return result
    }

    /** does the current tier need the resident model reloaded? null = nothing loaded. */
    private fun decideTierReload(): TierReloadDecision? {
        val ready = state.value as? EngineState.Ready ?: return null
        val loaded = loadedPlan ?: return null
        val cfg = effective(ready.model)
        val next = threadPolicy.plan(tier, cfg.threads, ready.details.activeBackend)
        val nextPreferred = runCatching { preferredBackend(ready.model, cfg) }.getOrNull()
        return TierReloadPolicy.decide(
            ready.model.format, ready.details.activeBackend, loaded, next, loadedPreferred, nextPreferred, engine?.livePolicy(),
        )
    }

    /**
     * reloads the resident model with the current tier, bypassing [load]'s same-model early
     * return. Never cancels a reply: if one is running it reports DEFERRED_BUSY and the scheduler
     * retries when it ends. The conversation lives in the app, so nothing is lost; engines without
     * a restored KV cache (MNN) simply prefill the history again on the next message.
     */
    private suspend fun reloadForTier(): TierReloadResult = lifecycle.withLock {
        val ready = state.value as? EngineState.Ready ?: return@withLock TierReloadResult.SKIPPED
        if (_busy.value != null) return@withLock TierReloadResult.DEFERRED_BUSY
        val d = decideTierReload()
        if (d == null || !d.reload) return@withLock TierReloadResult.SKIPPED
        // a request that has started (even one still before the generation lock) wins; the
        // reload runs when the last request ends (gate.onIdle → scheduler).
        if (!gate.tryBeginReload()) {
            Log.i(RES_TAG, "tier reload deferred: ${gate.requests} request(s) in progress")
            return@withLock TierReloadResult.DEFERRED_BUSY
        }
        try {
            val t = tier
            val prevTier = loadedPlan?.tier
            val from = TierReloadPolicy.describe(loadedPlan)
            Log.i(RES_TAG, "tier reload APPLYING: ${ready.model.fileName} (${ready.model.format}/${ready.details.activeBackend}) changed=${d.changed} from [$from]")
            val started = System.currentTimeMillis()
            val ok = loadLocked(ready.model, applyingTier = t)
            val ms = System.currentTimeMillis() - started
            if (ok) {
                val now = readyDetails
                Log.i(RES_TAG, "tier reload APPLIED in ${ms}ms: ${ready.model.fileName} backend=${now?.activeBackend} [${TierReloadPolicy.describe(loadedPlan)}]")
                if (loadedPlan?.tier == tier) _tierApply.value = TierApplyResult.RELOADED
                TierReloadResult.APPLIED
            } else {
                val err = (state.value as? EngineState.Failed)?.message ?: I18n.s(R.string.engine_974e74)
                Log.w(RES_TAG, "tier reload FAILED after ${ms}ms: $err")
                // never leave the user without a model: load it again with the tier it ran on,
                // and put the setting back so card, plan and model agree.
                val restored = prevTier != null && loadLocked(ready.model, applyingTier = null, tierOverride = prevTier, reason = I18n.s(R.string.engine_694905))
                if (restored) {
                    Log.w(RES_TAG, "tier reload: restored ${ready.model.fileName} with previous tier ${prevTier.short}; setting reverted")
                    settings.update { it.copy(resourceTier = prevTier.ordinal) }
                    _tierApply.value = TierApplyResult.RELOAD_FAILED
                    _notices.tryEmit(I18n.s(R.string.engine_549f7f, t.label, err.lineSequence().first(), prevTier.label))
                } else {
                    lostByReload = ready.model
                    Log.w(RES_TAG, "tier reload: restore with previous tier failed too; next request loads again")
                    _notices.tryEmit(I18n.s(R.string.engine_e87a0d, t.label, err.lineSequence().first()))
                }
                TierReloadResult.FAILED
            }
        } finally {
            gate.endReload()
        }
    }

    /**
     * Speed test on the loaded model: the same ~300-token prompt and 64 greedy tokens per thread
     * count, each with an empty KV cache so prefill is measured in full. A short warm-up run first
     * keeps page-in / kernel compilation out of the numbers.
     */
    /** 3.1：上次测速的长提示与温度（[benchmark] 结束时写）。 */
    @Volatile var lastBenchExtra: BenchExtra = BenchExtra()

    suspend fun benchmark(threadCounts: List<Int>, onStep: (done: Int, total: Int) -> Unit): List<BenchResult> {
        if (threadCounts.isEmpty()) return emptyList()
        val temp0 = ThermalGovernor.tempC
        val prompt = buildString {
            append("下面是一段测试文字，请忽略它的内容。")
            repeat(12) { append("本地大模型在手机上运行时，预填充速度取决于矩阵乘法吞吐，解码速度取决于内存带宽。") }
            append("\n请从 1 开始用阿拉伯数字连续数下去，用逗号分隔，不要说别的。")
        }
        val history = listOf(PromptMessage(PromptMessage.USER, prompt))
        fun params(t: Int, n: Int) = SamplingConfig(
            temperature = 0f, topP = 1f, topK = 1, minP = 0f, repeatPenalty = 1f,
            maxNewTokens = n, disableThinking = true, threads = t,
        )
        suspend fun run(t: Int, n: Int): GenerationStats? {
            resetContext()
            var stats: GenerationStats? = null
            var err: String? = null
            generate(history, params(t, n), Requester.CHAT, benchOwner).collect { ev ->
                if (ev is GenEvent.Done) { stats = ev.stats; err = ev.error }
            }
            err?.let { throw EngineException(it) }
            return stats
        }
        val total = threadCounts.size + 2
        onStep(0, total)
        run(threadCounts.first(), 8) // warm-up
        val out = ArrayList<BenchResult>()
        threadCounts.forEachIndexed { i, t ->
            val s = run(t, 64)
            onStep(i + 2, total)
            if (s != null) {
                val pre = (s.promptTokens - s.reusedTokens).coerceAtLeast(0)
                out += BenchResult(
                    threads = t,
                    promptTokens = pre,
                    prefillTps = if (s.prefillMs > 0) pre * 1000f / s.prefillMs else 0f,
                    decodeTps = s.tokensPerSecond,
                    firstTokenMs = s.prefillMs,
                )
            }
        }
        // 3.1：长提示预填充（用解码最快的线程数），更接近角色卡 / 智能体的真实开销
        val bestT = out.maxByOrNull { it.decodeTps }?.threads ?: threadCounts.first()
        val longHistory = listOf(PromptMessage(PromptMessage.USER, buildString {
            append("下面是一段测试文字，请忽略它的内容。")
            repeat(60) { append("本地大模型在手机上运行时，预填充速度取决于矩阵乘法吞吐，解码速度取决于内存带宽。") }
            append("\n只回答：好。")
        }))
        resetContext()
        var ls: GenerationStats? = null
        runCatching {
            generate(longHistory, params(bestT, 4), Requester.CHAT, benchOwner).collect { ev -> if (ev is GenEvent.Done) ls = ev.stats }
        }
        onStep(total, total)
        val lp = ls?.let { (it.promptTokens - it.reusedTokens).coerceAtLeast(0) } ?: 0
        lastBenchExtra = BenchExtra(
            longTokens = lp,
            longPrefillTps = ls?.let { if (it.prefillMs > 0) lp * 1000f / it.prefillMs else 0f } ?: 0f,
            longFirstMs = ls?.prefillMs ?: 0,
            tempStart = temp0, tempEnd = ThermalGovernor.tempC,
        )
        resetContext()
        return out
    }

    suspend fun resetContext() {
        generation.withLock { engine?.resetContext() }
    }

    /**
     * 3.4.0「测最快配置」的一次测量：固定短提示（约 120 token）+ 生成 [newTokens] 个 token，
     * 空 KV 起步，返回预填 / 生成速度。[threads] = 0 跟随档位。
     */
    suspend fun benchOnce(threads: Int, newTokens: Int = SpeedTuneMath.GEN_TOKENS): BenchResult? {
        val history = listOf(PromptMessage(PromptMessage.USER, SpeedTuneMath.PROMPT))
        val params = SamplingConfig(
            temperature = 0f, topP = 1f, topK = 1, minP = 0f, repeatPenalty = 1f,
            maxNewTokens = newTokens, disableThinking = true, threads = threads,
        )
        resetContext()
        var stats: GenerationStats? = null
        var err: String? = null
        generate(history, params, Requester.CHAT, benchOwner).collect { ev ->
            if (ev is GenEvent.Done) { stats = ev.stats; err = ev.error }
        }
        resetContext()
        err?.let { throw EngineException(it) }
        val s = stats ?: return null
        val pre = (s.promptTokens - s.reusedTokens).coerceAtLeast(0)
        return BenchResult(
            threads = threads, promptTokens = pre,
            prefillTps = if (s.prefillMs > 0) pre * 1000f / s.prefillMs else 0f,
            decodeTps = s.tokensPerSecond, firstTokenMs = s.prefillMs,
        )
    }

    /** 新对话 — keeps the KV cache where the engine reuses a common prefix by itself (system prompt). */
    suspend fun resetForNewChat() {
        generation.withLock { engine?.takeUnless { it.reusesCommonPrefix }?.resetContext() }
    }

    /** Restart the idle countdown (also call on user activity such as typing). */
    fun touch() = scheduleIdleUnload()

    private fun scheduleIdleUnload() {
        idleJob?.cancel()
        val minutes = settings.current.idleUnloadMinutes
        if (minutes <= 0 || state.value !is EngineState.Ready) return
        idleJob = scope.launch {
            delay(minutes * 60_000L)
            // also not while a request is registered (between ensureLoaded and generate it
            // holds no lock yet) or a tier reload owns the engine — unloading there made that
            // request fail with 「模型未加载」.
            if (IdleUnloadRule.canUnload(busy.value != null, generation.isLocked, gate.requests, gate.reloading.value)) {
                idleJob = null // unload() must not cancel the coroutine it is running in
                Log.i(TAG, "idle for $minutes min → unloading model")
                unload(I18n.s(R.string.engine_0cbbff, minutes))
            }
        }
    }

    private companion object {
        val SAFE_MODE_NOTICE: String get() = I18n.s(R.string.engine_b46cdd)
        const val TAG = "EngineManager"
        const val RES_TAG = "IrisResource"
        /** end-of-reply reason + thinking / answer tokens. */
        const val GEN_TAG = "IrisGen"
    }
}
