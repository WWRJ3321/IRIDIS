package com.iris.localai.v30

import com.iris.localai.data.UpdateNotes
import com.iris.localai.server.ApiEndpoint
import com.iris.localai.server.ApiImages
import com.iris.localai.server.ApiMultipart
import com.iris.localai.server.ApiVoice
import com.iris.localai.server.ApiVoiceModel
import com.iris.localai.server.HttpError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 3.1.5：本地 API 对外提供语音模型（/v1/audio/transcriptions、/v1/audio/speech 的 model / voice、/v1/models 列语音模型）。 */
class V315Test {
    private fun f(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = f(p).readText()
    private fun status(block: () -> Unit): Int = try { block(); 0 } catch (e: HttpError) { e.status }
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    // ---- 路由

    @Test fun routes() {
        assertEquals(ApiEndpoint.TRANSCRIPTIONS, ApiEndpoint.resolve("POST", "/v1/audio/transcriptions"))
        assertEquals(ApiEndpoint.TRANSCRIPTIONS, ApiEndpoint.resolve("POST", "/v1/audio/transcriptions/"))
        assertEquals(ApiEndpoint.SPEECH, ApiEndpoint.resolve("POST", "/v1/audio/speech"))
        assertEquals(ApiEndpoint.MODELS, ApiEndpoint.resolve("GET", "/v1/models"))
        assertEquals(ApiEndpoint.CHAT, ApiEndpoint.resolve("POST", "/v1/chat/completions"))
        assertEquals(ApiEndpoint.TAGS, ApiEndpoint.resolve("GET", "/api/tags"))
        assertEquals(405, status { ApiEndpoint.resolve("GET", "/v1/audio/transcriptions") })
        assertEquals(405, status { ApiEndpoint.resolve("POST", "/v1/models") })
        assertNull(ApiEndpoint.resolve("POST", "/v1/audio/translations"))
        assertNull(ApiEndpoint.resolve("GET", "/v1/models/foo.gguf")) // per-model lookup stays in ApiRoutes
        val routes = root("app/src/main/java/com/iris/localai/server/ApiRoutes.kt")
        assertTrue(routes.contains("ApiEndpoint.TRANSCRIPTIONS -> audioTranscriptions(req, res)"))
        assertTrue(routes.contains("authorize(req)\n        // known path"))  // auth before every endpoint
    }

    // ---- multipart

    private fun multipart(boundary: String, vararg parts: Triple<String, String?, ByteArray>): ByteArray {
        val o = ByteArrayOutputStream()
        fun w(s: String) = o.write(s.toByteArray())
        for ((name, file, data) in parts) {
            w("--$boundary\r\n")
            if (file != null) w("Content-Disposition: form-data; name=\"$name\"; filename=\"$file\"\r\nContent-Type: audio/wav\r\n\r\n")
            else w("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
            o.write(data); w("\r\n")
        }
        w("--$boundary--\r\n")
        return o.toByteArray()
    }

    @Test fun multipartParts() {
        val bin = byteArrayOf(0, 13, 10, 45, 45, 1, 2, 3, 13, 10) // CR LF and "--" inside the file
        val body = multipart("XyZ", Triple("file", "a.wav", bin), Triple("model", null, "whisper-1".toByteArray()))
        val parts = ApiMultipart.parse(body, ApiMultipart.boundary("multipart/form-data; boundary=XyZ"))
        assertEquals(2, parts.size)
        assertEquals("file", parts[0].name); assertEquals("a.wav", parts[0].fileName); assertEquals("audio/wav", parts[0].contentType)
        assertArrayEquals(bin, parts[0].data)
        assertEquals("whisper-1", parts[1].text)
        assertEquals("q b", ApiMultipart.boundary("multipart/form-data; charset=utf-8; boundary=\"q b\""))
        assertEquals(415, status { ApiMultipart.boundary("application/json") })
        assertEquals(415, status { ApiMultipart.boundary(null) })
        assertEquals(400, status { ApiMultipart.boundary("multipart/form-data") })
        assertEquals(400, status { ApiMultipart.parse("garbage".toByteArray(), "XyZ") })
        assertEquals(400, status { ApiMultipart.parse("--XyZ\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\nno end".toByteArray(), "XyZ") })
    }

    @Test fun transcriptionRequest() {
        val ct = "multipart/form-data; boundary=b1"
        val wav = wav16(FloatArray(1600), 16000, 1)
        val t = ApiVoice.parseTranscription(ct, multipart("b1",
            Triple("file", "clip.wav", wav), Triple("model", null, "sense-voice-int8".toByteArray()),
            Triple("language", null, "zh-CN".toByteArray()), Triple("response_format", null, "TEXT".toByteArray())))
        assertArrayEquals(wav, t.audio); assertEquals("clip.wav", t.fileName)
        assertEquals("sense-voice-int8", t.model); assertEquals("zh", t.language); assertEquals("text", t.format)
        val d = ApiVoice.parseTranscription(ct, multipart("b1", Triple("file", "x.mp3", byteArrayOf(1, 2))))
        assertEquals("json", d.format); assertNull(d.model); assertNull(d.language)
        assertEquals(400, status { ApiVoice.parseTranscription(ct, multipart("b1", Triple("model", null, "whisper-1".toByteArray()))) })
        assertEquals(400, status { ApiVoice.parseTranscription(ct, multipart("b1", Triple("file", "e.wav", ByteArray(0)))) })
        assertEquals(400, status { ApiVoice.parseTranscription(ct, multipart("b1", Triple("file", "a.wav", wav), Triple("response_format", null, "srt".toByteArray()))) })
        assertEquals(415, status { ApiVoice.parseTranscription("application/json", "{}".toByteArray()) })
    }

    @Test fun languages() {
        assertEquals("zh", ApiVoice.language("zh-CN")); assertEquals("zh", ApiVoice.language("zh_Hans"))
        assertEquals("en", ApiVoice.language("EN")); assertEquals("yue", ApiVoice.language("Cantonese"))
        assertEquals("yue", ApiVoice.language("zh-HK")); assertEquals("auto", ApiVoice.language("auto"))
    }

    // ---- 模型名

    private val installed = listOf(
        ApiVoiceModel("sense-voice-int8", ApiVoiceModel.ASR, true),
        ApiVoiceModel("qwen3-asr-0.6b-int8", ApiVoiceModel.ASR, false),
        ApiVoiceModel("kokoro-int8-multi-lang-v1_1", ApiVoiceModel.TTS, true),
        ApiVoiceModel("vits-melo-tts-zh_en", ApiVoiceModel.TTS, false),
    )

    @Test fun modelNames() {
        assertNull(ApiVoice.resolveModel(null, installed, ApiVoiceModel.ASR))
        assertNull(ApiVoice.resolveModel("whisper-1", installed, ApiVoiceModel.ASR))
        assertNull(ApiVoice.resolveModel("gpt-4o-transcribe", installed, ApiVoiceModel.ASR))
        assertNull(ApiVoice.resolveModel("sense-voice-int8", installed, ApiVoiceModel.ASR)) // the active one
        assertEquals("qwen3-asr-0.6b-int8", ApiVoice.resolveModel("qwen3-asr-0.6b-int8", installed, ApiVoiceModel.ASR)?.id)
        assertEquals(404, status { ApiVoice.resolveModel("whisper-large", installed, ApiVoiceModel.ASR) })
        assertEquals(404, status { ApiVoice.resolveModel("vits-melo-tts-zh_en", installed, ApiVoiceModel.ASR) }) // a TTS id is not an ASR model
        assertNull(ApiVoice.resolveModel("tts-1", installed, ApiVoiceModel.TTS))
        assertNull(ApiVoice.resolveModel("kokoro-int8-multi-lang-v1_1", installed, ApiVoiceModel.TTS))
        assertEquals("vits-melo-tts-zh_en", ApiVoice.resolveModel("vits-melo-tts-zh_en", installed, ApiVoiceModel.TTS)?.id)
        assertEquals(404, status { ApiVoice.resolveModel("x", emptyList(), ApiVoiceModel.TTS) })
    }

    @Test fun speechBody() {
        val s = ApiImages.parseSpeech(obj("""{"model":"tts-1","voice":"7","input":"你好"}"""))
        assertEquals("tts-1", s.model); assertEquals("7", s.voice); assertEquals("wav", s.format)
        assertEquals(7, ApiVoice.speaker(s.voice))
        assertNull(ApiVoice.speaker("alloy")); assertNull(ApiVoice.speaker(null)); assertNull(ApiVoice.speaker(" "))
        assertEquals(400, status { ApiVoice.speaker("103") })
        assertEquals(400, status { ApiVoice.speaker("-1") })
        val bare = ApiImages.parseSpeech(obj("""{"input":"x"}"""))
        assertNull(bare.model); assertNull(bare.voice)
    }

    // ---- 音频与结果

    private fun wav16(pcm: FloatArray, rate: Int, channels: Int): ByteArray {
        val data = ByteBuffer.allocate(pcm.size * 2 * channels).order(ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { v -> repeat(channels) { data.putShort((v * 32767).toInt().toShort()) } }
        return riff(1, channels, rate, 16, data.array())
    }

    private fun riff(fmt: Int, ch: Int, rate: Int, bits: Int, data: ByteArray): ByteArray {
        val b = ByteBuffer.allocate(44 + 10 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + 10 + data.size); b.put("WAVE".toByteArray())
        b.put("LIST".toByteArray()); b.putInt(2); b.put(byteArrayOf(1, 2)) // a chunk to skip
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(fmt.toShort()); b.putShort(ch.toShort())
        b.putInt(rate); b.putInt(rate * ch * bits / 8); b.putShort((ch * bits / 8).toShort()); b.putShort(bits.toShort())
        b.put("data".toByteArray()); b.putInt(data.size); b.put(data)
        return b.array()
    }

    @Test fun wavReading() {
        val p = ApiVoice.readWav(wav16(floatArrayOf(0f, 0.5f, -0.5f), 44100, 2))!!
        assertEquals(44100, p.sampleRate); assertEquals(3, p.samples.size)
        assertEquals(0.5f, p.samples[1], 0.001f); assertEquals(-0.5f, p.samples[2], 0.001f)
        val fl = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.25f).putFloat(-1f).array()
        val pf = ApiVoice.readWav(riff(3, 1, 16000, 32, fl))!!
        assertEquals(0.25f, pf.samples[0], 1e-6f); assertEquals(-1f, pf.samples[1], 1e-6f)
        val p8 = ApiVoice.readWav(riff(1, 1, 8000, 8, byteArrayOf(128.toByte(), 255.toByte())))!!
        assertEquals(0f, p8.samples[0], 1e-6f); assertTrue(p8.samples[1] > 0.98f)
        assertEquals(16000, ApiVoice.readWav(wav16(FloatArray(32000), 16000, 1), maxSec = 1f)!!.samples.size) // capped
        assertNull(ApiVoice.readWav("ID3 not a wav file".toByteArray()))          // mp3 etc. → platform decoder
        assertEquals(400, status { ApiVoice.readWav(riff(2, 1, 16000, 4, ByteArray(8))) }) // ADPCM
    }

    @Test fun resultBody() {
        val (t, b) = ApiVoice.transcriptionBody("他说\"好\"", "json")
        assertTrue(t.startsWith("application/json"))
        assertEquals("他说\"好\"", Json.parseToJsonElement(b).jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("text/plain; charset=utf-8" to "abc", ApiVoice.transcriptionBody("abc", "text"))
        assertEquals("你好世界。", ApiVoice.join(listOf("你好", " 世界。 ")))
        assertEquals("Hello world. Next one", ApiVoice.join(listOf("Hello", "world.", "Next one")))
        assertEquals("用 Kotlin写", ApiVoice.join(listOf("用 Kotlin", "写")))
        assertEquals("", ApiVoice.join(listOf("", "  ")))
    }

    @Test fun wiring() {
        val media = root("app/src/main/java/com/iris/localai/server/AppApiMedia.kt")
        assertTrue(media.contains("rec.transcribeLong(samples, ApiVoice::join)"))
        assertTrue(media.contains("asrLock.withLockCatching"))           // one transcription at a time
        val speech = root("app/src/main/java/com/iris/localai/voice/SpeechEngines.kt")
        assertTrue(speech.contains("suspend fun prepare(lang: String, only: VoicePack? = null)"))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$d/strings.xml")
            assertTrue(d, Regex("name=\"api264_more\">[^<]*/v1/audio/transcriptions").containsMatchIn(x))
            assertTrue("$d b315_n1", x.contains("name=\"b315_n1\""))
        }
    }

    // ---- 发布

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.1.5", r.version)
        assertTrue(r.items.isNotEmpty() && r.items.all { it.res != 0 })
        assertEquals("3.1.4", UpdateNotes.find("3.1.4")?.version)
        val cl = root("CHANGELOG.md")
        assertTrue(cl.indexOf("## 3.1.5") in 0 until cl.indexOf("## 3.1.4"))
        assertFalse(cl.substringBefore("## 3.1.4").contains("未真机测试"))
        val gradle = root("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 319"))
        assertTrue(gradle.contains("versionName = \"3.1.5\""))
    }
}
