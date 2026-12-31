package com.iris.localai.server

import com.iris.localai.util.thinking.StreamingThinkSplitter
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * 4.0.0 Beta4 第4包（#23）：/v1/chat/completions 的响应拼装，从 ApiRoutes 原样搬出来（同样的 buildJsonObject、
 * 同样的字段顺序），好让「不带 tools 时输出逐字节不变」能被单测钉住（V4000022Test 的 golden 字符串）。
 * 工具模式（[ApiTools.Output] / [ApiTools.StreamGate] 非 null）才走新增分支。
 */
internal object ApiChatResponse {

    /** One SSE chunk object (role chunk, finish chunk, tool-call delta). */
    fun chunk(id: String, created: Long, modelId: String, delta: JsonObject, finish: String? = null): JsonObject = buildJsonObject {
        put("id", id); put("object", "chat.completion.chunk"); put("created", created); put("model", modelId)
        putJsonArray("choices") {
            add(buildJsonObject {
                put("index", 0); put("delta", delta)
                if (finish != null) put("finish_reason", finish) else put("finish_reason", JsonNull)
            })
        }
    }

    fun event(o: Any): String = "data: $o\n\n"

    /** Hot path (one event per token): the constant envelope built once; byte-identical to chunk(delta). */
    fun deltaPrefix(id: String, created: Long, modelId: String): String =
        "data: {\"id\":${HttpServer.jsonString(id)},\"object\":\"chat.completion.chunk\"," +
            "\"created\":$created,\"model\":${HttpServer.jsonString(modelId)},\"choices\":[{\"index\":0,\"delta\":{"

    fun deltaEvent(prefix: String, p: StreamingThinkSplitter.Piece): String {
        val key = if (p.thinking) "reasoning_content" else "content"
        return prefix + "\"" + key + "\":" + HttpServer.jsonString(p.text) + "},\"finish_reason\":null}]}\n\n"
    }

    /**
     * what to send for one streamed piece: without tools ([gate] null) the piece itself (same object);
     * in tool mode answer text goes through the gate (null = nothing to send yet). Reasoning is never held.
     */
    fun routePiece(gate: ApiTools.StreamGate?, p: StreamingThinkSplitter.Piece): StreamingThinkSplitter.Piece? {
        if (gate == null || p.thinking) return p
        val t = gate.push(p.text)
        return if (t.isEmpty()) null else StreamingThinkSplitter.Piece(false, t)
    }

    /**
     * the events after the last piece of a successful stream (before the optional usage chunk and [DONE]).
     * Without tools: exactly the old single finish chunk.
     */
    fun streamEnd(
        id: String, created: Long, modelId: String, finishReason: String,
        gate: ApiTools.StreamGate?, spec: ApiTools.Spec?,
        rnd: kotlin.random.Random = kotlin.random.Random.Default,
    ): List<String> {
        if (gate == null || spec == null) return listOf(event(chunk(id, created, modelId, buildJsonObject {}, finishReason)))
        val out = ArrayList<String>()
        val fin = gate.finish(spec, rnd)
        val prefix = deltaPrefix(id, created, modelId)
        if (fin.extraContent.isNotEmpty()) out += deltaEvent(prefix, StreamingThinkSplitter.Piece(false, fin.extraContent))
        if (fin.calls.isEmpty()) {
            out += event(chunk(id, created, modelId, buildJsonObject {}, finishReason))
        } else {
            ApiTools.callDeltas(fin.calls).forEach { d -> out += event(chunk(id, created, modelId, d)) }
            out += event(chunk(id, created, modelId, buildJsonObject {}, "tool_calls"))
        }
        return out
    }

    /** On a stream error in tool mode: the answer text still held back (sent before the error event). */
    fun heldOnError(gate: ApiTools.StreamGate?): String? {
        val g = gate ?: return null
        val t = g.text
        return t.substring(minOf(g.emitted.length, t.length)).takeIf { it.isNotEmpty() }
    }

    fun usage(promptTokens: Int, completionTokens: Int): JsonObject = buildJsonObject {
        put("prompt_tokens", promptTokens); put("completion_tokens", completionTokens); put("total_tokens", promptTokens + completionTokens)
    }

    /** Non-streamed body. [tools] non-null only in tool mode with ≥1 valid call. */
    fun completionBody(
        id: String, created: Long, modelId: String,
        answer: String, reasoning: String, finishReason: String, usage: JsonObject,
        tools: ApiTools.Output? = null,
    ): String = buildJsonObject {
        put("id", id); put("object", "chat.completion"); put("created", created); put("model", modelId)
        putJsonArray("choices") {
            add(buildJsonObject {
                put("index", 0)
                if (tools != null) put("message", ApiTools.messageJson(tools, reasoning))
                else putJsonObject("message") {
                    put("role", "assistant"); put("content", answer)
                    if (reasoning.isNotEmpty()) put("reasoning_content", reasoning)
                }
                put("finish_reason", if (tools != null) "tool_calls" else finishReason)
            })
        }
        put("usage", usage)
    }.toString()
}
