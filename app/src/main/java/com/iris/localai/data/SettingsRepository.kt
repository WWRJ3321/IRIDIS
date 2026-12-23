package com.iris.localai.data

import com.iris.localai.engine.Backend
import com.iris.localai.engine.geniex.GenieX
import com.iris.localai.engine.geniex.GgufEngineRule
import com.iris.localai.engine.resources.ResourcePlanner
import com.iris.localai.engine.resources.ResourceTier
import com.iris.localai.engine.resources.ThermalCutoff
import com.iris.localai.engine.resources.ThermalGovernor
import com.iris.localai.engine.resources.TierProfiles
import com.iris.localai.files.FileViewStyle
import com.iris.localai.ui.theme.BackgroundImage
import com.iris.localai.ui.theme.IrisPalette
import com.iris.localai.ui.theme.IrisStyle
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** Settings persisted as one JSON blob in SharedPreferences; unknown/old keys are tolerated. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("iris_settings_v2", Context.MODE_PRIVATE)
    // 3.3.4：coerceInputValues 让类型不符/非法枚举的字段退回默认值，而不是整份设置解码失败。
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val lock = Any()

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    init { com.iris.localai.prompts.Prompts.overrides = _settings.value.promptOverrides }

    /**
     * Atomic read-modify-write. The engine (background threads) and the UI both update settings;
     * without the lock two concurrent updates could drop one another's change, and the older
     * value could be the one persisted.
     */
    fun update(block: (AppSettings) -> AppSettings) {
        synchronized(lock) {
            val next = block(_settings.value).sanitized()
            if (next == _settings.value) return
            _settings.value = next
            com.iris.localai.prompts.Prompts.overrides = next.promptOverrides
            prefs.edit().putString(KEY, json.encodeToString(AppSettings.serializer(), next)).apply()
        }
    }

    /**
     * 设置整理: 「恢复默认」 on 设置 › 生成 — sampling, answer length and reasoning budget only.
     * Keys and default values are unchanged; what used to be reset together with them (context
     * length, load options, default backends) now has its own reset on its own page.
     */
    fun resetGeneration() = update {
        val d = AppSettings()
        it.copy(
            temperature = d.temperature, topP = d.topP, topK = d.topK, minP = d.minP,
            repeatPenalty = d.repeatPenalty, maxNewTokens = d.maxNewTokens,
            repeatLastN = d.repeatLastN, presencePenalty = d.presencePenalty,
            frequencyPenalty = d.frequencyPenalty, seed = d.seed, thinkingBudget = d.thinkingBudget,
        )
    }

    /** 「恢复默认」 on 设置 › 模型与加载 — default backends and load options. */
    fun resetLoadOptions() = update {
        val d = AppSettings()
        it.copy(
            flashAttention = d.flashAttention, llamaGpu = d.llamaGpu, kvQuant = d.kvQuant,
            kvCacheType = 0, batchSize = d.batchSize, useMmap = d.useMmap, warmup = d.warmup,
            defaultBackends = emptyMap(),
        )
    }

    /** 「恢复默认」 of 加载选项 on 设置 › 生成 (backends stay; they live on 模型与加载). */
    fun resetLoadTuning() = update {
        val d = AppSettings()
        it.copy(flashAttention = d.flashAttention, kvQuant = d.kvQuant, kvCacheType = d.kvCacheType.takeIf { k -> k >= 0 } ?: if (d.kvQuant) 1 else 0, batchSize = d.batchSize, useMmap = d.useMmap, warmup = d.warmup)
    }

    /** 「恢复默认」 on 设置 › 上下文与记忆. */
    fun resetContext() = update {
        val d = AppSettings()
        it.copy(
            contextLength = d.contextLength, contextStrategy = d.contextStrategy,
            contextKeepTurns = d.contextKeepTurns, summaryTriggerPercent = d.summaryTriggerPercent,
        )
    }

    private fun read(): AppSettings = prefs.getString(KEY, null)
        ?.let { raw ->
            runCatching { json.decodeFromString(AppSettings.serializer(), raw) }
                // 3.3.4：解码失败先把原文备份到 "${KEY}_bad"，再退回默认值，避免下次写入时覆盖丢失。
                .onFailure { runCatching { prefs.edit().putString("${KEY}_bad", raw).apply() } }
                .getOrNull()
        }
        ?.migrated()
        ?.retired373()
        ?.sanitized()
        ?: AppSettings().migrated()

    private companion object {
        const val KEY = "settings"
    }
}

/**
 * 3.7.3（RJ 12-18 砍功能）：界面上去掉的设置，老用户改过的值读出来时一律回到默认——
 * Min-P、惩罚窗口、Presence / Frequency 惩罚、固定随机种子、思考预算、聊天 / 智能体默认模型、识图清晰度。
 * 不放进 [sanitized]：本地 API 每次请求带的 min_p / seed 等仍按请求生效。
 */
fun AppSettings.retired373(): AppSettings {
    val d = AppSettings()
    return copy(
        minP = d.minP, repeatLastN = d.repeatLastN, presencePenalty = d.presencePenalty,
        frequencyPenalty = d.frequencyPenalty, seed = d.seed, thinkingBudget = d.thinkingBudget,
        chatDefaultModelFile = "", agentDefaultModelFile = "", visionSide = d.visionSide,
    )
}

/** NaN-safe clamp: a corrupted or hand-edited value never reaches the native samplers. */
internal fun Float.clampOr(min: Float, max: Float, fallback: Float): Float =
    if (isNaN()) fallback else coerceIn(min, max)

/** Every field brought into its valid range (also used for values that arrive over the API). */
fun AppSettings.sanitized(): AppSettings {
    val d = AppSettings()
    return copy(
        temperature = temperature.clampOr(0f, 2f, d.temperature),
        topP = topP.clampOr(0.05f, 1f, d.topP),
        topK = topK.coerceIn(0, 200),
        minP = minP.clampOr(0f, 0.5f, d.minP),
        repeatPenalty = repeatPenalty.clampOr(1f, 2f, d.repeatPenalty),
        maxNewTokens = TokenLimit.sanitize(maxNewTokens),
        contextLength = contextLength.coerceIn(CtxScale.MIN, CtxScale.MAX),
        threads = threads.coerceIn(0, 12),
        powerMode = powerMode.coerceIn(0, 2),
        targetTps = targetTps.coerceIn(0, 60),
        thermalLimitC = ThermalGovernor.sanitize(thermalLimitC),
        thermalCutoffC = ThermalCutoff.sanitize(thermalCutoffC),
        liteRtBackend = liteRtBackend.coerceIn(0, 2),
        mnnBackend = mnnBackend.coerceIn(0, 1),
        idleUnloadMinutes = idleUnloadMinutes.coerceIn(0, 240),
        apiPort = apiPort.coerceIn(1024, 65535),
        ttsSpeed = ttsSpeed.clampOr(0.5f, 2f, d.ttsSpeed),
        ttsSpeakerId = ttsSpeakerId.coerceIn(0, 102),
        asrLanguage = asrLanguage.takeIf { it.isNotBlank() && it != "ja" && it != "ko" } ?: d.asrLanguage, // 日语 / 韩语 removed
        asrPack = asrPack.ifBlank { d.asrPack },
        ttsPack = ttsPack.ifBlank { d.ttsPack },
        lastModelFile = lastModelFile?.takeIf { it.isNotBlank() },
        bargeInSensitivity = bargeInSensitivity.coerceIn(0, 2),
        chatTextScale = ChatTextScale.sanitize(chatTextScale),
        promptOverrides = promptOverrides.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }.mapValues { it.value.take(8000) },
        // three tiers (「全部」 removed); a stale 3 lands on HIGH (= 2), see migrated().
        resourceTier = resourceTier.coerceIn(-1, ResourceTier.entries.size - 1),
        tierProfiles = TierProfiles.sanitize(tierProfiles),
        thinkingBudget = thinkingBudget.coerceIn(0, 32768),
        thinkLevel = thinkLevel.coerceIn(0, 3),
        defaultBackends = defaultBackends.filter { (k, v) ->
            ModelFormat.entries.any { it.name == k } && Backend.parse(v) != null
        },
        kvCacheType = kvCacheType.coerceIn(-1, 2),
        ggufEngine = GenieX.parseEngine(ggufEngine) ?: d.ggufEngine,
        repeatLastN = repeatLastN.coerceIn(0, 2048),
        presencePenalty = presencePenalty.clampOr(-2f, 2f, d.presencePenalty),
        frequencyPenalty = frequencyPenalty.clampOr(-2f, 2f, d.frequencyPenalty),
        seed = seed.coerceAtLeast(-1),
        batchSize = batchSize.coerceIn(0, 2048),
        contextStrategy = contextStrategy.coerceIn(0, ContextStrategy.entries.size - 1),
        contextKeepTurns = contextKeepTurns.coerceIn(1, 64),
        summaryTriggerPercent = summaryTriggerPercent.coerceIn(40, 95),
        visualEffects = visualEffects.coerceIn(-1, 2),
        themePalette = themePalette.takeIf { IrisPalette.isValid(it) } ?: d.themePalette,
        uiStyle = uiStyle.takeIf { IrisStyle.isValid(it) } ?: d.uiStyle,
        backgroundImage = backgroundImage.takeIf { BackgroundImage.isValidName(it) } ?: "",
        backgroundBlur = backgroundBlur.coerceIn(0, BackgroundImage.MAX_BLUR_DP),
        backgroundScrim = backgroundScrim.coerceIn(0, BackgroundImage.MAX_SCRIM),
        fileViewStyle = FileViewStyle.parse(fileViewStyle).name,
    )
}

/**
 * One-time moves of ≤ 1.7.0 settings (idempotent; a fresh install goes through it too):
 *  - 功耗档位 / 速率 target → resource tier ([com.iris.localai.engine.resources.ResourcePlanner.migrateLegacy]);
 *  - the scattered backend switches → one default backend per engine (GGUF OpenCL switch → GPU,
 *    LiteRT 自动/CPU/GPU, MNN CPU/OpenCL); NPU files still default to NPU through 自动;
 *  - KV Q8 switch → KV cache type; glass switch → 视觉效果 (on = 均衡, off = 省电);
 *  - 1.7.8: resource tier 「全部」 (3) → 高 (2).
 */
fun AppSettings.migrated(): AppSettings {
    var s = this
    if (s.resourceTier < 0) {
        s = s.copy(resourceTier = ResourcePlanner.migrateLegacy(s.powerMode, s.targetTps).ordinal)
    }
    // 「全部」 (ordinal 3) was removed → 高.
    if (s.resourceTier >= ResourceTier.entries.size) {
        s = s.copy(resourceTier = ResourceTier.HIGH.ordinal)
    }
    if (!s.backendsMigrated) {
        val m = s.defaultBackends.toMutableMap()
        if (s.llamaGpu) m.putIfAbsent(ModelFormat.GGUF.name, "GPU")
        when (s.liteRtBackend) {
            1 -> m.putIfAbsent(ModelFormat.LITERT.name, "CPU")
            2 -> m.putIfAbsent(ModelFormat.LITERT.name, "GPU")
        }
        if (s.mnnBackend == 1) m.putIfAbsent(ModelFormat.MNN.name, "GPU")
        s = s.copy(defaultBackends = m, backendsMigrated = true)
    }
    // hf-mirror was only the default; 自动 now picks 魔搭 / hf-mirror / HF. A chosen HF 官方 stays.
    if (!s.downloadSourceMigrated) {
        s = s.copy(downloadSource = if (s.downloadSource == DownloadSource.HF_MIRROR) DownloadSource.AUTO else s.downloadSource, downloadSourceMigrated = true)
    }
    if (!s.thermalDefaults5) s = s.thermalDefaults5Migrated()
    if (s.kvCacheType < 0) s = s.copy(kvCacheType = if (s.kvQuant) 1 else 0)
    if (s.visualEffects < 0) s = s.copy(visualEffects = if (s.glassEffects) 1 else 0)
    // 「GGUF 默认引擎 = GenieX」 is gone; the backend decides (NPU = GenieX). Keep the user's choice as the GGUF default backend.
    if (GenieX.parseEngine(s.ggufEngine) == GenieX.ENGINE_GENIEX) {
        val b = GgufEngineRule.migrateDefaultBackend(s.ggufEngine, s.defaultBackends[ModelFormat.GGUF.name])
        s = s.copy(
            defaultBackends = if (b != null) s.defaultBackends + (ModelFormat.GGUF.name to b) else s.defaultBackends,
            ggufEngine = GenieX.ENGINE_LLAMA,
        )
    }
    // 3.4.6：「液态玻璃」风格已移除，选过它的用户换成柔光。
    if (s.uiStyle == IrisStyle.REMOVED_LIQUID) s = s.copy(uiStyle = IrisStyle.SOFT.id)
    return s
}

/**
 * 4.0.0 Beta5 第 2 包（#42）：以前默认「无限制」（存 0），老用户大多没动过。两根都是 0 的一次性改成新默认 44 / 48；
 * 只开了一根的说明自己调过，原样保留。之后用户再拉回无限制（要确认）也不会被改回。Pure（V4000027Test）。
 */
fun AppSettings.thermalDefaults5Migrated(): AppSettings {
    val d = AppSettings()
    val bothOff = thermalLimitC <= 0 && thermalCutoffC <= 0
    return if (bothOff) copy(thermalLimitC = d.thermalLimitC, thermalCutoffC = d.thermalCutoffC, thermalDefaults5 = true)
    else copy(thermalDefaults5 = true)
}
