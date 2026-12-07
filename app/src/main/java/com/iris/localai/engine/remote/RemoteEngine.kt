package com.iris.localai.engine.remote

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
import com.iris.localai.engine.resources.LiveApply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** 3.3.6：外部模型的短提示（7 种语言）。 */
object RemoteText {
    fun error(kind: RemoteErrors.Kind, code: Int = 0, detail: String? = null): String {
        val base = when (kind) {
            RemoteErrors.Kind.KEY -> I18n.s(R.string.rm336_err_key)
            RemoteErrors.Kind.BALANCE -> I18n.s(R.string.rm336_err_balance)
            RemoteErrors.Kind.NOT_FOUND -> I18n.s(R.string.rm336_err_notfound)
            RemoteErrors.Kind.RATE -> I18n.s(R.string.rm336_err_rate)
            RemoteErrors.Kind.SERVER -> I18n.s(R.string.rm336_err_server)
            RemoteErrors.Kind.BAD_REQUEST -> I18n.s(R.string.rm336_err_bad)
            RemoteErrors.Kind.NETWORK -> I18n.s(R.string.rm336_err_network)
            RemoteErrors.Kind.TIMEOUT -> I18n.s(R.string.rm336_err_timeout)
            RemoteErrors.Kind.OTHER -> I18n.s(R.string.rm336_err_other)
        }
        val tail = listOfNotNull(code.takeIf { it > 0 }?.let { "HTTP $it" }, detail?.takeIf { kind in DETAIL_KINDS }).joinToString(" · ")
        return if (tail.isEmpty()) base else "$base（$tail）"
    }

    private val DETAIL_KINDS = setOf(RemoteErrors.Kind.BAD_REQUEST, RemoteErrors.Kind.NOT_FOUND, RemoteErrors.Kind.OTHER)
    val NO_PROVIDER: String get() = I18n.s(R.string.rm336_no_provider)
}

/** 网络读写（HttpURLConnection，无新依赖）。 */
object RemoteHttp {
    const val CONNECT_MS = 15_000
    const val READ_MS = 180_000

    fun open(url: String, method: String, key: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_MS
            readTimeout = READ_MS
            useCaches = false
            setRequestProperty("Accept", if (method == "POST") "text/event-stream, application/json" else "application/json")
            if (key.isNotBlank()) setRequestProperty("Authorization", "Bearer $key")
        }

    fun readLimited(s: java.io.InputStream?, max: Int = 8192): String? = s?.use {
        val buf = ByteArray(max); var n = 0
        while (n < max) { val r = it.read(buf, n, max - n); if (r < 0) break; n += r }
        String(buf, 0, n, Charsets.UTF_8)
    }

    /** GET {base}/models → 模型名列表；失败抛出带短提示的异常。 */
    suspend fun fetchModels(base: String, key: String): List<String> = withContext(Dispatchers.IO) {
        val c = try { open(RemoteUrls.models(base), "GET", key) } catch (t: Throwable) { throw EngineException(RemoteText.error(RemoteErrors.Kind.NETWORK)) }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw EngineException(RemoteErrors.scrub(RemoteText.error(RemoteErrors.ofHttp(code), code, RemoteErrors.detail(readLimited(c.errorStream))), key))
            RemoteModelList.parse(readLimited(c.inputStream, 2_000_000).orEmpty())
        } catch (e: EngineException) {
            throw e
        } catch (t: Throwable) {
            throw EngineException(RemoteText.error(RemoteErrors.ofThrowable(t)))
        } finally {
            runCatching { c.disconnect() }
        }
    }
}

/**
 * 外部模型后端：POST {base}/chat/completions（stream=true），SSE 的 delta.content 为正文，
 * delta.reasoning_content / reasoning 包成 `<think>…</think>` 走现有思考折叠。停止 = 断开连接。
 * 本地专属设置（线程、KV、MoE、NPU、量化……）一律不用。
 */
class RemoteEngine(context: Context) : InferenceEngine {
    private val store = RemoteProviders.get(context)
    @Volatile private var provider: RemoteProvider? = null
    @Volatile private var modelName: String = ""
    @Volatile private var conn: HttpURLConnection? = null
    @Volatile private var stopRequested = false

    override suspend fun load(model: LocalModel, config: LoadConfig, onProgress: (Float) -> Unit): ModelDetails {
        val (pid, m) = RemoteIds.parse(model.fileName) ?: throw EngineException(RemoteText.NO_PROVIDER)
        val p = store.get(pid) ?: throw EngineException(RemoteText.NO_PROVIDER)
        provider = p
        modelName = m
        onProgress(1f)
        return ModelDetails(
            description = p.name, parameterCount = 0L,
            contextLength = CONTEXT, trainContextLength = CONTEXT,
            supportsThinking = false, hasChatTemplate = true,
            backend = "API · ${p.name}", activeBackend = Backend.CPU,
        )
    }

    override fun generate(history: List<PromptMessage>, params: SamplingConfig): Flow<GenEvent> = channelFlow {
        stopRequested = false
        val job = launch(Dispatchers.IO) { run(history, params) { send(it) } }
        try { job.join() } finally {
            if (job.isActive) { stopRequested = true; disconnect() }
        }
    }

    private suspend fun run(history: List<PromptMessage>, params: SamplingConfig, emit: suspend (GenEvent) -> Unit) {
        val p = provider ?: return emit(GenEvent.Done(StopReason.ERROR, null, RemoteText.NO_PROVIDER))
        // 密钥每次现取（改了密钥不用重新加载）；只放在请求头里，不写日志。
        val key = store.key(p.id)
        val wrap = ThinkWrap()
        val t0 = System.currentTimeMillis()
        var first = 0L
        var pieces = 0
        var usage: Int? = null
        var reason = StopReason.END
        var error: String? = null
        fun stats() = GenerationStats(
            generatedTokens = usage ?: pieces,
            prefillMs = if (first > 0) first - t0 else 0L,
            generateMs = if (first > 0) System.currentTimeMillis() - first else 0L,
        )
        suspend fun piece(t: String) {
            if (t.isEmpty()) return
            if (first == 0L) first = System.currentTimeMillis()
            pieces++
            emit(GenEvent.Piece(t))
        }
        var c: HttpURLConnection? = null
        try {
            c = RemoteHttp.open(RemoteUrls.chat(p.baseUrl), "POST", key).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn = c
            if (stopRequested) return emit(GenEvent.Done(StopReason.CANCELLED, stats()))
            c.outputStream.use { it.write(RemoteRequest.body(modelName, history, params).toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code !in 200..299) {
                val msg = RemoteText.error(RemoteErrors.ofHttp(code), code, RemoteErrors.detail(RemoteHttp.readLimited(c.errorStream)))
                return emit(GenEvent.Done(StopReason.ERROR, null, RemoteErrors.scrub(msg, key)))
            }
            suspend fun handle(evs: List<SseEvent>): Boolean {
                for (ev in evs) when (ev) {
                    is SseEvent.Reasoning -> piece(wrap.reasoning(ev.text))
                    is SseEvent.Content -> piece(wrap.content(ev.text))
                    is SseEvent.Finish -> reason = ev.reason
                    is SseEvent.Usage -> usage = ev.completionTokens
                    is SseEvent.Error -> { error = RemoteErrors.scrub(ev.message, key).take(RemoteErrors.MAX_DETAIL); return false }
                    SseEvent.Done -> return false
                }
                return true
            }
            val type = c.contentType.orEmpty().lowercase()
            c.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                if ("application/json" in type) {
                    // 服务端没走流式：整段读完一次给出
                    handle(SseParser.parseChunk(r.readText()))
                } else {
                    while (!stopRequested) {
                        val line = r.readLine() ?: break
                        if (!handle(SseParser.parseLine(line))) break
                    }
                }
            }
            piece(wrap.close())
            when {
                error != null -> emit(GenEvent.Done(StopReason.ERROR, stats(), RemoteText.error(RemoteErrors.Kind.OTHER, 0, error)))
                stopRequested -> emit(GenEvent.Done(StopReason.CANCELLED, stats()))
                else -> emit(GenEvent.Done(reason, stats()))
            }
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            if (stopRequested) {
                runCatching { piece(wrap.close()) }
                emit(GenEvent.Done(StopReason.CANCELLED, stats()))
            } else {
                emit(GenEvent.Done(StopReason.ERROR, stats(), RemoteText.error(RemoteErrors.ofThrowable(t))))
            }
        } finally {
            conn = null
            runCatching { c?.disconnect() }
        }
    }

    private fun disconnect() {
        val c = conn ?: return
        // 断开会关套接字，放到后台线程（cancel 可能在主线程调用）
        Thread({ runCatching { c.disconnect() } }, "remote-cancel").start()
    }

    override fun cancel() {
        stopRequested = true
        disconnect()
    }

    override fun liveApplyMode(): LiveApply = LiveApply.NEXT_REPLY

    override suspend fun resetContext() {}

    override suspend fun unload() {
        cancel()
        provider = null
    }

    companion object {
        /** 历史预算按 64K 算（外部模型上下文通常更长；不影响服务端）。 */
        const val CONTEXT = 65536
    }
}
