package com.iris.localai.server

import com.iris.localai.agent.core.ParsedReply
import com.iris.localai.agent.core.ToolCallParser
import com.iris.localai.engine.PromptMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * 4.0.0 Beta4 第4包（GitHub #23）：OpenAI 兼容的 tool calling（只在 /v1/chat/completions）。
 *
 * 只有请求带了至少一个有效的 `tools` 函数、且 `tool_choice` 不是 "none" 时才进入这里（[parseSpec] 返回非 null）；
 * 否则 [ChatRequest.tools] 为 null，解析、提示词、生成、响应都走原来的代码，一个字节都不变。
 * App 内智能体不用这里（ToolCallParser 只被调用，不改它的状态：不设 knownTools、不用别名/模糊改名）。
 * 纯逻辑，无引擎依赖（V4000022Test）。
 */
object ApiTools {

    /** One function from the request's `tools`. [parameters] is passed through as given (JSON schema). */
    data class Fn(val name: String, val description: String?, val parameters: JsonElement?)

    /** `tool_choice`. */
    sealed interface Choice {
        data object Auto : Choice
        data object Required : Choice
        data class Named(val name: String) : Choice
    }

    data class Spec(val functions: List<Fn>, val choice: Choice) {
        val names: List<String> get() = functions.map { it.name }
    }

    /** A call the model made, in OpenAI form; [arguments] is the JSON object as a string. */
    data class Call(val id: String, val name: String, val arguments: String)

    data class Output(val content: String?, val calls: List<Call>)

    /** A model that hallucinates the tool's answer writes this next; generation is stopped there. */
    const val HALLUCINATED_RESULT = "<tool_response>"

    private val FN_NAME = Regex("^[A-Za-z_][A-Za-z0-9_.\\-]{0,63}$")
    private const val MAX_TOOLS = 128

    // ---------------------------------------------------------------- request

    /**
     * The tool spec of a request, or null = no tool mode (old path): `tools` missing / not an array /
     * no valid `{"type":"function","function":{"name":…}}` entry, or `tool_choice` "none".
     * Invalid entries are skipped (unknown fields were always ignored). A named `tool_choice` for a
     * function not in `tools` is a 400.
     */
    fun parseSpec(root: JsonObject): Spec? {
        val arr = root["tools"] as? JsonArray ?: return null
        val fns = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val type = o.str("type")
            if (type != null && type != "function") return@mapNotNull null
            val f = o["function"] as? JsonObject ?: return@mapNotNull null
            val name = f.str("name")?.trim()?.takeIf { FN_NAME.matches(it) } ?: return@mapNotNull null
            Fn(name, f.str("description")?.takeIf { it.isNotBlank() }, f["parameters"]?.takeIf { it !is JsonNull })
        }.distinctBy { it.name }.take(MAX_TOOLS)
        if (fns.isEmpty()) return null
        val choice: Choice = when (val c = root["tool_choice"]) {
            null, JsonNull -> Choice.Auto
            is JsonPrimitive -> when (c.contentOrNull?.trim()?.lowercase()) {
                "none" -> return null
                "required", "any" -> Choice.Required
                else -> Choice.Auto
            }
            is JsonObject -> {
                val n = (c["function"] as? JsonObject)?.str("name") ?: c.str("name")
                if (n == null) Choice.Auto
                else {
                    if (fns.none { it.name == n }) throw HttpError(400, "tool_choice names function '$n', which is not in 'tools'")
                    Choice.Named(n)
                }
            }
            else -> Choice.Auto
        }
        return Spec(fns, choice)
    }

    /**
     * the messages of a tool-mode request. Same as the old mapping for system / developer / user /
     * plain assistant messages; in addition an assistant's `tool_calls` are written back after its
     * text as `<tool_call>…</tool_call>`, and `tool` / legacy `function` messages become a user turn
     * `<tool_response>…</tool_response>` (consecutive results share one turn, as Qwen / Hermes templates do).
     */
    fun renderMessages(msgs: JsonArray, imagesOf: (JsonObject) -> List<String>, textOf: (JsonElement?) -> String): List<PromptMessage> {
        val out = ArrayList<PromptMessage>()
        var pendingResults = ArrayList<String>()
        fun flushResults() {
            if (pendingResults.isEmpty()) return
            out += PromptMessage(PromptMessage.USER, pendingResults.joinToString("\n") { "<tool_response>\n$it\n</tool_response>" })
            pendingResults = ArrayList()
        }
        for (el in msgs) {
            val o = el as? JsonObject ?: throw HttpError(400, "each message must be an object")
            when (o.str("role")) {
                "tool", "function" -> { pendingResults += textOf(o["content"]); continue }
                "system", "developer" -> { flushResults(); out += PromptMessage(PromptMessage.SYSTEM, textOf(o["content"])) }
                "user" -> {
                    flushResults()
                    val imgs = imagesOf(o)
                    if (imgs.size > ApiImages.MAX_IMAGES) throw HttpError(400, "at most ${ApiImages.MAX_IMAGES} images per message")
                    out += PromptMessage(PromptMessage.USER, textOf(o["content"]), imgs)
                }
                "assistant" -> {
                    flushResults()
                    val text = textOf(o["content"])
                    val calls = renderCalls(o["tool_calls"]) + listOfNotNull(legacyFunctionCall(o["function_call"]))
                    val all = (listOf(text).filter { it.isNotBlank() } + calls).joinToString("\n")
                    out += PromptMessage(PromptMessage.ASSISTANT, if (calls.isEmpty()) text else all)
                }
                else -> Unit // unknown roles are dropped, as before
            }
        }
        flushResults()
        return out
    }

    private fun renderCalls(el: JsonElement?): List<String> {
        val arr = el as? JsonArray ?: return emptyList()
        return arr.mapNotNull { c ->
            val o = c as? JsonObject ?: return@mapNotNull null
            val f = o["function"] as? JsonObject ?: return@mapNotNull null
            callBlock(f.str("name") ?: return@mapNotNull null, f["arguments"])
        }
    }

    private fun legacyFunctionCall(el: JsonElement?): String? {
        val f = el as? JsonObject ?: return null
        return callBlock(f.str("name") ?: return null, f["arguments"])
    }

    /** `<tool_call>\n{"name":…,"arguments":{…}}\n</tool_call>`; string arguments are parsed back into an object when they are JSON. */
    fun callBlock(name: String, arguments: JsonElement?): String {
        val args: JsonElement = when (arguments) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonPrimitive -> if (arguments.isString) {
                val s = arguments.content.trim()
                if (s.isEmpty()) JsonObject(emptyMap())
                else runCatching { kotlinx.serialization.json.Json.parseToJsonElement(s) }.getOrElse { arguments }
            } else arguments
            else -> arguments
        }
        return "<tool_call>\n" + buildJsonObject { put("name", name); put("arguments", args) } + "\n</tool_call>"
    }

    // ---------------------------------------------------------------- prompt

    /** The system block listing the functions (Qwen2.5 / Hermes wording, which most local models were trained on). */
    fun systemBlock(spec: Spec): String = buildString {
        append("# Tools\n\n")
        append("You may call one or more functions to assist with the user query.\n\n")
        append("You are provided with function signatures within <tools></tools> XML tags:\n<tools>\n")
        spec.functions.forEach { f ->
            append(buildJsonObject {
                put("type", "function")
                putJsonObject("function") {
                    put("name", f.name)
                    f.description?.let { put("description", it) }
                    f.parameters?.let { put("parameters", it) }
                }
            }.toString()).append('\n')
        }
        append("</tools>\n\n")
        append("For each function call, return a json object with function name and arguments within <tool_call></tool_call> XML tags:\n")
        append("<tool_call>\n{\"name\": <function-name>, \"arguments\": <args-json-object>}\n</tool_call>")
        when (val c = spec.choice) {
            Choice.Auto -> append("\n\nIf no function is needed, answer directly without <tool_call>.")
            Choice.Required -> append("\n\nYou must call at least one of these functions in this reply.")
            is Choice.Named -> append("\n\nYou must call the function \"${c.name}\" in this reply.")
        }
    }

    /** [history] with the tool block added to its first system message (or as a new leading system message). */
    fun withToolBlock(history: List<PromptMessage>, spec: Spec): List<PromptMessage> {
        val block = systemBlock(spec)
        val i = history.indexOfFirst { it.role == PromptMessage.SYSTEM }
        if (i < 0) return listOf(PromptMessage(PromptMessage.SYSTEM, block)) + history
        val sys = history[i]
        val merged = if (sys.content.isBlank()) block else sys.content.trimEnd() + "\n\n" + block
        return history.toMutableList().also { it[i] = sys.copy(content = merged) }
    }

    // ---------------------------------------------------------------- output

    /** `call_` + 24 random letters/digits. */
    fun newCallId(rnd: kotlin.random.Random = kotlin.random.Random.Default): String {
        val abc = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return "call_" + (1..24).map { abc[rnd.nextInt(abc.length)] }.joinToString("")
    }

    /** The request's spelling of [raw]: exact, else case-insensitive exact. No aliases, no fuzzy matching. */
    fun resolveName(raw: String, names: List<String>): String? {
        val t = raw.trim()
        return names.firstOrNull { it == t } ?: names.firstOrNull { it.equals(t, ignoreCase = true) }
    }

    /**
     * The model's answer (reasoning already split off) read for calls with the agent's [ToolCallParser],
     * kept only when the name is one of the request's functions. No valid call → [Output.calls] empty and
     * [Output.content] the answer unchanged (the caller then answers exactly as without tools).
     */
    fun parseOutput(answer: String, spec: Spec, rnd: kotlin.random.Random = kotlin.random.Random.Default): Output {
        val names = spec.names
        val calls = ArrayList<Call>()
        val prose = ArrayList<String>()
        var rest = answer
        var guard = 0
        while (rest.isNotBlank() && guard++ < 32) {
            val p = runCatching { ToolCallParser.parse(rest) }.getOrNull()
            if (p !is ParsedReply.Call) break
            val end = runCatching { ToolCallParser.callEnd(rest) }.getOrNull()
            val name = resolveName(p.call.name, names)
            if (name != null) {
                if (p.before.isNotBlank()) prose += p.before.trim()
                calls += Call(newCallId(rnd), name, p.call.args.toString())
            } else if (calls.isEmpty() && (end == null || end <= 0)) break
            if (end == null || end <= 0 || end >= rest.length) { rest = ""; break }
            rest = rest.substring(end)
        }
        if (calls.isEmpty()) return Output(answer, emptyList())
        // trailing prose after the last call, minus any hallucinated result / leftover call markup
        val tail = rest.substringBefore(HALLUCINATED_RESULT)
        val tailText = runCatching { ToolCallParser.stripCalls(tail) }.getOrDefault(tail).trim()
        if (tailText.isNotEmpty()) prose += tailText
        val content = prose.joinToString("\n").trim().ifEmpty { null }
        return Output(content, calls)
    }

    // ---------------------------------------------------------------- response JSON

    fun toolCallsJson(calls: List<Call>, withIndex: Boolean = false): JsonArray = JsonArray(calls.mapIndexed { i, c -> callJson(c, if (withIndex) i else null) })

    fun callJson(c: Call, index: Int?): JsonObject = buildJsonObject {
        if (index != null) put("index", index)
        put("id", c.id); put("type", "function")
        putJsonObject("function") { put("name", c.name); put("arguments", c.arguments) }
    }

    /** Non-streamed `choices[0].message` for a reply with calls. */
    fun messageJson(out: Output, reasoning: String): JsonObject = buildJsonObject {
        put("role", "assistant")
        if (out.content == null) put("content", JsonNull) else put("content", out.content)
        if (reasoning.isNotEmpty()) put("reasoning_content", reasoning)
        put("tool_calls", toolCallsJson(out.calls))
    }

    /** SSE `delta` objects for the calls: one chunk per call, each with its index (OpenAI streaming form). */
    fun callDeltas(calls: List<Call>): List<JsonObject> = calls.mapIndexed { i, c ->
        buildJsonObject { putJsonArray("tool_calls") { add(callJson(c, i)) } }
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    // ---------------------------------------------------------------- streaming hold-back

    /**
     * streamed answer text in tool mode: everything is passed through until something that can start a
     * call appears (a call tag / fence, or a `{` that opens the answer); from there the rest is held back,
     * to be read as calls at the end ([finish]). A possible start of a marker at the very end is held until
     * it is resolved. Without a call the held text is released at the end, so the client gets the same text.
     */
    class StreamGate {
        private val pending = StringBuilder()
        private val all = StringBuilder()
        private val emittedSb = StringBuilder()
        var holding = false
            private set

        val emitted: String get() = emittedSb.toString()
        val text: String get() = all.toString()

        fun push(t: String): String {
            if (t.isEmpty()) return ""
            all.append(t)
            if (holding) return ""
            pending.append(t)
            val s = pending.toString()
            // a `{` opening the answer (only whitespace before it, nothing sent yet) may be a bare JSON call
            if (emittedSb.isBlank()) {
                val lead = s.indexOfFirst { !it.isWhitespace() }
                if (lead >= 0 && s[lead] == '{') return hold(s, lead)
            }
            val at = MARKERS.mapNotNull { m -> s.indexOf(m, ignoreCase = true).takeIf { it >= 0 } }.minOrNull()
            if (at != null) return hold(s, at)
            // hold back a tail that could still become a marker
            var keep = 0
            for (m in MARKERS) {
                var k = minOf(m.length - 1, s.length)
                while (k > keep) {
                    if (s.regionMatches(s.length - k, m, 0, k, ignoreCase = true)) { keep = k; break }
                    k--
                }
            }
            val out = s.substring(0, s.length - keep)
            pending.delete(0, s.length - keep)
            emittedSb.append(out)
            return out
        }

        private fun hold(s: String, at: Int): String {
            holding = true
            val out = s.substring(0, at)
            pending.setLength(0)
            emittedSb.append(out)
            return out
        }

        /**
         * End of the answer. [Finish.calls] non-empty → send [Finish.extraContent] (prose not yet sent, if any),
         * then the call deltas with finish_reason "tool_calls". Empty → send [Finish.extraContent]
         * (everything held back) and finish as usual.
         */
        fun finish(spec: Spec, rnd: kotlin.random.Random = kotlin.random.Random.Default): Finish {
            val full = all.toString()
            val out = parseOutput(full.trim(), spec, rnd)
            if (out.calls.isEmpty()) {
                val held = full.substring(minOf(emittedSb.length, full.length))
                emittedSb.append(held)
                return Finish(held, emptyList(), null)
            }
            val sent = emittedSb.toString().trim()
            val c = out.content.orEmpty()
            val extra = when {
                c.isEmpty() -> ""
                sent.isEmpty() -> c
                c.startsWith(sent) -> c.substring(sent.length)
                else -> ""
            }
            return Finish(extra, out.calls, out.content)
        }

        data class Finish(val extraContent: String, val calls: List<Call>, val content: String?)

        companion object {
            val MARKERS = listOf("<tool_call>", "<|tool_call>", "<ifm|tool_call>", "<function=", "<function ", "```tool", "tool_call:", "<tool_response>")
        }
    }
}
