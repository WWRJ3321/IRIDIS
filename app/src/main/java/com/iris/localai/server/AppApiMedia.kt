package com.iris.localai.server

import com.iris.localai.imagegen.ImageGenRepository
import com.iris.localai.imagegen.RepositoryImageGenBackend
import com.iris.localai.AppContainer
import com.iris.localai.agent.tools.GenerateImageTool
import com.iris.localai.voice.ASR_SAMPLE_RATE
import com.iris.localai.voice.AudioFileDecoder
import com.iris.localai.voice.CloneAudio
import com.iris.localai.voice.PackState
import com.iris.localai.voice.VoiceKind
import com.iris.localai.voice.VoicePack

/**
 * [ApiMedia] on the app: 生图 through the same backend as the agent's generate_image (model from
 * 设置 › 智能体 › 生图, chat model unloaded for a large image model when 内存不够先卸 is on), 朗读 through
 * the app's [com.iris.localai.voice.SpeechSynthesizer] with the voice set in 设置 › 语音.
 */
class AppApiMedia(private val context: android.content.Context, private val c: AppContainer) : ApiMedia {
    private val backend by lazy {
        RepositoryImageGenBackend(ImageGenRepository(context), yielder = { c.agent.chatYield })
    }
    private val imageLock = kotlinx.coroutines.sync.Mutex()
    private val speechLock = kotlinx.coroutines.sync.Mutex()

    override fun imageModels(): List<String> = runCatching { backend.runnableModels().map { it.id } }.getOrDefault(emptyList())

    override suspend fun generateImage(p: ApiImageGen, model: String?): Result<ByteArray> = imageLock.withLockCatching {
        val a = c.agent.settings.settings.value
        val m = GenerateImageTool.pickModel(backend.runnableModels(), model ?: a.imageModel, withRef = false)
            ?: throw IllegalStateException("no image model")
        val parsed = GenerateImageTool.Parsed(p.prompt, p.negative, p.width, p.height, p.steps, p.cfg, p.seed, null, 0.75f)
        val req = GenerateImageTool.request(parsed, m, null, a.imageLowMemOn)
        val restore = if (a.imageLowMemOn) runCatching { backend.makeRoomAlways() }.getOrNull()
            else if (a.imageMakeRoom) runCatching { backend.makeRoom(m) }.getOrNull() else null
        try {
            backend.generate(req, m) { _, _ -> }.getOrThrow()
        } catch (e: kotlinx.coroutines.CancellationException) {
            backend.cancel(); throw e
        } finally {
            if (restore != null) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { backend.releaseNow() }
                kotlinx.coroutines.delay(500)
                runCatching { restore() }
            }
        }
    }

    override fun speechAvailable(): Boolean = runCatching { c.synthesizer.isAvailable }.getOrDefault(false)

    override suspend fun speech(text: String, speed: Float, speaker: Int?): Result<Pair<FloatArray, Int>> = speechLock.withLockCatching {
        val syn = c.synthesizer
        syn.prepare()
        val parts = ArrayList<FloatArray>()
        val sid = speaker?.coerceIn(0, ApiVoice.MAX_SPEAKER) ?: c.settings.current.ttsSpeakerId
        syn.speak(text, sid, speed) { parts.add(it.copyOf()); true }
        val out = FloatArray(parts.sumOf { it.size })
        var at = 0
        parts.forEach { System.arraycopy(it, 0, out, at, it.size); at += it.size }
        if (out.isEmpty()) throw IllegalStateException("the voice produced no audio")
        out to syn.sampleRate
    }

    // ---- 3.1.5：语音模型对外（/v1/models、/v1/audio/transcriptions） ----

    private val asrLock = kotlinx.coroutines.sync.Mutex()

    /** The voice /v1/audio/speech speaks with right now (system TTS, a cloned voice, an imported or a built-in model). */
    private fun activeTtsId(): String? = runCatching {
        val syn = c.synthesizer
        when {
            syn.systemSelected() -> SYSTEM_TTS_ID
            syn.activeClone() != null -> VoicePack.CLONE_ZIPVOICE.id
            else -> syn.activeCustom()?.packId ?: syn.activePack()?.id
        }
    }.getOrNull()

    override fun voiceModels(): List<ApiVoiceModel> = runCatching {
        val states = c.voiceStore.states.value
        val installed = VoicePack.entries.filter { states[it] == PackState.Installed }
        val asrActive = c.recognizer.activePack()
        val asr = installed.filter { it.kind == VoiceKind.ASR }.map { ApiVoiceModel(it.id, ApiVoiceModel.ASR, it == asrActive) }
        val ttsActive = activeTtsId()
        val tts = installed.filter { it.kind == VoiceKind.TTS }.map { ApiVoiceModel(it.id, ApiVoiceModel.TTS, it.id == ttsActive) }
        val extra = ttsActive?.takeIf { id -> tts.none { it.id == id } }?.let { listOf(ApiVoiceModel(it, ApiVoiceModel.TTS, true)) }.orEmpty()
        asr + tts + extra
    }.getOrDefault(emptyList())

    override fun transcriptionAvailable(): Boolean = runCatching { c.recognizer.isAvailable }.getOrDefault(false)

    override suspend fun transcribe(audio: ByteArray, fileName: String?, language: String?, model: String?): Result<String> = asrLock.withLockCatching {
        val pcm = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decode(audio, fileName) }
        val samples = CloneAudio.resample(pcm.samples, pcm.sampleRate, ASR_SAMPLE_RATE)
        val lang = language?.takeIf { it in ASR_LANGUAGES } ?: if (language == null) c.settings.current.asrLanguage else "auto"
        val rec = c.recognizer
        rec.prepare(lang, model?.let { VoicePack.byId(it) })
        rec.transcribeLong(samples, ApiVoice::join)
    }

    /** WAV read directly; anything else through the platform decoder (from a temp file). */
    private fun decode(audio: ByteArray, fileName: String?): ApiVoice.Pcm {
        ApiVoice.readWav(audio)?.let { return it }
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()?.filter { it.isLetterOrDigit() }?.take(5)?.ifEmpty { null } ?: "bin"
        val dir = java.io.File(context.cacheDir, "api-audio").apply { mkdirs() }
        val f = java.io.File.createTempFile("in", ".$ext", dir)
        try {
            f.writeBytes(audio)
            val p = try {
                AudioFileDecoder.decode(context, android.net.Uri.fromFile(f), maxSec = ApiVoice.MAX_AUDIO_SEC)
            } catch (e: Exception) {
                throw HttpError(400, "could not decode the audio file (${e.message ?: e.javaClass.simpleName}); send wav, mp3, m4a, ogg or flac")
            }
            return ApiVoice.Pcm(p.samples, p.sampleRate)
        } finally {
            f.delete()
        }
    }

    private suspend fun <T> kotlinx.coroutines.sync.Mutex.withLockCatching(block: suspend () -> T): Result<T> =
        try {
            lock()
            try { Result.success(block()) } finally { unlock() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private companion object {
        const val SYSTEM_TTS_ID = "system-tts"
        /** Languages SenseVoice takes; others fall back to auto-detect. */
        val ASR_LANGUAGES = setOf("auto", "zh", "en", "yue", "ja", "ko")
    }
}
