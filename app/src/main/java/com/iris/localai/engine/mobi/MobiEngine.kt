package com.iris.localai.engine.mobi

import android.app.ActivityManager
import android.content.Context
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
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * MobiInfer 引擎（可下载组件，骁龙 8 Elite 及以后）。原生侧自己记对话：历史和上次一样时只提交新的一句，
 * 否则 fullReset + restoreHistory 再提交（见 [MobiTurns]）。
 */
class MobiEngine(private val context: Context) : InferenceEngine {
    private val lock = Mutex()
    @Volatile private var loaded = false
    /** 原生侧现在记着的对话（规范化后），用于判断能否只提交新一句。 */
    private var committed: List<Pair<String, String>> = emptyList()
    private var thinkingOn: Boolean? = null

    override suspend fun load(model: LocalModel, config: LoadConfig, onProgress: (Float) -> Unit): ModelDetails = withContext(Dispatchers.IO) {
        if (!MobiSupport.deviceOk()) throw EngineException("MobiInfer 只支持骁龙 8 Elite / 8 Elite Gen 5")
        val dir = File(model.path)
        if (!MobiAssets.isAssetDir(dir)) throw EngineException("不是完整的 MobiInfer 模型文件夹（缺 ${MobiAssets.GGUF} 或 ${MobiAssets.MANIFEST}）")
        lock.withLock {
            try {
                if (!MobiRuntime.installed(context)) MobiRuntime.install(context) { onProgress(it * 0.4f) }
            } catch (t: Throwable) {
                throw EngineException("下载 MobiInfer 引擎库失败（GitHub）：${t.message ?: t.javaClass.simpleName}", t)
            }
            onProgress(0.45f)
            val e = try { MobiRuntime.ensureLoaded(context) } catch (t: Throwable) { throw EngineException(t.message ?: "MobiInfer 加载失败", t) }
            if (loaded) { runCatching { e.unload() }; loaded = false }
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val ctx = MobiSupport.context(config.contextLength)
            runCatching { e.setElasticResizeEnabledNative(true) }
            val rc = e.load(File(dir, MobiAssets.GGUF).absolutePath, File(dir, MobiAssets.EXPERTS).absolutePath, MobiSupport.budgetMb(mi.totalMem), ctx)
            if (rc != 0) throw EngineException("MobiInfer 加载模型失败（$rc）${err(e)}")
            onProgress(0.85f)
            val pr = e.prepare()
            if (pr != 0) { runCatching { e.unload() }; throw EngineException("MobiInfer 准备失败（$pr）${err(e)}") }
            loaded = true
            committed = emptyList(); thinkingOn = null
            onProgress(1f)
            val active = runCatching { e.nativeGetActiveBackend() }.getOrDefault("")
            val desc = runCatching { e.nativeGetBackendDescription() }.getOrDefault(active)
            ModelDetails(
                description = "Qwen4-35B-A3B · MobiInfer",
                parameterCount = 35_000_000_000L,
                contextLength = ctx,
                trainContextLength = ctx,
                supportsThinking = true,
                hasChatTemplate = true,
                backend = "MobiInfer ${MobiRuntime.VERSION} · ${desc.ifBlank { "NPU" }}",
                activeBackend = if (active.contains("htp", true) || active.contains("hexagon", true) || active.isBlank()) Backend.NPU
                    else if (active.contains("vulkan", true) || active.contains("gpu", true)) Backend.GPU else Backend.CPU,
            )
        }
    }

    private fun err(e: com.mobiinfer.demo.LlamaEngine): String =
        runCatching { e.lastErrorNative() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { "：$it" } ?: ""

    override fun generate(history: List<PromptMessage>, params: SamplingConfig): Flow<GenEvent> = callbackFlow {
        val e = MobiRuntime.engine
        if (!loaded || e == null) { send(GenEvent.Done(StopReason.ERROR, null, "MobiInfer 模型未加载")); close(); return@callbackFlow }
        val job = launch(Dispatchers.IO) {
            lock.withLock {
                val plan = MobiTurns.plan(history)
                if (plan == null) { send(GenEvent.Done(StopReason.ERROR, null, "最后一条不是用户消息")); return@withLock }
                val think = !params.disableThinking
                val t0 = System.currentTimeMillis()
                var first = 0L
                val reply = StringBuilder()
                val done = runCatching {
                    e.setEnableThinkingNative(think)
                    e.setSamplingTemperatureNative(params.temperature)
                    if (thinkingOn != think || committed != plan.before) {
                        e.fullReset()
                        if (plan.before.isNotEmpty()) {
                            val rc = e.restoreHistory(plan.before.map { it.first }.toTypedArray(), plan.before.map { it.second }.toTypedArray(),
                                IntArray(plan.before.size), emptyArray())
                            if (rc != 0) throw IllegalStateException("恢复对话失败（$rc）${err(e)}")
                        }
                    }
                    thinkingOn = think
                    committed = emptyList() // 失败时下次整段重建
                    val rc = e.processUserPrompt(plan.user, params.maxNewTokens.coerceAtLeast(1))
                    if (rc != 0) throw IllegalStateException("提交失败（$rc）${err(e)}")
                    var cancelled = false
                    while (true) {
                        val piece = e.generateNextToken() ?: break
                        if (piece.isEmpty()) continue
                        if (first == 0L) first = System.currentTimeMillis()
                        reply.append(piece)
                        if (trySendBlocking(GenEvent.Piece(piece)).isFailure) { cancelled = true; e.nativeCancelGeneration(); break }
                    }
                    val end = System.currentTimeMillis()
                    val perf = runCatching { e.readPerformanceStatsNative() }.getOrNull()
                    val gen = perf?.getOrNull(3)?.toInt() ?: 0
                    val prefill = perf?.getOrNull(0)?.toLong()?.takeIf { it > 0 } ?: (if (first > 0) first - t0 else end - t0)
                    val stats = GenerationStats(
                        promptTokens = perf?.getOrNull(1)?.toInt() ?: 0, generatedTokens = gen,
                        prefillMs = prefill, generateMs = perf?.getOrNull(2)?.toLong() ?: (end - t0 - prefill).coerceAtLeast(0),
                    )
                    committed = if (cancelled) emptyList() else plan.before + listOf("user" to plan.user, "assistant" to MobiTurns.norm(reply.toString()))
                    val stop = when {
                        cancelled -> StopReason.CANCELLED
                        gen >= params.maxNewTokens -> StopReason.MAX_TOKENS
                        else -> StopReason.END
                    }
                    GenEvent.Done(stop, stats, null)
                }.getOrElse { GenEvent.Done(StopReason.ERROR, null, it.message) }
                send(done)
            }
            close()
        }
        awaitClose { if (!job.isCompleted) cancel() }
    }

    override fun cancel() { if (loaded) MobiRuntime.engine?.let { runCatching { it.nativeCancelGeneration() } } }

    override suspend fun resetContext() = withContext(Dispatchers.IO) {
        lock.withLock { if (loaded) { runCatching { MobiRuntime.engine?.fullReset() }; committed = emptyList() } }
        Unit
    }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        cancel()
        lock.withLock { if (loaded) { runCatching { MobiRuntime.engine?.unload() }; loaded = false; committed = emptyList() } }
        Unit
    }
}

/** 把 IRIDIS 的整段历史拆成「之前的轮次」和「新的一句」。纯函数，有单测。 */
object MobiTurns {
    data class Plan(val before: List<Pair<String, String>>, val user: String)

    private val THINK = Regex("(?s)<think>.*?</think>")

    /** 去掉思考块、首尾空白（原生侧恢复历史时也只留正文）。 */
    fun norm(text: String): String = text.replace(THINK, "").let { t ->
        val open = t.indexOf("<think>"); if (open >= 0) t.substring(0, open) else t
    }.trim()

    fun plan(history: List<PromptMessage>): Plan? {
        val last = history.lastOrNull() ?: return null
        if (last.role != PromptMessage.USER) return null
        val sys = history.filter { it.role == PromptMessage.SYSTEM }.joinToString("\n\n") { it.content.trim() }.trim()
        val turns = history.dropLast(1).filter { it.role != PromptMessage.SYSTEM }
            .map { it.role to (if (it.role == PromptMessage.ASSISTANT) norm(it.content) else it.content) }
        val before = (if (sys.isNotEmpty()) listOf(PromptMessage.SYSTEM to sys) else emptyList()) + turns
        return Plan(before, last.content)
    }
}
