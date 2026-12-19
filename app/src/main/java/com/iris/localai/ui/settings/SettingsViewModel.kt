package com.iris.localai.ui.settings

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.ModelFormat
import com.iris.localai.data.TierProfile
import com.iris.localai.engine.BenchResult
import com.iris.localai.engine.EngineFactory
import com.iris.localai.engine.resources.CpuTopology
import com.iris.localai.engine.resources.ResourceBackendKind
import com.iris.localai.engine.resources.ResourceTier
import com.iris.localai.engine.resources.TierProfiles
import com.iris.localai.server.ApiAuth
import com.iris.localai.translate.BergamotNative
import com.iris.localai.translate.TranslatePack
import com.iris.localai.util.VisionQuality
import com.iris.localai.voice.ASR_SAMPLE_RATE
import com.iris.localai.voice.AudioFileDecoder
import com.iris.localai.voice.CloneAudio
import com.iris.localai.voice.ClonedVoice
import com.iris.localai.voice.InstalledTts
import com.iris.localai.voice.Microphone
import com.iris.localai.voice.SystemTts
import com.iris.localai.voice.VoiceKind
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iris.localai.IrisApp
import com.iris.localai.data.AppSettings
import com.iris.localai.server.ApiService
import com.iris.localai.voice.PcmPlayer
import com.iris.localai.voice.VoicePack
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.security.SecureRandom

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as IrisApp).container
    val settings = c.settings.settings
    val voicePacks = c.voiceStore.states
    val apiStatus = ApiService.status
    val engine = c.engine.state
    val performanceCores: Int get() = c.engine.threadPolicy.performanceCores
    // ---- 1.7.8: 资源档配置 ----
    val topology: CpuTopology get() = c.engine.threadPolicy.topology
    /** Profile set of the backend the loaded model really runs on (CPU when nothing is loaded). */
    val activeKind: ResourceBackendKind
        get() = ResourceBackendKind.of(c.engine.readyDetails?.activeBackend)
    fun profile(kind: ResourceBackendKind, tier: ResourceTier) =
        TierProfiles.resolve(c.settings.current.tierProfiles, kind, tier, topology)
    fun defaultProfile(kind: ResourceBackendKind, tier: ResourceTier) =
        TierProfiles.defaults(kind, tier, topology)
    fun validate(p: TierProfile) = TierProfiles.validate(p, topology)
    /**
     * Saves [p] when it is valid (returns the problems otherwise, nothing saved). A profile equal to
     * the default is stored as "no entry", so a later default change still reaches it. Editing the
     * tier in use is picked up by EngineManager (live where possible, else the debounced reload).
     */
    fun saveProfile(kind: ResourceBackendKind, tier: ResourceTier, p: TierProfile): List<String> =
        TierProfiles.store(c.settings, kind, tier, p, topology)
    fun resetProfile(kind: ResourceBackendKind, tier: ResourceTier) = update {
        it.copy(tierProfiles = it.tierProfiles - TierProfiles.key(kind, tier))
    }
    fun resetProfiles(kind: ResourceBackendKind) = update { s ->
        s.copy(tierProfiles = s.tierProfiles.filterKeys { !it.startsWith(kind.name + ".") })
    }

    /** what the last tier change really did (status line under the bar). */
    val tierApply = c.engine.tierApply
    /** last reply by tier segment, for 资源诊断. */
    val telemetryReport = c.engine.telemetryReport
    fun tierPlan(t: ResourceTier, kind: ResourceBackendKind = ResourceBackendKind.CPU) =
        c.engine.threadPolicy.nominal(t, kind)
    fun tierThreads(tier: Int): Int = c.engine.threadPolicy.nominal(ResourceTier.of(tier)).threads
    fun tierBatch(tier: Int): Int = c.engine.threadPolicy.nominal(ResourceTier.of(tier)).batch
    fun setDefaultBackend(format: ModelFormat, backend: String?) = update { s ->
        s.copy(defaultBackends = if (backend == null) s.defaultBackends - format.name else s.defaultBackends + (format.name to backend))
    }

    // ---- NPU runtime (full flavour only) ----
    val npu = EngineFactory.npu(app)
    private var npuJob: Job? = null
    /** 3.1：清空系统提示 KV 落盘缓存。 */
    fun clearKvDiskCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.iris.localai.engine.KvPrefixCache.clear(getApplication()) } }
    }

    fun clearAutoThreads() { com.iris.localai.engine.resources.AutoThreads.clear() }

    fun installNpu() {
        val n = npu ?: return
        if (npuJob?.isActive == true) return
        npuJob = c.scope.launch { n.install() }
    }
    fun cancelNpu() { npuJob?.cancel(); npuJob = null }
    fun deleteNpu() { cancelNpu(); npu?.delete() }

    // ---- 2.2.0: GenieX runtime (full flavour only) ----
    val geniex = EngineFactory.geniex(app)
    private var geniexJob: Job? = null
    fun installGeniex() {
        val g = geniex ?: return
        if (geniexJob?.isActive == true) return
        geniexJob = c.scope.launch { g.install() }
    }
    fun cancelGeniex() { geniexJob?.cancel(); geniexJob = null }
    fun deleteGeniex() { cancelGeniex(); geniex?.delete() }

    // ---- speed test ----
    sealed interface Bench {
        data object Idle : Bench
        data class Running(val done: Int, val total: Int) : Bench
        data class Done(val rows: List<BenchResult>, val backend: String, val extra: com.iris.localai.engine.BenchExtra = com.iris.localai.engine.BenchExtra(), val model: String = "") : Bench
        data class Failed(val message: String) : Bench
    }
    private val _bench = kotlinx.coroutines.flow.MutableStateFlow<Bench>(Bench.Idle)
    val bench: kotlinx.coroutines.flow.StateFlow<Bench> = _bench
    private var benchJob: Job? = null

    fun runBenchmark() {
        if (benchJob?.isActive == true) return
        benchJob = c.scope.launch {
            try {
                val ready = c.engine.ensureLoaded()
                val details = c.engine.readyDetails
                if (!ready || details == null) { _bench.value = Bench.Failed(I18n.s(R.string.settings_99db9d)); return@launch }
                val llamaCpu = details.backend.contains("llama.cpp") && details.backend.startsWith("CPU")
                val counts = if (llamaCpu) {
                    val pc = c.engine.threadPolicy.performanceCores
                    listOf(4, 5, 6, 7, 8).filter { it <= pc.coerceAtLeast(4) }
                } else listOf(0)
                val rows = c.engine.benchmark(counts) { d, t -> _bench.value = Bench.Running(d, t) }
                _bench.value = Bench.Done(rows, details.backend, c.engine.lastBenchExtra, c.engine.readyModel?.displayName.orEmpty())
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) { _bench.value = Bench.Idle; throw t }
                _bench.value = Bench.Failed(t.message ?: t.javaClass.simpleName)
            }
        }
    }
    fun cancelBenchmark() { benchJob?.cancel(); c.engine.cancelBenchmark(); _bench.value = Bench.Idle }
    fun dismissBenchmark() { if (benchJob?.isActive != true) _bench.value = Bench.Idle }
    /** 3.1：测速结果复制成一段文字（方便发群 / 对比竞品）。 */
    fun copyBenchmark() {
        val d = _bench.value as? Bench.Done ?: return
        val text = com.iris.localai.engine.BenchText.format(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, d.model, d.backend, d.rows, d.extra)
        val cm = getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java)
        runCatching { cm?.setPrimaryClip(android.content.ClipData.newPlainText("IRIDIS", text)) }
    }
    fun applyThreads(n: Int) { update { it.copy(threads = n) }; dismissBenchmark() }

    private var previewJob: Job? = null
    @Volatile private var previewPlayer: PcmPlayer? = null

    /** 试听 state for the settings row. */
    sealed interface Preview {
        data object Idle : Preview
        data object Loading : Preview
        data object Playing : Preview
        data class Failed(val message: String) : Preview
    }
    private val _preview = kotlinx.coroutines.flow.MutableStateFlow<Preview>(Preview.Idle)
    val preview: kotlinx.coroutines.flow.StateFlow<Preview> = _preview

    fun update(block: (AppSettings) -> AppSettings) = c.settings.update(block)
    fun resetGeneration() = c.settings.resetGeneration()
    fun resetLoadOptions() = c.settings.resetLoadOptions()
    fun resetLoadTuning() = c.settings.resetLoadTuning()
    fun resetContext() = c.settings.resetContext()
    fun reloadModel() = c.scope.launch { c.engine.reload() }

    /** 「默认模型」: installed models for the picker; "" = 上次使用的模型. */
    val installedModels = c.models.models
    fun refreshModels() = viewModelScope.launch { c.models.refresh() }
    fun setDefaultModel(fileName: String) { update { it.copy(defaultModelFile = fileName) } }
    /** 「识图清晰度」 (px; takes effect with the next picture, no reload). */
    fun setVisionSide(side: Int) { update { it.copy(visionSide = VisionQuality.of(side).side) } }

    // ---- voice packs ----
    fun packBytes(pack: VoicePack) = c.voiceStore.totalBytes(pack)

    fun download(pack: VoicePack) = c.voiceStore.start(c.scope, pack, c.settings.current.downloadSource) // 3.3.4：Job 交给 VoiceModelStore 单例，与模型页共用。

    fun cancelDownload(pack: VoicePack) = c.voiceStore.cancel(pack)

    // ---- 2.4.5: imported sherpa-onnx TTS models ----
    val customTts get() = c.customTts.models
    val customImport get() = c.customTts.importState
    private var customJob: Job? = null
    fun refreshCustomTts() { c.scope.launch(kotlinx.coroutines.Dispatchers.IO) { c.customTts.refresh() } }
    private fun startImport(block: suspend () -> Unit) {
        if (customJob?.isActive == true) return
        customJob = c.scope.launch { block() }
    }
    fun importTtsFolder(uri: android.net.Uri) = startImport { c.customTts.importTree(uri) }
    fun importTtsArchive(uri: android.net.Uri) = startImport { c.customTts.importArchive(uri) }
    fun importTtsUrl(url: String) = startImport { c.customTts.importUrl(url) }
    fun cancelTtsImport() { customJob?.cancel(); c.customTts.clearImportMessage() }
    fun clearTtsImportMessage() = c.customTts.clearImportMessage()
    // picking a local voice (pack / imported / cloned) is exclusive and switches 朗读引擎 to 本机 —
    // with 系统 TTS selected the synthesizer ignored the pick, so read-aloud kept the system voice.
    fun useCustomTts(m: InstalledTts) = update { VoiceChoice.pickCustom(it, m.packId) }
    fun activeCustomTts(): InstalledTts? = c.customTts.find(c.settings.current.ttsPack)
    fun deleteCustomTts(m: InstalledTts) = viewModelScope.launch {
        if (c.settings.current.ttsPack == m.packId) c.synthesizer.release()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.customTts.delete(m.id) }
    }

    fun usePack(pack: VoicePack) = update {
        // a built-in voice also clears the cloned voice (it won over every pack, so the pick did nothing).
        if (pack.kind == VoiceKind.ASR) it.copy(asrPack = pack.id) else VoiceChoice.pickPack(it, pack.id)
    }
    fun activePack(kind: VoiceKind): VoicePack? =
        c.voiceStore.active(kind, if (kind == VoiceKind.ASR) c.settings.current.asrPack else c.settings.current.ttsPack)

    // ---- 2.3.0 ③ offline translation packs ----
    val translatePacks get() = c.translator.packs.states
    fun downloadTranslate(pack: TranslatePack) = c.translator.packs.start(c.scope, pack, c.settings.current.downloadSource) // 3.3.4：Job 交给 TranslatePackStore 单例，与模型页共用。
    fun cancelTranslate(pack: TranslatePack) = c.translator.packs.cancel(pack)
    fun deleteTranslate(pack: TranslatePack) { c.translator.release(); c.translator.packs.delete(pack) }
    val offlineEngineAvailable: Boolean get() = BergamotNative.available

    fun deletePack(pack: VoicePack) = viewModelScope.launch {
        if (pack.kind == VoiceKind.ASR) c.recognizer.release() else c.synthesizer.release()
        c.voiceStore.delete(pack)
    }

    /**
     * Plays a sample sentence with the current voice and speed; tapping again stops it.
     * Before 1.5.0 this crashed the app when the voice pack was incomplete (the exception escaped
     * viewModelScope), gave no feedback while the model loaded, kept synthesising after a stop,
     * and cut off the end of the sentence by releasing the player while audio was still queued.
     */
    fun previewVoice(clone: ClonedVoice? = null) {
        if (previewJob?.isActive == true) {
            val same = previewTarget.value == (clone?.id ?: "")
            stopPreview()
            if (same) return
        }
        previewTarget.value = clone?.id ?: ""
        if (clone == null && !c.synthesizer.isAvailable) { _preview.value = Preview.Failed(if (c.synthesizer.systemSelected()) I18n.s(R.string.settings_7a658c) else I18n.s(R.string.settings_87feec)); return }
        // Stops a running voice conversation or read-aloud instead of talking over it.
        c.synthesizer.claim(this) { stopPreview() }
        c.synthesizer.globalOnly = true
        previewJob = viewModelScope.launch {
            var player: PcmPlayer? = null
            try {
                _preview.value = Preview.Loading
                c.synthesizer.prepare(clone)
                val out = PcmPlayer(c.synthesizer.sampleRate).also { previewPlayer = it }
                player = out
                val s = c.settings.current
                val text = if (c.synthesizer.usingSystem || clone != null || c.synthesizer.speakingCustom || c.synthesizer.activePack()?.singleSpeaker != false || s.ttsSpeakerId >= 3)
                    I18n.s(R.string.settings_48574b) else "Hi, I'm IRIDIS, an assistant that runs entirely on your phone."
                val job = kotlin.coroutines.coroutineContext[Job]
                c.synthesizer.speak(text, s.ttsSpeakerId, s.ttsSpeed) { chunk ->
                    if (_preview.value != Preview.Playing) _preview.value = Preview.Playing
                    job?.isActive == true && out.write(chunk)
                }
                out.drain()
                _preview.value = Preview.Idle
            } catch (e: kotlinx.coroutines.CancellationException) {
                _preview.value = Preview.Idle
                throw e
            } catch (t: Throwable) {
                _preview.value = Preview.Failed(I18n.s(R.string.settings_4f2890, t.message ?: t.javaClass.simpleName))
            } finally {
                player?.release()
                if (previewPlayer === player) previewPlayer = null
                // 3.3.4：被新一次试听顶替时（previewJob 已是新 Job）不释放，免得把新试听的 globalOnly / 占用清掉；停止后为 null 照常释放。
                val self = kotlin.coroutines.coroutineContext[Job]
                if (previewJob == null || previewJob === self) {
                    c.synthesizer.globalOnly = false
                    c.synthesizer.unclaim(this@SettingsViewModel)
                }
            }
        }
    }

    // ---- cloned voices (spoken through ZONOS3) ----
    val cloneVoices = c.cloneVoices.voices

    sealed interface CloneDraft {
        data object Idle : CloneDraft
        data class Recording(val seconds: Float, val level: Float) : CloneDraft
        data class Processing(val message: String) : CloneDraft
        /** A usable clip; [text] is the ASR transcript (may be empty when no ASR model is installed). */
        data class Ready(val samples: FloatArray, val sampleRate: Int, val text: String, val seconds: Float, val note: String?) : CloneDraft
        data class Failed(val message: String) : CloneDraft
    }
    private val _draft = kotlinx.coroutines.flow.MutableStateFlow<CloneDraft>(CloneDraft.Idle)
    val cloneDraft: kotlinx.coroutines.flow.StateFlow<CloneDraft> = _draft
    private var recordJob: Job? = null
    @Volatile private var stopRecordingRequested = false
    private var draftPlayJob: Job? = null

    /** Records up to 15 s from the plain MIC source (no echo cancel / noise suppression, which smear the timbre). */
    fun startCloneRecording() {
        if (recordJob?.isActive == true) return
        stopDraftPlayback()
        stopRecordingRequested = false
        recordJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val rate = CloneAudio.RECORD_RATE
            val max = (CloneAudio.MAX_SEC * rate).toInt()
            val buf = FloatArray(max)
            var n = 0
            _draft.value = CloneDraft.Recording(0f, 0f)
            try {
                kotlinx.coroutines.withTimeoutOrNull(((CloneAudio.MAX_SEC + 1) * 1000).toLong()) {
                    Microphone.frames(rate, android.media.MediaRecorder.AudioSource.MIC, effects = false)
                        .collect { f ->
                            val k = minOf(f.size, max - n)
                            System.arraycopy(f, 0, buf, n, k)
                            n += k
                            _draft.value = CloneDraft.Recording(n.toFloat() / rate, Microphone.rms(f))
                            if (n >= max || stopRecordingRequested) throw StopRecording()
                        }
                }
            } catch (_: StopRecording) {
            } catch (e: kotlinx.coroutines.CancellationException) {
                _draft.value = CloneDraft.Idle
                throw e
            } catch (t: Throwable) {
                _draft.value = CloneDraft.Failed(I18n.s(R.string.settings_fd2ddd, t.message ?: t.javaClass.simpleName))
                return@launch
            }
            processClip(buf.copyOf(n), rate)
        }
    }
    private class StopRecording : RuntimeException() { override fun fillInStackTrace(): Throwable = this }

    fun stopCloneRecording() { stopRecordingRequested = true }

    fun importCloneAudio(uri: android.net.Uri) {
        if (recordJob?.isActive == true) return
        stopDraftPlayback()
        recordJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _draft.value = CloneDraft.Processing(I18n.s(R.string.settings_c34bda))
            val pcm = try {
                AudioFileDecoder.decode(getApplication(), uri, maxSec = 40f)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) {
                _draft.value = CloneDraft.Failed(I18n.s(R.string.settings_da7116, t.message ?: t.javaClass.simpleName))
                return@launch
            }
            // Keep a 24 kHz reference: enough for the voice, higher rates only cost memory.
            val rate = minOf(pcm.sampleRate, CloneAudio.RECORD_RATE)
            processClip(CloneAudio.resample(pcm.samples, pcm.sampleRate, rate), rate)
        }
    }

    private suspend fun processClip(raw: FloatArray, rate: Int) {
        val clip = CloneAudio.prepare(raw, rate)
        CloneAudio.problem(clip, rate)?.let { _draft.value = CloneDraft.Failed(it); return }
        val secs = CloneAudio.seconds(clip, rate)
        val longNote = if (raw.size.toFloat() / rate > CloneAudio.MAX_SEC + 0.5f) I18n.s(R.string.settings_5407cc) else null
        var text = ""
        var note = longNote
        if (c.recognizer.isAvailable) {
            _draft.value = CloneDraft.Processing(I18n.s(R.string.settings_a99852))
            text = try {
                c.recognizer.prepare(c.settings.current.asrLanguage)
                c.recognizer.transcribe(CloneAudio.resample(clip, rate, ASR_SAMPLE_RATE))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) {
                note = I18n.s(R.string.settings_fd468e); ""
            }
        } else {
            note = I18n.s(R.string.settings_add960)
        }
        if (secs < 5f) note = listOfNotNull(note, I18n.s(R.string.settings_c6d587)).joinToString(I18n.s(R.string.settings_c4530d))
        _draft.value = CloneDraft.Ready(clip, rate, text, secs, note)
    }

    fun playDraft() {
        val d = _draft.value as? CloneDraft.Ready ?: return
        if (draftPlayJob?.isActive == true) { stopDraftPlayback(); return }
        draftPlayJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val p = PcmPlayer(d.sampleRate)
            try { p.write(d.samples); p.drain() } finally { p.release() }
        }
    }
    private fun stopDraftPlayback() { draftPlayJob?.cancel(); draftPlayJob = null }

    /** Saves the draft as a voice and selects it for voice chat and read-aloud. */
    fun saveClone(name: String, text: String) {
        val d = _draft.value as? CloneDraft.Ready ?: return
        if (text.isBlank()) return
        stopDraftPlayback()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val v = c.cloneVoices.save(name, text, d.samples, d.sampleRate)
            useCloneVoice(v.id)
            _draft.value = CloneDraft.Idle
        }
    }

    fun discardCloneDraft() {
        stopRecordingRequested = true
        recordJob?.cancel()
        stopDraftPlayback()
        _draft.value = CloneDraft.Idle
    }

    /** 点克隆音色——由 ZONOS3 模仿（VoiceChoice.pickCloneVoice）；没装 ZONOS3 时不改设置。 */
    fun useCloneVoice(id: String) = update { s ->
        VoiceChoice.pickCloneVoice(s, id, voicePacks.value[VoicePack.TTS_ZONOS3] == com.iris.localai.voice.PackState.Installed)
    }
    fun deleteClone(id: String) {
        if (settings.value.zonosClone == id) update { it.copy(zonosClone = "") }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { c.cloneVoices.delete(id) }
    }

    /** Which voice the 试听 button is playing ("" = the selected voice). */
    val previewTarget = kotlinx.coroutines.flow.MutableStateFlow("")

    /** an Android TTS engine is installed (朗读引擎「系统 TTS」). */
    fun systemTtsAvailable(): Boolean = c.synthesizer.system?.hasEngine() == true
    fun openSystemTtsSettings() {
        val ctx = getApplication<Application>()
        runCatching { ctx.startActivity(SystemTts.settingsIntent()) }
            .onFailure { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    // ---- 3.7.5（GitHub #39）：语音模型卸载（识别 / 朗读分开）----
    private val _asrLoaded = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val _ttsLoaded = kotlinx.coroutines.flow.MutableStateFlow(false)
    val asrLoaded: kotlinx.coroutines.flow.StateFlow<Boolean> = _asrLoaded
    val ttsLoaded: kotlinx.coroutines.flow.StateFlow<Boolean> = _ttsLoaded

    fun refreshVoiceLoaded() {
        _asrLoaded.value = c.recognizer.isLoaded
        _ttsLoaded.value = c.synthesizer.isLoaded
    }

    /** 释放识别模型占的内存，文件不删；下次说话时自动重新加载。 */
    fun unloadAsr() {
        viewModelScope.launch { runCatching { c.recognizer.release() }; refreshVoiceLoaded() }
    }

    /** 释放朗读模型占的内存，文件不删；下次朗读时自动重新加载。 */
    fun unloadTts() {
        stopPreview()
        viewModelScope.launch { runCatching { c.synthesizer.release() }; refreshVoiceLoaded() }
    }

    fun stopPreview() {
        previewPlayer?.stop()
        previewJob?.cancel()
        previewJob = null
        _preview.value = Preview.Idle
    }

    override fun onCleared() {
        stopPreview()
        discardCloneDraft()
        super.onCleared()
    }

    // ---- API ----
    fun setApiEnabled(on: Boolean) {
        update { it.copy(apiEnabled = on) }
        if (on) ApiService.start(getApplication()) else ApiService.stop(getApplication())
    }

    fun setLan(on: Boolean) {
        update { s -> s.copy(apiAllowLan = on, apiKey = if (on && s.apiKey.isBlank()) newKey() else s.apiKey) }
        restartApiIfRunning()
    }

    fun setPort(port: Int) {
        update { it.copy(apiPort = port) }
        restartApiIfRunning()
    }

    fun regenerateKey() {
        update { it.copy(apiKey = newKey()) }
    }

    /** user-typed key (saved as typed, header-safe chars only). Blank on the LAN keeps the old key. */
    fun setApiKey(raw: String) {
        val k = ApiAuth.sanitizeKey(raw)
        update { if (k.isEmpty() && it.apiAllowLan) it else it.copy(apiKey = k) }
    }

    fun clearKey() {
        // A key is mandatory on the LAN.
        update { if (it.apiAllowLan) it else it.copy(apiKey = "") }
    }

    private fun restartApiIfRunning() {
        if (settings.value.apiEnabled) ApiService.restart(getApplication())
    }

    private fun newKey(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return "sk-iris-" + bytes.joinToString("") { "%02x".format(it) }
    }
}
