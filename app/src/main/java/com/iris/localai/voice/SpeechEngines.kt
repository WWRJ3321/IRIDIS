package com.iris.localai.voice

import com.iris.localai.util.diagnostics.CrashReporter
import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsZipVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineZipformerCtcModelConfig
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.iris.localai.data.SettingsRepository
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

const val ASR_SAMPLE_RATE = 16_000
/** Silero VAD window at 16 kHz. Recording happens in multiples of this. */
const val VAD_WINDOW = 512

/** sherpa-onnx aborts the whole process on a missing file, so check every path first. */
internal fun requireFiles(vararg paths: String) {
    val missing = paths.filter { it.isNotEmpty() && !File(it).exists() }
    check(missing.isEmpty()) {
        "语音模型文件不完整（缺少 ${missing.joinToString { File(it).name }}），请到 设置 › 语音 删除后重新下载"
    }
    // 2.7.3：公共目录里的模型（重装后属主变了等）读不了时，onnxruntime 在原生构造里抛 EACCES，
    // C++ 未捕获直接 SIGABRT 闪退。原生构造之前先在 Kotlin 层试读，读不了就走普通错误提示。
    val unreadable = VoiceFileCheck.unreadable(paths.toList(), VoiceFileCheck::canReadReal)
    check(unreadable.isEmpty()) { VoiceFileCheck.message(unreadable) }
}

/** 2.7.3：sherpa 对象构造前检查模型文件可读（纯函数部分单测覆盖）。 */
internal object VoiceFileCheck {
    /** [paths] 中读不了的（空串跳过）；[canRead] 注入便于测试。 */
    fun unreadable(paths: List<String>, canRead: (String) -> Boolean): List<String> =
        paths.filter { it.isNotEmpty() && !canRead(it) }

    fun message(unreadable: List<String>): String =
        "语音模型文件无权限读取（${unreadable.joinToString { File(it).name }}），请在设置里重新导入或授予文件访问权限"

    /** 文件：canRead 且能 RandomAccessFile 打开读 1 字节；目录：canRead 且能列出。 */
    fun canReadReal(path: String): Boolean = runCatching {
        val f = File(path)
        if (f.isDirectory) f.canRead() && f.list() != null
        else f.canRead() && java.io.RandomAccessFile(f, "r").use { it.read(); true }
    }.getOrDefault(false)
}

/**
 * On-device speech recognition: Silero VAD (bundled, 640 KB) + SenseVoice-Small int8.
 * Recognition only ever runs on speech segments the VAD found, never on silence.
 */
class SpeechRecognizer(private val context: Context, private val store: VoiceModelStore, private val settings: SettingsRepository) {

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "iris-asr") }.asCoroutineDispatcher()
    private var recognizer: OfflineRecognizer? = null
    private var language = ""
    private var loadedPack: VoicePack? = null

    val isAvailable: Boolean get() = activePack() != null
    fun activePack(): VoicePack? = store.active(VoiceKind.ASR, settings.current.asrPack)

    /**
     * 2.7.0：引擎能否给出边说边出的部分结果。都是离线模型，没有原生流式；解码快的
     * （SenseVoice / Paraformer / Zipformer CTC）用 VAD 分句 + 反复解码当前句来实时出字；
     * Qwen3-ASR 是大模型、一次解码太慢，保持松手后整段识别。
     */
    fun supportsPartial(): Boolean = AsrPartial.supports(activePack())

    /** Creates a fresh VAD (cheap; one per listening session). */
    fun newVad(minSilenceSec: Float = 0.6f): Vad {
        CrashReporter.breadcrumb("加载语音检测 VAD")
        return createVad(minSilenceSec).also { CrashReporter.breadcrumb(null) }
    }

    private fun createVad(minSilenceSec: Float): Vad = Vad(
        assetManager = context.assets,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = "vad/silero_vad.onnx",
                threshold = 0.5f,
                minSilenceDuration = minSilenceSec,
                minSpeechDuration = 0.25f,
                windowSize = VAD_WINDOW,
                maxSpeechDuration = 20f,
            ),
            sampleRate = ASR_SAMPLE_RATE,
            numThreads = 1,
        ),
    )

    /** [only] = load this installed pack instead of the one set in 设置 › 语音 (local API, 3.1.5). */
    suspend fun prepare(lang: String, only: VoicePack? = null) = withContext(worker) {
        val wanted = if (lang == "auto") "" else lang
        val pack = only?.takeIf { it.kind == VoiceKind.ASR && store.isInstalled(it) } ?: activePack() ?: return@withContext
        if (recognizer != null && language == wanted && loadedPack == pack) return@withContext
        recognizer?.release()
        recognizer = null
        val dir = store.dir(pack)
        fun p(name: String) = File(dir, name).absolutePath
        val model = when (pack) {
            VoicePack.ASR_PARAFORMER -> OfflineModelConfig(
                paraformer = OfflineParaformerModelConfig(model = p("model.int8.onnx")),
                tokens = p("tokens.txt"), numThreads = 4, provider = "cpu",
            )
            VoicePack.ASR_QWEN3 -> OfflineModelConfig(
                qwen3Asr = OfflineQwen3AsrModelConfig(
                    convFrontend = p("conv_frontend.onnx"),
                    encoder = p("encoder.int8.onnx"),
                    decoder = p("decoder.int8.onnx"),
                    tokenizer = p("tokenizer"),
                    maxNewTokens = 256,
                ),
                numThreads = 4, provider = "cpu",
            )
            VoicePack.ASR_ZIPFORMER_CTC -> OfflineModelConfig(
                zipformerCtc = OfflineZipformerCtcModelConfig(model = p("model.int8.onnx")),
                tokens = p("tokens.txt"), numThreads = 4, provider = "cpu",
            )
            else -> OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = p("model.int8.onnx"),
                    language = wanted,
                    useInverseTextNormalization = true, // punctuation + numbers as digits
                ),
                tokens = p("tokens.txt"), numThreads = 4, provider = "cpu",
            )
        }
        when (pack) {
            VoicePack.ASR_QWEN3 -> requireFiles(p("conv_frontend.onnx"), p("encoder.int8.onnx"), p("decoder.int8.onnx"), p("tokenizer/vocab.json"))
            else -> requireFiles(p("model.int8.onnx"), p("tokens.txt"))
        }
        if (pack == VoicePack.ASR_QWEN3) {
            val mi = android.app.ActivityManager.MemoryInfo()
            context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(mi)
            check(mi.availMem == 0L || mi.availMem > 1_400L * 1024 * 1024) {
                "可用内存不足（剩 ${mi.availMem / 1024 / 1024} MB），Qwen3-ASR 需要约 1.2 GB。请换用 SenseVoice，或先卸载对话模型"
            }
        }
        // The breadcrumb only has to survive a *native* crash (process gone); a Java exception
        // must clear it, or the next launch would wrongly skip the speech warm-up.
        try {
            CrashReporter.breadcrumb("加载语音识别 ${pack.id}")
            val r = OfflineRecognizer(
                config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = ASR_SAMPLE_RATE, featureDim = 80),
                    modelConfig = model,
                ),
            )
            recognizer = r
            language = wanted
            loadedPack = pack
            CrashReporter.breadcrumb("预热语音识别 ${pack.id}")
            // The first decode pays ONNX Runtime's lazy allocation / kernel selection; do it now.
            runCatching {
                val st = r.createStream()
                try {
                    st.acceptWaveform(FloatArray(ASR_SAMPLE_RATE / 2), ASR_SAMPLE_RATE)
                    r.decode(st)
                } finally {
                    st.release()
                }
            }
        } finally {
            CrashReporter.breadcrumb(null)
        }
    }

    /** Transcribes one utterance (16 kHz mono float PCM). */
    suspend fun transcribe(samples: FloatArray): String = withContext(worker) {
        val r = recognizer ?: return@withContext ""
        if (samples.isEmpty()) return@withContext ""
        val stream = r.createStream()
        try {
            stream.acceptWaveform(samples, ASR_SAMPLE_RATE)
            CrashReporter.breadcrumb("语音识别 ${loadedPack?.id} ${samples.size / 16} ms")
            r.decode(stream)
            cleanup(r.getResult(stream).text)
        } finally {
            CrashReporter.breadcrumb(null)
            stream.release()
        }
    }

    /**
     * 3.1.5 (local API): a whole recording (16 kHz mono) → text. The VAD cuts it into speech segments
     * (≤ 20 s each, as in dictation), each is recognised, and the pieces are joined.
     */
    suspend fun transcribeLong(samples: FloatArray, join: (List<String>) -> String): String {
        if (samples.size < ASR_SAMPLE_RATE / 4) return ""
        val segments = withContext(kotlinx.coroutines.Dispatchers.Default) {
            val vad = newVad(minSilenceSec = 0.4f)
            val found = ArrayList<FloatArray>()
            try {
                val window = FloatArray(VAD_WINDOW)
                var i = 0
                while (i + VAD_WINDOW <= samples.size) {
                    samples.copyInto(window, 0, i, i + VAD_WINDOW)
                    vad.acceptWaveform(window)
                    i += VAD_WINDOW
                    while (!vad.empty()) { found.add(vad.front().samples); vad.pop() }
                }
                vad.flush()
                while (!vad.empty()) { found.add(vad.front().samples); vad.pop() }
            } finally {
                vad.release()
            }
            found
        }
        return join(segments.map { transcribe(it) })
    }

    suspend fun release() = withContext(worker) {
        recognizer?.release()
        recognizer = null
        loadedPack = null
    }

    private fun cleanup(text: String): String = SpeechTags.strip(text)
}

/** SenseVoice-style `<|zh|><|NEUTRAL|>` tags that occasionally leak into results. */
internal object SpeechTags {
    private val TAG = Regex("<\\|[^|]*\\|>")
    fun strip(text: String): String = TAG.replace(text, "").trim()
}

/** On-device TTS: Kokoro v1.1 (int8 or fp32, 103 voices) or MeloTTS zh/en (VITS). */
class SpeechSynthesizer(
    private val store: VoiceModelStore,
    private val settings: SettingsRepository,
    private val clones: CloneVoiceStore,
    context: Context? = null,
    /** imported models (null in host tests). */
    private val customs: CustomTtsStore? = null,
) {
    /** 朗读引擎「系统 TTS」 (null in host tests). */
    val system: SystemTts? = context?.let { SystemTts(it.applicationContext) }
    /** True while prepare() chose the system engine (cleared when a cloned voice is previewed). */
    @Volatile var usingSystem = false
        private set
    /** the card chat on screen speaks with its bound voice; null = the global setting. */
    @Volatile var override: VoiceOverride? = null
    /** true while the settings 试听 plays — it always uses the global voice, never a card chat's override. */
    @Volatile var globalOnly: Boolean = false
    private val activeOverride: VoiceOverride? get() = VoiceBinding.applicable(override, globalOnly)
    private fun sel(): VoiceSel = settings.current.let { s -> VoiceBinding.effective(VoiceSel(s.ttsPack, s.ttsSpeakerId, s.cloneVoiceId), activeOverride) }
    /** Speaker to use: the card's when it binds one, else [global]. */
    fun speaker(global: Int): Int = activeOverride?.speaker ?: global
    fun systemSelected(): Boolean = activeOverride == null && settings.current.ttsEngine == TTS_ENGINE_SYSTEM && system != null

    // Synthesis competes with the LLM for CPU while the reply is still being written; run it
    // (and the ONNX threads it spawns, which inherit this) at audio priority so speech keeps up.
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO) }
            r.run()
        }, "iris-tts")
    }.asCoroutineDispatcher()
    private var tts: OfflineTts? = null
    private var loadedPack: VoicePack? = null
    /** 3.2.0: ZONOS3 (llama.cpp, [ZonosNative]) handle while [VoicePack.TTS_ZONOS3] is loaded, else 0. */
    @Volatile private var zonos = 0L
    private var zonosRate = 44_100
    /** 试听时临时模仿的克隆音色（只在这次 prepare 有效）。 */
    @Volatile private var zonosRef: ClonedVoice? = null
    private var zonosVoices: List<String> = emptyList()

    /** Frees ZONOS3 (TTS worker). */
    private fun releaseZonos() {
        if (zonos != 0L) { ZonosNative.free(zonos); zonos = 0L; zonosVoices = emptyList() }
        if (loadedPack == VoicePack.TTS_ZONOS3) loadedPack = null
    }

    /** Reference voice + transcript in use while ZipVoice is loaded. */
    private var clone: ClonedVoice? = null
    private var cloneAudio: FloatArray? = null

    val isAvailable: Boolean get() = (systemSelected() && system?.hasEngine() == true) || activeClone() != null || activeCustom() != null || activePack() != null
    /** the chosen imported model, if it is still on disk. */
    fun activeCustom(): InstalledTts? = customs?.find(sel().pack)
    /** Imported model loaded right now (its id), and its voice count. */
    @Volatile private var loadedCustom: String? = null
    private var customSpeakers = 1
    val speakingCustom: Boolean get() = loadedCustom != null
    fun activePack(): VoicePack? = store.active(VoiceKind.TTS, sel().pack)
    /** The selected cloned voice, if it and the ZipVoice model are both present. */
    fun activeClone(): ClonedVoice? = sel().clone.takeIf { it.isNotEmpty() }
        ?.let { clones.get(it) }?.takeIf { store.states.value[VoicePack.CLONE_ZIPVOICE] == PackState.Installed }
    val sampleRate: Int get() = if (zonos != 0L) zonosRate else tts?.sampleRate() ?: 24_000
    /** What is loaded right now: a cloned voice or a fixed-voice pack. */
    val speakingWithClone: Boolean get() = loadedPack == VoicePack.CLONE_ZIPVOICE

    /**
     * Only one feature speaks at a time. The voice session, read-aloud and the settings 试听 used
     * to run side by side: two players talked over each other and their sentences interleaved on
     * the single TTS thread (a 试听 queued behind a long reply, or vice versa). Each user claims the
     * synthesizer with a stop callback; the previous owner is stopped first.
     */
    private val ownerLock = Any()
    private var owner: Any? = null
    private var ownerStop: (() -> Unit)? = null

    fun claim(token: Any, stop: () -> Unit) {
        val previous = synchronized(ownerLock) {
            val prev = if (owner != null && owner !== token) ownerStop else null
            owner = token
            ownerStop = stop
            prev
        }
        previous?.let { runCatching { it() } }
    }

    /** Gives up ownership if [token] still holds it (no-op otherwise). */
    fun unclaim(token: Any) = synchronized(ownerLock) {
        if (owner === token) { owner = null; ownerStop = null }
    }

    /**
     * Loads the voice to speak with: [override] (a cloned voice being previewed in settings), else
     * the selected cloned voice, else the selected fixed-voice pack.
     */
    suspend fun prepare(override: ClonedVoice? = null) = withContext(worker) {
        usingSystem = false
        if (override == null && systemSelected()) {
            if (system?.prepare() != true) throw IllegalStateException("没有可用的系统 TTS 引擎，请在系统设置中安装或启用")
            // Free the built-in voice model while the system engine speaks.
            tts?.release(); tts = null; loadedPack = null; loadedCustom = null; clone = null; cloneAudio = null
            releaseZonos()
            usingSystem = true
            return@withContext
        }
        system?.release() // no-op unless the system engine was in use
        // 3.2.1：试听克隆音色时，没装 ZipVoice（或正在用 ZONOS3）就让 ZONOS3 模仿它。
        zonosRef = null
        if (override != null && store.isInstalled(VoicePack.TTS_ZONOS3) &&
            (!store.isInstalled(VoicePack.CLONE_ZIPVOICE) || (activeClone() == null && activePack() == VoicePack.TTS_ZONOS3))) {
            loadedCustom = null; prepareZonos(); zonosRef = override; return@withContext
        }
        val wantClone = override ?: activeClone()
        if (wantClone != null) { loadedCustom = null; releaseZonos(); prepareClone(wantClone); return@withContext }
        activeCustom()?.let { releaseZonos(); prepareCustom(it); return@withContext }
        val pack = activePack() ?: return@withContext
        if (pack == VoicePack.TTS_ZONOS3) { prepareZonos(); return@withContext }
        releaseZonos()
        if (tts != null && loadedPack == pack && loadedCustom == null) return@withContext
        tts?.release()
        tts = null
        loadedPack = null
        loadedCustom = null
        val d = store.dir(pack)
        fun p(name: String) = File(d, name).absolutePath
        when (pack) {
            VoicePack.TTS_MELO -> requireFiles(p("model.onnx"), p("lexicon.txt"), p("tokens.txt"), p("date.fst"), p("number.fst"))
            VoicePack.TTS_PIPER_XIAOYA -> requireFiles(p("zh_CN-xiao_ya-medium.onnx"), p("lexicon.txt"), p("tokens.txt"), p("date.fst"), p("number.fst"), p("phone.fst"))
            VoicePack.TTS_MATCHA_BAKER -> requireFiles(p("model-steps-3.onnx"), p("vocos-22khz-univ.onnx"), p("lexicon.txt"), p("tokens.txt"), p("date.fst"), p("number.fst"), p("phone.fst"))
            else -> requireFiles(
                p(if (pack == VoicePack.TTS_KOKORO_HQ) "model.onnx" else "model.int8.onnx"), p("voices.bin"), p("tokens.txt"),
                p("espeak-ng-data"), p("lexicon-us-en.txt"), p("lexicon-zh.txt"), p("date-zh.fst"), p("phone-zh.fst"), p("number-zh.fst"),
            )
        }
        try {
        CrashReporter.breadcrumb("加载语音合成 ${pack.id}")
        val zhFsts = listOf("date.fst", "number.fst", "phone.fst").joinToString(",") { p(it) }
        tts = when (pack) {
            VoicePack.TTS_MELO -> OfflineTts(
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = p("model.onnx"),
                        lexicon = p("lexicon.txt"),
                        tokens = p("tokens.txt"),
                        dictDir = "", // unused since sherpa-onnx 1.12; passing it trips the jieba path
                    ),
                    numThreads = 4,
                    provider = "cpu",
                ),
                ruleFsts = listOf("date.fst", "number.fst").joinToString(",") { p(it) }, // as in sherpa-onnx's own melo example
                maxNumSentences = 1,
            ),
            )
            // Piper zh_CN (sherpa-onnx conversion: lexicon + tokens, no espeak). fp32 on purpose: on the
            // aarch64 host test the int8 export was 2× slower (RTF 0.17 vs 0.08).
            VoicePack.TTS_PIPER_XIAOYA -> OfflineTts(
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = p("zh_CN-xiao_ya-medium.onnx"), lexicon = p("lexicon.txt"), tokens = p("tokens.txt"),
                        ),
                        numThreads = 4, provider = "cpu",
                    ),
                    ruleFsts = zhFsts, maxNumSentences = 1,
                ),
            )
            VoicePack.TTS_MATCHA_BAKER -> OfflineTts(
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        matcha = OfflineTtsMatchaModelConfig(
                            acousticModel = p("model-steps-3.onnx"), vocoder = p("vocos-22khz-univ.onnx"),
                            lexicon = p("lexicon.txt"), tokens = p("tokens.txt"),
                        ),
                        numThreads = 4, provider = "cpu",
                    ),
                    ruleFsts = zhFsts, maxNumSentences = 1,
                ),
            )
            else -> OfflineTts(
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = p(if (pack == VoicePack.TTS_KOKORO_HQ) "model.onnx" else "model.int8.onnx"),
                        voices = p("voices.bin"),
                        tokens = p("tokens.txt"),
                        dataDir = p("espeak-ng-data"),
                        lexicon = "${p("lexicon-us-en.txt")},${p("lexicon-zh.txt")}",
                    ),
                    numThreads = 4,
                    provider = "cpu",
                ),
                ruleFsts = listOf("date-zh.fst", "phone-zh.fst", "number-zh.fst").joinToString(",") { p(it) },
                maxNumSentences = 1,
            ),
            )
        }
        loadedPack = pack
        clone = null
        cloneAudio = null
        CrashReporter.breadcrumb("预热语音合成 ${pack.id}")
        runCatching { tts!!.generateWithCallback("你好", 0, 1f, TtsChunkCallback { false }) } // warm-up, discarded
        } finally {
            CrashReporter.breadcrumb(null)
        }
    }

    /** 3.2.0: loads ZONOS3 (backbone + mmproj) through llama.cpp. Runs on the TTS worker. */
    private fun prepareZonos() {
        if (zonos != 0L && loadedPack == VoicePack.TTS_ZONOS3) return
        tts?.release(); tts = null; loadedCustom = null; clone = null; cloneAudio = null
        releaseZonos()
        ZonosNative.unavailableReason?.let { throw IllegalStateException(it) }
        val d = store.dir(VoicePack.TTS_ZONOS3)
        val lm = File(d, ZONOS_LM).absolutePath
        val mm = File(d, ZONOS_MMPROJ).absolutePath
        requireFiles(lm, mm)
        try {
            CrashReporter.breadcrumb("加载语音合成 ${VoicePack.TTS_ZONOS3.id}")
            val h = ZonosNative.load(lm, mm, 4)
            check(h != 0L) { "ZONOS3 加载失败" }
            zonos = h
            zonosRate = ZonosNative.sampleRate(h).takeIf { it > 0 } ?: 44_100
            zonosVoices = ZonosNative.voices(h)
            loadedPack = VoicePack.TTS_ZONOS3
        } finally {
            CrashReporter.breadcrumb(null)
        }
    }

    /** loads an imported sherpa-onnx model (Kokoro / Matcha / VITS) from its detected files. Runs on the TTS worker. */
    private fun prepareCustom(m: InstalledTts) {
        if (tts != null && loadedCustom == m.id) return
        tts?.release()
        tts = null
        loadedPack = null
        loadedCustom = null
        clone = null
        cloneAudio = null
        val sp = m.model.spec
        fun p(name: String) = if (name.isEmpty()) "" else File(m.dir, name).absolutePath
        requireFiles(*(listOf(sp.model, sp.tokens, sp.vocoder, sp.voices, sp.dataDir).filter { it.isNotEmpty() } + sp.lexicons).map { p(it) }.toTypedArray())
        val lexicon = sp.lexicons.joinToString(",") { p(it) }
        val fsts = sp.ruleFsts.joinToString(",") { p(it) }
        try {
            CrashReporter.breadcrumb("加载导入的语音合成 ${m.id} (${sp.type})")
            val modelConfig = when (sp.type) {
                CustomTtsType.KOKORO -> OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(model = p(sp.model), voices = p(sp.voices), tokens = p(sp.tokens), dataDir = p(sp.dataDir), lexicon = lexicon, dictDir = "" /* unused since sherpa-onnx 1.12; a path trips the jieba code (see TTS_MELO) */),
                    numThreads = 4, provider = "cpu",
                )
                CustomTtsType.MATCHA -> OfflineTtsModelConfig(
                    matcha = OfflineTtsMatchaModelConfig(acousticModel = p(sp.model), vocoder = p(sp.vocoder), lexicon = lexicon, tokens = p(sp.tokens), dataDir = p(sp.dataDir), dictDir = "" /* unused since sherpa-onnx 1.12; a path trips the jieba code (see TTS_MELO) */),
                    numThreads = 4, provider = "cpu",
                )
                CustomTtsType.VITS -> OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(model = p(sp.model), lexicon = lexicon, tokens = p(sp.tokens), dataDir = p(sp.dataDir), dictDir = "" /* unused since sherpa-onnx 1.12; a path trips the jieba code (see TTS_MELO) */),
                    numThreads = 4, provider = "cpu",
                )
            }
            val engine = OfflineTts(config = OfflineTtsConfig(model = modelConfig, ruleFsts = fsts, maxNumSentences = 1))
            tts = engine
            loadedCustom = m.id
            customSpeakers = runCatching { engine.numSpeakers() }.getOrDefault(1)
            runCatching { engine.generateWithCallback("你好", 0, 1f, TtsChunkCallback { false }) } // warm-up, discarded
        } finally {
            CrashReporter.breadcrumb(null)
        }
    }

    /** Loads ZipVoice (once) and the reference clip of [v]. Runs on the TTS worker. */
    private fun prepareClone(v: ClonedVoice) {
        val pack = VoicePack.CLONE_ZIPVOICE
        check(store.isInstalled(pack)) { "音色克隆需要先在 设置 › 语音 下载 ZipVoice 模型" }
        if (loadedPack != pack || tts == null) {
            tts?.release()
            tts = null
            loadedPack = null
            val d = store.dir(pack)
            fun p(name: String) = File(d, name).absolutePath
            requireFiles(p("encoder.int8.onnx"), p("decoder.int8.onnx"), p("vocos_24khz.onnx"), p("tokens.txt"), p("lexicon.txt"), p("espeak-ng-data"))
            try {
                CrashReporter.breadcrumb("加载音色克隆 ZipVoice")
                tts = OfflineTts(
                    config = OfflineTtsConfig(
                        model = OfflineTtsModelConfig(
                            zipvoice = OfflineTtsZipVoiceModelConfig(
                                tokens = p("tokens.txt"), encoder = p("encoder.int8.onnx"), decoder = p("decoder.int8.onnx"),
                                vocoder = p("vocos_24khz.onnx"), dataDir = p("espeak-ng-data"), lexicon = p("lexicon.txt"),
                            ),
                            numThreads = 4, provider = "cpu",
                        ),
                        maxNumSentences = 1,
                    ),
                )
                loadedPack = pack
            } finally {
                CrashReporter.breadcrumb(null)
            }
        }
        if (clone?.id != v.id || cloneAudio == null) {
            val audio = clones.audio(v)
            check(audio.isNotEmpty() && v.text.isNotBlank()) { "克隆音色「${v.name}」缺少参考音频或参考文本" }
            clone = v
            cloneAudio = audio
        }
    }

    private fun cloneConfig(speed: Float): GenerationConfig {
        val v = clone!!
        val s = settings.current
        return GenerationConfig(
            speed = speed,
            referenceAudio = cloneAudio!!,
            referenceSampleRate = v.sampleRate,
            referenceText = v.text,
            numSteps = CloneAudio.steps(s.cloneFidelity, s.cloneStepsFast, s.cloneStepsFine),
        )
    }

    /**
     * Synthesises [text], handing audio to [onAudio] chunk by chunk as it is produced.
     * Return false from [onAudio] to stop early (barge-in).
     */
    suspend fun speak(text: String, speakerId: Int, speed: Float, onAudio: (FloatArray) -> Boolean) =
        withContext(worker) {
            if (usingSystem) {
                val pcm = system?.synthesize(text, speed, sampleRate) ?: return@withContext
                var i = 0
                while (i < pcm.size) {
                    val end = minOf(pcm.size, i + 4800)
                    if (!onAudio(pcm.copyOfRange(i, end))) break
                    i = end
                }
                return@withContext
            }
            if (zonos != 0L && loadedPack == VoicePack.TTS_ZONOS3) {
                CrashReporter.breadcrumb("语音合成 ${VoicePack.TTS_ZONOS3.id}：${text.take(40)}")
                try {
                    // 3.2.0：选了克隆音色就模仿它（参考音频另存成 WAV），否则用选的预设音色。
                    val st = settings.current
                    val ref = zonosRef ?: st.zonosClone.takeIf { it.isNotEmpty() && activeOverride == null }?.let { id -> clones.get(id) }
                    val wav = ref?.let { v -> runCatching { clones.wav(v).absolutePath }.getOrNull() }.orEmpty()
                    val preset = if (activeOverride == null) st.zonosVoice else ""
                    ZonosNative.speak(zonos, text, ZonosVoices.index(zonosVoices, preset, speakerId), speed, ZONOS_SEED, ZonosChunk(onAudio), wav)
                } finally {
                    CrashReporter.breadcrumb(null)
                }
                return@withContext
            }
            val engine = tts ?: return@withContext
            val sid = if (loadedCustom != null) CustomTts.speaker(speakerId, customSpeakers) else if (loadedPack?.singleSpeaker != false) 0 else speakerId
            CrashReporter.breadcrumb("语音合成 ${loadedCustom ?: loadedPack?.id} 音色$sid：${text.take(40)}")
            try {
                if (loadedPack == VoicePack.CLONE_ZIPVOICE && clone != null) {
                    // ZipVoice re-encodes the reference with every call; one sentence per call keeps the first audio early.
                    engine.generateWithConfigAndCallback(text, cloneConfig(speed), TtsChunkCallback(onAudio))
                } else {
                    engine.generateWithCallback(text, sid, speed, TtsChunkCallback(onAudio))
                }
            } finally {
                CrashReporter.breadcrumb(null)
            }
        }

    suspend fun release() = withContext(worker) {
        releaseZonos()
        system?.release()
        usingSystem = false
        tts?.release()
        tts = null
        loadedPack = null
        loadedCustom = null
        clone = null
        cloneAudio = null
    }
}


/** A real class (not a lambda) for the JNI callback of [ZonosNative.nativeTtsSpeak]. */
class ZonosChunk(private val f: (FloatArray) -> Boolean) : ZonosSink {
    override fun onAudio(pcm: FloatArray): Boolean = runCatching { f(pcm) }.getOrDefault(false)
}

/** ZONOS3 pack files and the fixed seed (the same take of a sentence every time). */
internal const val ZONOS_LM = "ZONOS3-Mini-Q8_0.gguf"
internal const val ZONOS_MMPROJ = "mmproj-ZONOS3-Mini-Q8_0.gguf"
internal const val ZONOS_SEED = 42

/**
 * sherpa-onnx's JNI looks the callback up as `invoke([F)Ljava/lang/Integer;` on the object's own class.
 * Kotlin 2 compiles lambdas through invokedynamic, whose classes only carry the erased
 * `invoke(Object)Object`, so the lookup fails, a NoSuchMethodError stays pending inside native
 * code and ART aborts the process (SIGABRT in generateWithCallbackImpl). A real class declares
 * the exact signature; it is kept from R8 in proguard-rules.pro.
 */
class TtsChunkCallback(private val onAudio: (FloatArray) -> Boolean) : (FloatArray) -> Int {
    // An exception escaping here would stay pending inside native code and abort the process too.
    override fun invoke(samples: FloatArray): Int =
        try { if (onAudio(samples)) 1 else 0 } catch (t: Throwable) { 0 }
}

/** AppSettings.ttsEngine values. */
const val TTS_ENGINE_LOCAL = "local"
const val TTS_ENGINE_SYSTEM = "system"

/** 哪些 ASR 包支持边说边出字（纯函数，便于测试）。 */
object AsrPartial {
    fun supports(pack: VoicePack?): Boolean = pack != null && pack != VoicePack.ASR_QWEN3
}
