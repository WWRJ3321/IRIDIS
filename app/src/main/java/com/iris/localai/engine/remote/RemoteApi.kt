package com.iris.localai.engine.remote

import com.iris.localai.engine.PromptMessage
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.StopReason
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 3.3.6：外部模型（OpenAI 兼容 API）的纯逻辑——地址拼接、请求体、SSE 解析、/models 解析、错误归类。
 * 不碰 Android / 网络，单测覆盖（V3030601Test）。
 */
object RemoteUrls {
    /** 「https://api.deepseek.com/v1/」「…/v1/chat/completions」都归一成「https://api.deepseek.com/v1」。 */
    fun normalizeBase(base: String): String {
        var b = base.trim()
        while (b.endsWith("/")) b = b.dropLast(1)
        for (tail in listOf("/chat/completions", "/models", "/completions")) {
            if (b.endsWith(tail, ignoreCase = true)) { b = b.dropLast(tail.length); break }
        }
        while (b.endsWith("/")) b = b.dropLast(1)
        return b
    }

    fun join(base: String, path: String): String = normalizeBase(base) + "/" + path.trimStart('/')
    fun chat(base: String): String = join(base, "chat/completions")
    fun models(base: String): String = join(base, "models")

    /** http(s) 开头且有主机名。 */
    fun valid(base: String): Boolean {
        val b = normalizeBase(base)
        val rest = when {
            b.startsWith("https://", true) -> b.substring(8)
            b.startsWith("http://", true) -> b.substring(7)
            else -> return false
        }
        return rest.substringBefore('/').isNotBlank() && ' ' !in rest
    }

    fun insecure(base: String): Boolean = base.trim().startsWith("http://", true)
}

/** 一键填地址的预设（「自定义」= 空地址）。 */
object RemotePresets {
    data class Preset(val name: String, val baseUrl: String)
    val ALL = listOf(
        Preset("DeepSeek", "https://api.deepseek.com/v1"),
        Preset("硅基流动", "https://api.siliconflow.cn/v1"),
        Preset("OpenRouter", "https://openrouter.ai/api/v1"),
    )
}

/** 模型条目的 fileName：`api:<供应商 id>/<模型名>`（模型名可含 / 和 :）。 */
object RemoteIds {
    const val PREFIX = "api:"
    const val PATH_PREFIX = "remote://"
    fun fileName(providerId: String, model: String) = "$PREFIX$providerId/$model"
    fun isRemote(fileName: String?) = fileName?.startsWith(PREFIX) == true
    /** (供应商 id, 模型名)，不是外部模型 → null。 */
    fun parse(fileName: String?): Pair<String, String>? {
        if (fileName == null || !fileName.startsWith(PREFIX)) return null
        val rest = fileName.substring(PREFIX.length)
        val i = rest.indexOf('/')
        if (i <= 0 || i == rest.length - 1) return null
        return rest.substring(0, i) to rest.substring(i + 1)
    }
}

object RemoteRequest {
    private val THINK = Regex("(?is)<think>.*?(</think>|$)")

    /** 一条发出去的消息：[images] = 已编码好的图片地址（data URL / http(s)）。 */
    data class Wire(val role: String, val text: String, val images: List<String> = emptyList())

    /** 历史 → OpenAI messages：去掉思考内容；连续同角色合并（DeepSeek 推理模型不接受连续同角色）；空消息丢掉。 */
    fun messages(history: List<PromptMessage>): List<Pair<String, String>> = wire(history).map { it.role to it.text }

    /**
     * 3.3.6（3030603）：同 [messages]，另带图片。[image] 把 PromptMessage.images 的一项（本机路径）
     * 变成 data URL；返回 null（读不出 / 太大）→ 该图换成文字占位「[图片]」。
     * 只有最近一轮用户消息带 images（ChatViewModel.withImages），更早的图在文字里已是「[图片：名称]」。
     */
    fun wire(history: List<PromptMessage>, image: (String) -> String? = { null }): List<Wire> {
        val out = ArrayList<Wire>()
        for (m in history) {
            val role = when (m.role) {
                PromptMessage.SYSTEM -> "system"
                PromptMessage.ASSISTANT -> "assistant"
                else -> "user"
            }
            var text = (if (role == "assistant") m.content.replace(THINK, "") else m.content).trim()
            val imgs = ArrayList<String>()
            if (role == "user") for (path in m.images) {
                val url = runCatching { image(path) }.getOrNull()
                if (url != null) imgs += url else text = (text + "\n" + IMAGE_PLACEHOLDER).trim()
            }
            if (text.isEmpty() && imgs.isEmpty()) continue
            val last = out.lastOrNull()
            if (last != null && last.role == role) out[out.size - 1] = Wire(role, listOf(last.text, text).filter { it.isNotEmpty() }.joinToString("\n\n"), last.images + imgs)
            else out += Wire(role, text, imgs)
        }
        return out
    }

    /** 纯文本 → content 为字符串（与 3030601 一致）；带图 → OpenAI 多模态数组。 */
    fun content(w: Wire): JsonElement =
        if (w.images.isEmpty()) JsonPrimitive(w.text)
        else buildJsonArray {
            if (w.text.isNotEmpty()) add(buildJsonObject { put("type", "text"); put("text", w.text) })
            w.images.forEach { url ->
                add(buildJsonObject { put("type", "image_url"); put("image_url", buildJsonObject { put("url", url) }) })
            }
        }

    fun body(model: String, history: List<PromptMessage>, p: SamplingConfig?, image: (String) -> String? = { null }): String {
        val obj = buildJsonObject {
            put("model", model)
            put("messages", buildJsonArray {
                wire(history, image).forEach { w -> add(buildJsonObject { put("role", w.role); put("content", content(w)) }) }
            })
            put("stream", true)
            if (p != null) {
                put("temperature", p.temperature.toDouble().coerceIn(0.0, 2.0))
                if (p.topP in 0.01f..0.999f) put("top_p", p.topP.toDouble())
                if (p.presencePenalty != 0f) put("presence_penalty", p.presencePenalty.toDouble())
                if (p.frequencyPenalty != 0f) put("frequency_penalty", p.frequencyPenalty.toDouble())
                if (p.seed >= 0) put("seed", p.seed)
            }
        }
        return obj.toString()
    }

    /** 请求里有没有图（决定 400 时要不要判成「不支持看图」）。 */
    fun hasImages(history: List<PromptMessage>): Boolean = history.any { it.role != PromptMessage.SYSTEM && it.role != PromptMessage.ASSISTANT && it.images.isNotEmpty() }

    const val IMAGE_PLACEHOLDER = "[图片]"
}

/** 3.3.6（3030603）：发给外部模型的图片——长边 ≤ [MAX_SIDE]、JPEG 质量 [QUALITY]、base64 data URL。纯逻辑部分。 */
object RemoteImages {
    const val MAX_SIDE = 1568
    const val QUALITY = 85
    /** 编码后单张上限（base64 前），超了再降一档。 */
    const val MAX_BYTES = 4 * 1024 * 1024

    fun dataUrl(bytes: ByteArray, mime: String = "image/jpeg"): String =
        "data:$mime;base64," + java.util.Base64.getEncoder().encodeToString(bytes)

    /** 缩放目标尺寸；已经够小 → 原尺寸。 */
    fun target(w: Int, h: Int, max: Int = MAX_SIDE): Pair<Int, Int> {
        if (w <= 0 || h <= 0) return w to h
        val long = maxOf(w, h)
        if (long <= max) return w to h
        val k = max.toDouble() / long
        return maxOf(1, Math.round(w * k).toInt()) to maxOf(1, Math.round(h * k).toInt())
    }

    /** 2 的幂次采样，解码不超过目标的 2 倍。 */
    fun sample(w: Int, h: Int, max: Int = MAX_SIDE): Int {
        var s = 1
        while (maxOf(w, h) / (s * 2) >= max) s *= 2
        return s
    }

    /** 已经是网址 / data URL 的直接发。 */
    fun passThrough(path: String): Boolean =
        path.startsWith("data:image/", true) || path.startsWith("https://", true) || path.startsWith("http://", true)
}

/** 一条 SSE 的解析结果。 */
sealed interface SseEvent {
    data class Reasoning(val text: String) : SseEvent
    data class Content(val text: String) : SseEvent
    data class Finish(val reason: StopReason) : SseEvent
    data class Usage(val completionTokens: Int) : SseEvent
    data class Error(val message: String) : SseEvent
    data object Done : SseEvent
}

/**
 * 逐行喂 SSE（`data: {...}`），产出事件。思考（delta.reasoning_content / delta.reasoning）
 * 由 [ThinkWrap] 包成 `<think>…</think>`，交给现有思考折叠。
 */
object SseParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseLine(line: String): List<SseEvent> {
        val l = line.trimEnd('\r')
        if (!l.startsWith("data:")) return emptyList()   // 注释（: keep-alive）、event:、空行
        val payload = l.substring(5).trim()
        if (payload.isEmpty()) return emptyList()
        if (payload == "[DONE]") return listOf(SseEvent.Done)
        return parseChunk(payload)
    }

    fun parseChunk(payload: String): List<SseEvent> {
        val o = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return emptyList()
        val out = ArrayList<SseEvent>()
        (o["error"] as? JsonObject)?.let { e -> out += SseEvent.Error(str(e["message"]) ?: e.toString().take(200)); return out }
        (o["error"] as? JsonPrimitive)?.contentOrNull?.let { out += SseEvent.Error(it); return out }
        val ch = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        if (ch != null) {
            val d = (ch["delta"] as? JsonObject) ?: (ch["message"] as? JsonObject)
            if (d != null) {
                (str(d["reasoning_content"]) ?: str(d["reasoning"]))?.takeIf { it.isNotEmpty() }?.let { out += SseEvent.Reasoning(it) }
                str(d["content"])?.takeIf { it.isNotEmpty() }?.let { out += SseEvent.Content(it) }
            }
            str(ch["finish_reason"])?.let { r -> out += SseEvent.Finish(finish(r)) }
        }
        (o["usage"] as? JsonObject)?.let { u -> (u["completion_tokens"] as? JsonPrimitive)?.intOrNull?.let { out += SseEvent.Usage(it) } }
        return out
    }

    fun finish(r: String): StopReason = when (r.lowercase()) {
        "length" -> StopReason.MAX_TOKENS
        else -> StopReason.END
    }

    private fun str(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** 推理 / 正文交替时补 `<think>` / `</think>`。 */
class ThinkWrap {
    var inThink = false
        private set

    fun reasoning(t: String): String = if (inThink) t else { inThink = true; "<think>$t" }
    fun content(t: String): String = if (inThink) { inThink = false; "</think>$t" } else t
    /** 结束时还开着的思考块收口。 */
    fun close(): String = if (inThink) { inThink = false; "</think>" } else ""
}

/** GET /models 的返回：`{"data":[{"id":…}]}`、`{"models":[…]}` 或直接数组，元素可为对象或字符串。 */
object RemoteModelList {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
        val arr: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: return emptyList()
            else -> return emptyList()
        }
        return arr.mapNotNull { e ->
            when (e) {
                is JsonObject -> ((e["id"] ?: e["name"] ?: e["model"]) as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> e.contentOrNull
                else -> null
            }?.trim()?.takeIf { it.isNotEmpty() }
        }.distinct().sortedBy { it.lowercase() }
    }
}

/** 错误归类（界面按类别出短提示；不带密钥）。 */
object RemoteErrors {
    enum class Kind { KEY, BALANCE, NOT_FOUND, RATE, SERVER, BAD_REQUEST, NETWORK, TIMEOUT, OTHER }

    fun ofHttp(code: Int): Kind = when (code) {
        401, 403 -> Kind.KEY
        402 -> Kind.BALANCE
        404 -> Kind.NOT_FOUND
        408 -> Kind.TIMEOUT
        429 -> Kind.RATE
        400, 413, 422 -> Kind.BAD_REQUEST
        in 500..599 -> Kind.SERVER
        else -> Kind.OTHER
    }

    fun ofThrowable(t: Throwable): Kind = when (t) {
        is java.net.SocketTimeoutException -> Kind.TIMEOUT
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException,
        is javax.net.ssl.SSLException, is java.net.SocketException -> Kind.NETWORK
        else -> Kind.OTHER
    }

    /** 错误体里的 error.message（截短），没有 → null。 */
    fun detail(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val msg = runCatching {
            val o = Json.parseToJsonElement(body).jsonObject
            when (val e = o["error"]) {
                is JsonObject -> e["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> e.contentOrNull
                else -> o["message"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull() ?: body.takeIf { !it.trimStart().startsWith("<") }
        return msg?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_DETAIL)?.takeIf { it.isNotEmpty() }
    }

    private val NO_VISION = Regex("(?i)image|vision|multimodal|multi-modal|multi_modal|图片|图像|视觉|多模态")

    /**
     * 3.3.6（3030603）：带图请求被拒且像是「模型不支持图片」——400/415/422 且错误信息提到
     * image / vision / multimodal 等（SSE 中途的 error 事件 [code] 传 0）。
     */
    fun isNoVision(code: Int, body: String?, hadImages: Boolean): Boolean =
        hadImages && (code == 0 || code == 400 || code == 415 || code == 422) && !body.isNullOrBlank() && NO_VISION.containsMatchIn(body)

    /** 密钥绝不出现在提示里。 */
    fun scrub(text: String, key: String): String = if (key.length >= 6) text.replace(key, "***") else text

    const val MAX_DETAIL = 120
}
