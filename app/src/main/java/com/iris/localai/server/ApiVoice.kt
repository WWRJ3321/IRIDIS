package com.iris.localai.server

/**
 * 3.1.5：本地 API 的语音端点（纯逻辑，单测覆盖）。
 *
 *   POST /v1/audio/transcriptions  multipart/form-data：file、model、language、response_format=json|text
 *   POST /v1/audio/speech          JSON：model、input、voice、response_format=wav|pcm、speed
 *
 * 路由表、multipart 解析、WAV 读取、模型名解析与分段拼接都在这里；真正的识别 / 合成在
 * [ApiMedia]（应用里是 sherpa-onnx 的 [com.iris.localai.voice.SpeechRecognizer] / SpeechSynthesizer）。
 */

/** An installed voice model as /v1/models lists it. [kind] = "asr" or "tts"; [active] = the one set in 设置 › 语音. */
data class ApiVoiceModel(val id: String, val kind: String, val active: Boolean) {
    companion object {
        const val ASR = "asr"
        const val TTS = "tts"
    }
}

/** Parsed /v1/audio/transcriptions request. [language] is normalised ("zh-CN" → "zh"), null = not given. */
class ApiTranscription(
    val audio: ByteArray,
    val fileName: String?,
    val model: String?,
    val language: String?,
    val format: String,
)

/** One part of a multipart/form-data body. */
class MultipartPart(val name: String, val fileName: String?, val contentType: String?, val data: ByteArray) {
    val text: String get() = data.decodeToString()
}

/** The endpoints and the method each takes; a known path with another method is 405, not 404. */
enum class ApiEndpoint(val method: String, val path: String) {
    MODELS("GET", "/v1/models"),
    TAGS("GET", "/api/tags"),
    CHAT("POST", "/v1/chat/completions"),
    OLLAMA_CHAT("POST", "/api/chat"),
    IMAGES("POST", "/v1/images/generations"),
    SPEECH("POST", "/v1/audio/speech"),
    TRANSCRIPTIONS("POST", "/v1/audio/transcriptions");

    companion object {
        /** The endpoint for [method] [path]; null for an unknown path; [HttpError] 405 for a known path with the wrong method. */
        fun resolve(method: String, path: String): ApiEndpoint? {
            val p = path.trimEnd('/').ifEmpty { "/" }
            val hit = entries.filter { it.path == p }
            if (hit.isEmpty()) return null
            return hit.firstOrNull { it.method == method } ?: throw HttpError(405, "method $method not allowed on $p")
        }
    }
}

object ApiMultipart {
    /** The boundary of a `multipart/form-data` Content-Type; [HttpError] 415 / 400 otherwise. */
    fun boundary(contentType: String?): String {
        val ct = contentType?.trim().orEmpty()
        if (!ct.startsWith("multipart/form-data", ignoreCase = true)) {
            throw HttpError(415, "send multipart/form-data with the audio in a 'file' field")
        }
        val raw = ct.split(';').map { it.trim() }
            .firstOrNull { it.startsWith("boundary=", ignoreCase = true) }
            ?.substringAfter('=')?.trim()?.removeSurrounding("\"")
        if (raw.isNullOrEmpty() || raw.length > 200) throw HttpError(400, "multipart boundary missing")
        return raw
    }

    /** Splits [body] at `--boundary` lines (RFC 7578). Parts without a name are skipped. */
    fun parse(body: ByteArray, boundary: String): List<MultipartPart> {
        val delim = ("--$boundary").toByteArray(Charsets.ISO_8859_1)
        val out = ArrayList<MultipartPart>()
        var pos = indexOf(body, delim, 0)
        if (pos < 0) throw HttpError(400, "malformed multipart body")
        while (true) {
            var start = pos + delim.size
            // "--" right after the delimiter = closing boundary
            if (start + 1 < body.size && body[start] == '-'.code.toByte() && body[start + 1] == '-'.code.toByte()) break
            start = skipLineEnd(body, start)
            val headEnd = indexOf(body, CRLFCRLF, start).let { if (it >= 0) it to 4 else indexOf(body, LFLF, start) to 2 }
            if (headEnd.first < 0) throw HttpError(400, "malformed multipart part headers")
            val headers = String(body, start, headEnd.first - start, Charsets.UTF_8)
            val dataStart = headEnd.first + headEnd.second
            val next = indexOf(body, delim, dataStart)
            if (next < 0) throw HttpError(400, "multipart body not terminated")
            var dataEnd = next
            if (dataEnd >= 2 && body[dataEnd - 2] == '\r'.code.toByte() && body[dataEnd - 1] == '\n'.code.toByte()) dataEnd -= 2
            else if (dataEnd >= 1 && body[dataEnd - 1] == '\n'.code.toByte()) dataEnd -= 1
            var name: String? = null; var fileName: String? = null; var type: String? = null
            headers.split('\n').map { it.trim() }.forEach { h ->
                val k = h.substringBefore(':').trim().lowercase()
                val v = h.substringAfter(':', "").trim()
                when (k) {
                    "content-disposition" -> { name = param(v, "name"); fileName = param(v, "filename") }
                    "content-type" -> type = v
                }
            }
            name?.let { out.add(MultipartPart(it, fileName, type, body.copyOfRange(dataStart, maxOf(dataStart, dataEnd)))) }
            pos = next
        }
        return out
    }

    private val CRLFCRLF = byteArrayOf(13, 10, 13, 10)
    private val LFLF = byteArrayOf(10, 10)

    private fun skipLineEnd(b: ByteArray, i: Int): Int {
        var j = i
        while (j < b.size && (b[j] == ' '.code.toByte() || b[j] == '\t'.code.toByte())) j++
        if (j < b.size && b[j] == '\r'.code.toByte()) j++
        if (j < b.size && b[j] == '\n'.code.toByte()) j++
        return j
    }

    /** `form-data; name="file"; filename="a.wav"` → value of [key] (quoted or bare). */
    internal fun param(header: String, key: String): String? =
        header.split(';').map { it.trim() }.firstOrNull { it.substringBefore('=').trim().equals(key, true) && it.contains('=') }
            ?.substringAfter('=')?.trim()?.removeSurrounding("\"")

    internal fun indexOf(hay: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty()) return from
        val first = needle[0]
        var i = maxOf(0, from)
        val last = hay.size - needle.size
        outer@ while (i <= last) {
            if (hay[i] != first) { i++; continue }
            for (k in 1 until needle.size) if (hay[i + k] != needle[k]) { i++; continue@outer }
            return i
        }
        return -1
    }
}

object ApiVoice {
    /** OpenAI model names clients send by default: they mean "the voice model set in the app". */
    val ASR_ALIASES = setOf("whisper-1", "gpt-4o-transcribe", "gpt-4o-mini-transcribe", "default")
    val TTS_ALIASES = setOf("tts-1", "tts-1-hd", "gpt-4o-mini-tts", "default")
    /** OpenAI voice names; they map to the app's own voice. */
    val OPENAI_VOICES = setOf("alloy", "ash", "ballad", "coral", "echo", "fable", "nova", "onyx", "sage", "shimmer", "verse")
    /** Highest speaker id (Kokoro multi-lang has 103 voices; as in 设置 › 语音). */
    const val MAX_SPEAKER = 102
    /** Longest audio transcribed in one request (16 MB body cap applies too). */
    const val MAX_AUDIO_SEC = 600f

    fun parseTranscription(contentType: String?, body: ByteArray): ApiTranscription {
        val parts = ApiMultipart.parse(body, ApiMultipart.boundary(contentType))
        val file = parts.firstOrNull { it.name == "file" } ?: throw HttpError(400, "'file' is required")
        if (file.data.isEmpty()) throw HttpError(400, "'file' is empty")
        fun field(n: String) = parts.firstOrNull { it.name == n && it.fileName == null }?.text?.trim()?.takeIf { it.isNotEmpty() }
        val fmt = (field("response_format") ?: "json").lowercase()
        if (fmt != "json" && fmt != "text") throw HttpError(400, "only response_format json or text is supported on device")
        return ApiTranscription(
            audio = file.data,
            fileName = file.fileName,
            model = field("model"),
            language = field("language")?.let(::language),
            format = fmt,
        )
    }

    /** ISO-639-1 from a language tag: "zh-CN" / "zh_Hans" → "zh", "Cantonese"/"yue" → "yue"; "auto" stays. */
    fun language(raw: String): String {
        val s = raw.trim().lowercase()
        return when {
            s == "auto" || s.isEmpty() -> "auto"
            s == "cantonese" || s.startsWith("yue") || s == "zh-hk" -> "yue"
            else -> s.substringBefore('-').substringBefore('_')
        }
    }

    /**
     * The model id to use for a request: null = the active one (no model, an OpenAI alias, or the
     * active id itself); an installed id otherwise. Unknown names → 404 with the installed list.
     */
    fun resolveModel(requested: String?, installed: List<ApiVoiceModel>, kind: String): ApiVoiceModel? {
        val mine = installed.filter { it.kind == kind }
        val r = requested?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val aliases = if (kind == ApiVoiceModel.ASR) ASR_ALIASES else TTS_ALIASES
        if (r.lowercase() in aliases) return null
        val hit = mine.firstOrNull { it.id == r } ?: mine.firstOrNull { it.id.equals(r, true) }
            ?: throw HttpError(404, "${if (kind == ApiVoiceModel.ASR) "speech recognition" else "voice"} model '$r' not found; installed: " +
                (mine.joinToString { it.id }.ifEmpty { "none" }))
        return if (hit.active) null else hit
    }

    /** `voice` → speaker id: a number picks that speaker (multi-speaker voices); names / absent → null (the app's speaker). */
    fun speaker(voice: String?): Int? {
        val v = voice?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        v.toIntOrNull()?.let { if (it < 0 || it > MAX_SPEAKER) throw HttpError(400, "'voice' speaker id must be 0–$MAX_SPEAKER"); return it }
        return null
    }

    /** Body of a transcription reply: (content type, body). */
    fun transcriptionBody(text: String, format: String): Pair<String, String> =
        if (format == "text") "text/plain; charset=utf-8" to text
        else "application/json; charset=utf-8" to "{\"text\":${HttpServer.jsonString(text)}}"

    /**
     * Joins recognised segments: a space between two Latin / digit edges ("hello" + "world"),
     * nothing between CJK text ("你好" + "世界").
     */
    fun join(segments: List<String>): String {
        val sb = StringBuilder()
        for (raw in segments) {
            val s = raw.trim()
            if (s.isEmpty()) continue
            if (sb.isNotEmpty() && latin(sb.last()) && latin(s.first())) sb.append(' ')
            else if (sb.isNotEmpty() && sb.last() in ".,!?;:" && latin(s.first())) sb.append(' ')
            sb.append(s)
        }
        return sb.toString()
    }

    private fun latin(c: Char) = c.code < 0x2E80 && (c.isLetterOrDigit() || c == '\'')

    /** Mono PCM in -1..1 and its sample rate. */
    class Pcm(val samples: FloatArray, val sampleRate: Int)

    /**
     * Reads a RIFF/WAVE file (PCM 8/16/24/32-bit or 32-bit float, any channel count → mono).
     * Null when [b] is not WAV (the app then decodes it with the platform decoder);
     * [HttpError] 400 for a WAV we cannot read. Stops after [maxSec].
     */
    fun readWav(b: ByteArray, maxSec: Float = MAX_AUDIO_SEC): Pcm? {
        if (b.size < 12 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF" || String(b, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var i = 12
        var fmt = -1; var channels = 0; var rate = 0; var bits = 0
        while (i + 8 <= b.size) {
            val id = String(b, i, 4, Charsets.US_ASCII)
            val size = bb.getInt(i + 4).toLong() and 0xFFFFFFFFL
            val body = i + 8
            when (id) {
                "fmt " -> {
                    if (size < 16 || body + 16 > b.size) throw HttpError(400, "bad WAV header")
                    fmt = bb.getShort(body).toInt() and 0xFFFF
                    channels = bb.getShort(body + 2).toInt() and 0xFFFF
                    rate = bb.getInt(body + 4)
                    bits = bb.getShort(body + 14).toInt() and 0xFFFF
                    if (fmt == 0xFFFE && size >= 26 && body + 26 <= b.size) fmt = bb.getShort(body + 24).toInt() and 0xFFFF // WAVE_FORMAT_EXTENSIBLE
                }
                "data" -> {
                    if (fmt < 0) throw HttpError(400, "bad WAV: data before fmt")
                    if (channels !in 1..16 || rate !in 1000..384_000) throw HttpError(400, "bad WAV header")
                    val bytesPer = bits / 8
                    val ok = (fmt == 1 && bits in setOf(8, 16, 24, 32)) || (fmt == 3 && bits == 32)
                    if (!ok) throw HttpError(400, "unsupported WAV encoding (format $fmt, $bits-bit); send PCM or float WAV, or mp3 / m4a / ogg / flac")
                    val end = minOf(b.size.toLong(), body + size).toInt()
                    val frameBytes = bytesPer * channels
                    var frames = (end - body) / frameBytes
                    frames = minOf(frames.toLong(), (maxSec * rate).toLong()).toInt()
                    val out = FloatArray(frames)
                    var p = body
                    for (f in 0 until frames) {
                        var sum = 0f
                        for (c in 0 until channels) {
                            sum += when {
                                fmt == 3 -> bb.getFloat(p)
                                bits == 8 -> ((b[p].toInt() and 0xFF) - 128) / 128f
                                bits == 16 -> bb.getShort(p) / 32768f
                                bits == 24 -> (((b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or (b[p + 2].toInt() shl 16))) / 8388608f
                                else -> bb.getInt(p) / 2147483648f
                            }
                            p += bytesPer
                        }
                        out[f] = (sum / channels).let { if (it.isNaN()) 0f else it.coerceIn(-1f, 1f) }
                    }
                    return Pcm(out, rate)
                }
            }
            i = (body + size + (size and 1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (i <= body - 8) break
        }
        throw HttpError(400, "bad WAV: no data chunk")
    }
}
