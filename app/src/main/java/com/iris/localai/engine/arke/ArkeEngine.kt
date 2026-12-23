package com.iris.localai.engine.arke

import android.content.Context
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.GenerationStats
import com.iris.localai.data.LocalModel
import com.iris.localai.engine.Backend
import com.iris.localai.engine.EngineException
import com.iris.localai.engine.GenEvent
import com.iris.localai.engine.InferenceEngine
import com.iris.localai.engine.LoadConfig
import com.iris.localai.engine.ModelDetails
import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.StopReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 4.0.0 Beta5 实验性引擎：RJ 自研的 ARKE Spark（CPU，只跑 Spark X2.6 1.7B / spark2_5 Q4_0，要 i8mm）。
 * 设置里打开后，这个模型在 CPU 上先试它，加载不了就回到 llama.cpp（[com.iris.localai.engine.EngineManager]）。
 * 多轮：KV 里的 token 记在 [kv]，下一次只算新增部分。思考：模板自己打开 `<think>`（thinkingPrefilled）。
 */
class ArkeEngine(private val context: Context? = null) : InferenceEngine {
    private val lock = Mutex()
    @Volatile private var cancelled = false
    @Volatile private var loaded = false
    private var tok: ArkeTokenizer? = null
    private var capacity = 0
    /** exactly the tokens the native KV cache holds, in order. */
    private var kv = IntArray(0)
    private var kvLen = 0

    override val reusesCommonPrefix: Boolean get() = true

    override suspend fun load(model: LocalModel, config: LoadConfig, onProgress: (Float) -> Unit): ModelDetails = withContext(Dispatchers.IO) {
        if (!ArkeNative.available) throw EngineException(I18n.s(R.string.b503_arke_cpu))
        val file = File(model.path)
        if (!ArkeSupport.eligible(file)) throw EngineException(I18n.s(R.string.b503_arke_model))
        lock.withLock {
            onProgress(0.05f)
            val t = runCatching { ArkeTokenizer.load(file) }.getOrElse { throw EngineException(I18n.s(R.string.b503_arke_load, it.message ?: "tokenizer"), it) }
            onProgress(0.2f)
            capacity = ArkeSupport.capacity(config.contextLength)
            val threads = ArkeSupport.threads(config.threads)
            val code = ArkeSupport.guarded(context) { ArkeNative.open(file.absolutePath, capacity, threads) }
            if (code != 0) throw EngineException(I18n.s(R.string.b503_arke_load, "code $code"))
            loaded = true
            tok = t
            kv = IntArray(capacity); kvLen = 0
            onProgress(1f)
            ModelDetails(
                description = "Spark X2.6 1.7B · ARKE Spark",
                parameterCount = 1_700_000_000L,
                contextLength = capacity,
                trainContextLength = capacity,
                supportsThinking = true,
                thinkingPrefilled = true,
                thinkEffort = "spark",
                hasChatTemplate = true,
                backend = "CPU · ARKE Spark（" + I18n.s(R.string.e265_experimental) + "）· $threads " + I18n.s(R.string.b503_threads),
                activeBackend = Backend.CPU,
            )
        }
    }

    override fun generate(history: List<PromptMessage>, params: SamplingConfig): Flow<GenEvent> = callbackFlow {
        val t = tok
        if (!loaded || t == null) { send(GenEvent.Done(StopReason.ERROR, null, I18n.s(R.string.b503_arke_not_loaded))); close(); return@callbackFlow }
        cancelled = false
        val job = launch(Dispatchers.IO) {
            lock.withLock {
                trySend(run(t, history, params) { trySend(GenEvent.Piece(it)) })
            }
            close()
        }
        awaitClose { if (!job.isCompleted) cancel() }
    }

    private fun run(t: ArkeTokenizer, history: List<PromptMessage>, params: SamplingConfig, emit: (String) -> Unit): GenEvent.Done {
        if (history.any { it.images.isNotEmpty() }) return GenEvent.Done(StopReason.ERROR, null, I18n.s(R.string.b503_arke_text_only))
        val thinking = !params.disableThinking
        val reserve = minOf(params.maxNewTokens.coerceAtLeast(1), capacity / 2).coerceAtLeast(64)
        val build = { h: List<PromptMessage> -> ArkePrompt.build(t::encode, h, thinking, params.thinkEffort) }
        val fitted = ArkePrompt.fit(history) { build(it).size + reserve <= capacity }
            ?: return GenEvent.Done(StopReason.CONTEXT_FULL, null, I18n.s(R.string.b503_arke_too_long, capacity))
        val ids = build(fitted.first)
        val keep = ArkePrompt.common(kv, kvLen, ids)
        ArkeNative.sampler(
            params.temperature, params.topP, params.topK, params.minP, params.repeatPenalty, params.repeatLastN,
            params.presencePenalty, params.frequencyPenalty, params.seed.toLong(),
        )
        val t0 = System.currentTimeMillis()
        var id = ArkeSupport.guarded(context) { ArkeNative.prompt(ids, keep) }  // 首次预填最容易出事：崩了下次不再用这个引擎
        val t1 = System.currentTimeMillis()
        if (id < 0) { kvLen = 0; return GenEvent.Done(StopReason.ERROR, null, I18n.s(R.string.b503_arke_load, "prompt $id")) }
        System.arraycopy(ids, 0, kv, 0, ids.size); kvLen = ids.size
        val stream = ArkeTokenizer.Stream(t)
        var generated = 0
        val reason: StopReason
        while (true) {
            if (ArkeTokenizer.stop(id)) { reason = StopReason.END; break }
            generated++
            stream.push(id).takeIf { it.isNotEmpty() }?.let(emit)
            if (cancelled) { reason = StopReason.CANCELLED; break }
            if (params.maxNewTokens in 1..generated) { reason = StopReason.MAX_TOKENS; break }
            if (kvLen >= capacity) { reason = StopReason.CONTEXT_FULL; break }
            val nextId = ArkeNative.next(id)
            if (nextId < 0) { reason = if (kvLen + 1 >= capacity) StopReason.CONTEXT_FULL else StopReason.ERROR; break }
            kv[kvLen++] = id
            id = nextId
        }
        stream.finish().takeIf { it.isNotEmpty() }?.let(emit)
        val end = System.currentTimeMillis()
        val stats = GenerationStats(
            promptTokens = ids.size, reusedTokens = keep.coerceAtMost(ids.size - 1), generatedTokens = generated,
            prefillMs = t1 - t0, generateMs = end - t1, droppedMessages = fitted.second, kvUsed = kvLen,
        )
        return GenEvent.Done(reason, stats, if (reason == StopReason.ERROR) I18n.s(R.string.b503_arke_load, "decode") else null)
    }

    override fun cancel() { cancelled = true }

    override suspend fun resetContext() = withContext(Dispatchers.IO) { lock.withLock { kvLen = 0 }; Unit }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        cancel()
        lock.withLock {
            if (loaded) { runCatching { ArkeNative.close() }; loaded = false }
            tok = null; kvLen = 0
        }
        Unit
    }

    companion object {
        const val ENGINE_ARKE = "arke"
    }
}
