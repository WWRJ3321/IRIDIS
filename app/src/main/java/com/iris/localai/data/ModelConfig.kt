package com.iris.localai.data

import com.iris.localai.engine.MoeLoad
import com.iris.localai.engine.geniex.GenieX
import com.iris.localai.engine.geniex.GgufEngineRule
import android.content.Context
import com.iris.localai.engine.Backend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * per-model settings, keyed by model id (file / folder name). Every field is nullable:
 * null = follow the global default in [AppSettings]. "恢复默认" simply deletes the entry.
 */
@Serializable
data class ModelOverrides(
    /** "CPU" / "GPU" / "NPU"; null = the format's default backend (usually 自动). */
    val backend: String? = null,
    val contextLength: Int? = null,
    val maxNewTokens: Int? = null,
    val temperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val minP: Float? = null,
    val repeatPenalty: Float? = null,
    val repeatLastN: Int? = null,
    val presencePenalty: Float? = null,
    val frequencyPenalty: Float? = null,
    /** -1 = random. */
    val seed: Int? = null,
    /** 0 = follow the resource tier. */
    val threads: Int? = null,
    /** 0 = follow the resource tier. */
    val batchSize: Int? = null,
    /** 0 = F16, 1 = Q8_0, 2 = Q4_0. */
    val kvCacheType: Int? = null,
    val flashAttention: Boolean? = null,
    val useMmap: Boolean? = null,
    val warmup: Boolean? = null,
    val thinking: Boolean? = null,
    /** Replaces the global 自定义指令 for this model when non-null. */
    val systemPrompt: String? = null,
    /**
     * 2.2.0, GGUF only: "llama" / "geniex". No longer chosen anywhere; kept only so old values can be read
     * and migrated once ([com.iris.localai.engine.geniex.GgufEngineRule.migrate] turns it into a backend and drops it).
     */
    val engine: String? = null,
    /** 2.2.17, GGUF: vision projector file name in the model's folder; "" = 不使用; null = 自动配对. */
    val mmproj: String? = null,
    /** 2.5.0-beta9, GGUF with MTP layers: MTP 加速（实验）. null = off (default). */
    val mtp: Boolean? = null,
    /** 2.5.1, GGUF MoE: 专家按需加载。null = 自动（MoE 且内存预检不足时开）。 */
    val moeCpu: Boolean? = null,
    /** 2.5.1, GGUF MoE: 激活专家数，0 / null = 模型默认。 */
    val expertUsed: Int? = null,
    /** 2.5.4, GGUF qwen35moe: LES 前瞻专家调度。null = 自动（专家按需加载生效时开）。 */
    val les: Boolean? = null,
) {
    val isEmpty: Boolean get() = this == ModelOverrides()

    fun sanitized(): ModelOverrides = copy(
        backend = Backend.parse(backend)?.name,
        contextLength = contextLength?.coerceIn(CtxScale.MIN, CtxScale.MAX),
        maxNewTokens = maxNewTokens?.let { TokenLimit.sanitize(it) },
        temperature = temperature?.clampOr(0f, 2f, 0.7f),
        topP = topP?.clampOr(0.05f, 1f, 0.95f),
        topK = topK?.coerceIn(0, 200),
        minP = minP?.clampOr(0f, 0.5f, 0.05f),
        repeatPenalty = repeatPenalty?.clampOr(1f, 2f, 1.1f),
        repeatLastN = repeatLastN?.coerceIn(0, 2048),
        presencePenalty = presencePenalty?.clampOr(-2f, 2f, 0f),
        frequencyPenalty = frequencyPenalty?.clampOr(-2f, 2f, 0f),
        seed = seed?.coerceAtLeast(-1),
        threads = threads?.coerceIn(0, 16),
        batchSize = batchSize?.coerceIn(0, 2048),
        kvCacheType = kvCacheType?.coerceIn(0, 2),
        engine = GenieX.parseEngine(engine),
        expertUsed = expertUsed?.coerceIn(0, MoeLoad.MAX_EXPERTS_UI),
    )

    /** Keys whose change only takes effect after reloading the model. */
    fun loadSignature(): List<Any?> = listOf(backend, contextLength, batchSize, kvCacheType, flashAttention, useMmap, threads, mmproj, mtp, moeCpu, expertUsed, les)
}

/**
 * vc339: whether 模型配置 should offer 「重新加载以应用」. Sampling (temperature, top-p/k, penalties,
 * seed, 最大输出, 思考, 系统提示) is read on every request (EngineManager.samplingFor), so only a
 * change in [ModelOverrides.loadSignature] since the model was loaded needs a reload. Pure.
 */
object ReloadHint {
    /** [loaded] = signature recorded when the resident model loaded (null = unknown → offer it). */
    fun needed(loaded: List<Any?>?, current: ModelOverrides): Boolean = loaded == null || loaded != current.loadSignature()
}

/** Global defaults + one model's overrides, fully resolved. */
data class EffectiveModelConfig(
    /** null = 自动. */
    val backend: Backend?,
    val contextLength: Int,
    val maxNewTokens: Int,
    val temperature: Float,
    val topP: Float,
    val topK: Int,
    val minP: Float,
    val repeatPenalty: Float,
    val repeatLastN: Int,
    val presencePenalty: Float,
    val frequencyPenalty: Float,
    val seed: Int,
    val threads: Int,
    val batchSize: Int,
    val kvCacheType: Int,
    val flashAttention: Boolean,
    val useMmap: Boolean,
    val warmup: Boolean,
    val thinking: Boolean,
    val systemPrompt: String,
    /** [ModelOverrides.mmproj] as is (null = 自动). */
    val mmproj: String? = null,
    /** MTP speculative decoding requested (only used when the GGUF has MTP layers). */
    val mtp: Boolean = false,
    /** [ModelOverrides.moeCpu] as is (null = 自动). */
    val moeCpu: Boolean? = null,
    /** 激活专家数，0 = 模型默认. */
    val expertUsed: Int = 0,
    /** [ModelOverrides.les] as is (null = 自动). */
    val les: Boolean? = null,
) {
    companion object {
        /** 3.6.6：外部模型默认上下文（与 RemoteEngine.CONTEXT 相同）。 */
        const val REMOTE_CONTEXT = 65536

        fun resolve(s: AppSettings, format: ModelFormat?, o: ModelOverrides?): EffectiveModelConfig {
            val m = o ?: ModelOverrides()
            val formatDefault = format?.let { Backend.parse(s.defaultBackends[it.name]) }
            return EffectiveModelConfig(
                backend = Backend.parse(m.backend) ?: formatDefault,
                // 3.6.6：外部模型不跟本机的全局上下文（默认 4096）走：没单独设过就按 64K，单独设了按设的（最多 512K）
                contextLength = m.contextLength ?: if (format == ModelFormat.REMOTE) REMOTE_CONTEXT else s.contextLength,
                maxNewTokens = m.maxNewTokens ?: s.maxNewTokens,
                temperature = m.temperature ?: s.temperature,
                topP = m.topP ?: s.topP,
                topK = m.topK ?: s.topK,
                minP = m.minP ?: s.minP,
                repeatPenalty = m.repeatPenalty ?: s.repeatPenalty,
                repeatLastN = m.repeatLastN ?: s.repeatLastN,
                presencePenalty = m.presencePenalty ?: s.presencePenalty,
                frequencyPenalty = m.frequencyPenalty ?: s.frequencyPenalty,
                seed = m.seed ?: s.seed,
                threads = m.threads ?: s.threads,
                batchSize = m.batchSize ?: s.batchSize,
                kvCacheType = m.kvCacheType ?: s.kvCacheType.coerceAtLeast(0),
                flashAttention = m.flashAttention ?: s.flashAttention,
                useMmap = m.useMmap ?: s.useMmap,
                warmup = m.warmup ?: s.warmup,
                thinking = m.thinking ?: s.deepThinking,
                systemPrompt = m.systemPrompt ?: s.systemPrompt,
                mmproj = m.mmproj,
                mtp = m.mtp ?: false,
                moeCpu = m.moeCpu ?: MoeLoad.DEFAULT_ON, // 3.3.3：默认开（RJ 12-06）
                expertUsed = m.expertUsed ?: 0,
                les = m.les,
            )
        }
    }
}

/** Per-model overrides, one small JSON file, written atomically. */
/** 3.4.4（I-016）：「测最快配置」进行中的标记——测的是哪个模型、它原来的设置。 */
@Serializable
data class TuneMarker(val id: String, val original: ModelOverrides = ModelOverrides())

class ModelConfigRepository(dir: File) {
    constructor(context: Context) : this(context.filesDir)
    private val file = File(dir, "model_configs.json")
    /** 测速时先把原设置记在这里；测完删掉。进程在测速中被杀（原生层崩溃）时，下次启动按它写回原设置。 */
    private val tuneFile = File(dir, "model_configs.tuning.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val serializer = MapSerializer(String.serializer(), ModelOverrides.serializer())
    private val lock = Any()
    private val _configs = MutableStateFlow(restoreUnfinishedTune(read()))
    val configs: StateFlow<Map<String, ModelOverrides>> = _configs.asStateFlow()

    fun get(modelId: String?): ModelOverrides = modelId?.let { _configs.value[it] } ?: ModelOverrides()

    fun update(modelId: String, block: (ModelOverrides) -> ModelOverrides) = synchronized(lock) {
        val next = GgufEngineRule.migrate(block(get(modelId)).sanitized())
        val map = _configs.value.toMutableMap()
        if (next.isEmpty) map.remove(modelId) else map[modelId] = next
        if (map == _configs.value) return@synchronized
        _configs.value = map
        write(map)
    }

    fun reset(modelId: String) = update(modelId) { ModelOverrides() }

    /** 测速开始：记下 [modelId] 现在的设置（之后的测试组合会临时写进设置）。 */
    fun beginTune(modelId: String) = synchronized(lock) {
        runCatching { writeAtomic(tuneFile, json.encodeToString(TuneMarker.serializer(), TuneMarker(modelId, get(modelId)))) }
    }

    /** 测速结束（完成 / 取消 / 失败）：写回原设置并删掉标记。 */
    fun endTune(modelId: String, original: ModelOverrides) = synchronized(lock) {
        update(modelId) { original }
        runCatching { tuneFile.delete() }
    }

    /** 启动时：上次测速没走到结束（进程被杀），把原设置写回去。 */
    private fun restoreUnfinishedTune(map: Map<String, ModelOverrides>): Map<String, ModelOverrides> {
        if (!tuneFile.isFile) return map
        val marker = runCatching { json.decodeFromString(TuneMarker.serializer(), tuneFile.readText()) }.getOrNull()
        runCatching { tuneFile.delete() }
        val next = restoreTune(map, marker)
        if (next != map) write(next)
        return next
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    companion object {
        /** 纯函数：按测速标记把 [map] 里那个模型的设置换回原来的（空设置 = 删掉条目）。 */
        fun restoreTune(map: Map<String, ModelOverrides>, marker: TuneMarker?): Map<String, ModelOverrides> {
            if (marker == null || marker.id.isEmpty()) return map
            val orig = GgufEngineRule.migrate(marker.original.sanitized())
            val out = map.toMutableMap()
            if (orig.isEmpty) out.remove(marker.id) else out[marker.id] = orig
            return out
        }
    }

    private fun read(): Map<String, ModelOverrides> = runCatching {
        if (!file.isFile) emptyMap() else json.decodeFromString(serializer, file.readText())
            // an old per-model 「推理引擎」 is read once and folded into the backend.
            .mapValues { GgufEngineRule.migrate(it.value.sanitized()) }
            .filterValues { !it.isEmpty }
    }.getOrElse {
        // 3.3.4：解码失败先把原文件改名为 .bad 保留，再用空配置，避免下次写入覆盖。
        runCatching { if (file.isFile) file.renameTo(File(file.path + ".bad")) }
        emptyMap()
    }

    private fun write(map: Map<String, ModelOverrides>) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, map))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}


/** 「无限」 max reply length — a sentinel above the slider's range. */
object TokenLimit {
    const val UNLIMITED = 1_000_000
    const val LABEL = "无限"

    fun isUnlimited(n: Int): Boolean = n >= UNLIMITED
    fun sanitize(n: Int): Int = if (isUnlimited(n)) UNLIMITED else n.coerceIn(64, 16384)
    fun label(n: Int, unit: String = ""): String = if (isUnlimited(n)) LABEL else "$n$unit"

    /** Slider position: 「无限」 sits one [step] past [max]. */
    fun toSlider(n: Int, max: Int, step: Int): Float = if (isUnlimited(n)) (max + step).toFloat() else n.toFloat()
    fun fromSlider(v: Float, max: Int, step: Int): Int =
        if (v > max + step / 2f) UNLIMITED else ((v / step).toInt() * step).coerceIn(step, max)

    /**
     * What the engine gets: llama.cpp stops at the context end itself (or shifts), other engines
     * get the context length so nothing allocates for a million tokens.
     */
    fun resolve(n: Int, contextLength: Int, llama: Boolean): Int =
        if (!isUnlimited(n)) n else if (llama) UNLIMITED else contextLength.coerceAtLeast(256)
}

/** context length limits (512 – 512K) and the log2 slider scale (each step doubles). */
object CtxScale {
    const val MIN = 512
    const val MAX = 524288
    val RANGE: ClosedFloatingPointRange<Float> = 9f..19f
    fun toPos(n: Int): Float = (kotlin.math.ln(n.coerceIn(MIN, MAX).toDouble()) / kotlin.math.ln(2.0)).toFloat()
    fun fromPos(p: Float, step: Int): Int {
        val raw = Math.pow(2.0, p.toDouble().coerceIn(9.0, 19.0))
        return (Math.round(raw / step) * step).toInt().coerceIn(MIN, MAX)
    }
}
