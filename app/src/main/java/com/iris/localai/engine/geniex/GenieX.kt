package com.iris.localai.engine.geniex

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.BackendEnvironment
import com.iris.localai.engine.BackendOption
import com.iris.localai.engine.EngineFeatures
import com.iris.localai.engine.SamplingConfig
import com.iris.localai.engine.StopReason
import com.iris.localai.engine.Backend
import com.iris.localai.engine.NpuState
import kotlinx.coroutines.flow.StateFlow

/**
 * Qualcomm GenieX (com.qualcomm.qti:geniex-android; 0.13.0 since 3.6.2, still QAIRT 2.51; 0.12.0 since 3.1.4) as the fourth engine, full flavour only.
 * Two runtimes inside one SDK:
 *  - `llama_cpp`: GGUF files on the Hexagon NPU / Adreno GPU / CPU (Q4_0 is best on Hexagon);
 *  - `qairt`: Qualcomm AI Hub pre-compiled bundles (a folder: genie_config.json + *.bin + tokenizer.json), NPU only.
 * The APK carries only the SDK's Kotlin classes; its native libraries are an optional download
 * (设置 › 模型与加载), like the LiteRT NPU runtime. Everything in this file is pure and unit-tested.
 */
object GenieX {
    const val VERSION = "0.13.0"
    /** QAIRT (QNN) version of the runtime GenieX [VERSION] ships (libQnnHtp.so v2.51.0). */
    const val QAIRT_VERSION = "2.51"
    const val LABEL = "GenieX"

    /** Engine ids for GGUF files ([com.iris.localai.data.AppSettings.ggufEngine] / per-model override). */
    const val ENGINE_LLAMA = "llama"
    const val ENGINE_GENIEX = "geniex"

    fun parseEngine(s: String?): String? = when (s?.trim()?.lowercase()) {
        "llama", "llama.cpp", "llamacpp" -> ENGINE_LLAMA
        "geniex" -> ENGINE_GENIEX
        else -> null
    }

    /** "GenieX · NPU" — the tag shown in the model list / picker for models run by GenieX. */
    fun tag(backend: Backend): String = "$LABEL · ${backend.label}"

    /** `compute_unit` of LlmCreateInput for a backend (llama_cpp; qairt ignores it and always uses the NPU). */
    fun computeUnit(backend: Backend): String = when (backend) {
        Backend.NPU -> "npu"
        Backend.GPU -> "gpu"
        Backend.CPU -> "cpu"
    }

    const val RUNTIME_LLAMA_CPP = "llama_cpp"
    const val RUNTIME_QAIRT = "qairt"

    /** Shown when the runtime is not installed. */
    val NEED_RUNTIME: String get() = I18n.s(R.string.engine_51a58e)
    val NOT_IN_BUILD: String get() = I18n.s(R.string.engine_f09b89)

    /**
     * User-facing error: a Chinese summary plus the original exception text (class + message, and the
     * cause's message when it adds something), so nothing the SDK said is lost.
     */
    fun error(summary: String, t: Throwable?): String {
        if (t == null) return summary
        val raw = buildString {
            append(t.javaClass.simpleName.ifEmpty { "Exception" })
            t.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it.trim()) }
            val c = t.cause
            if (c != null && c !== t) {
                val cm = c.message?.trim().orEmpty()
                if (cm.isNotEmpty() && cm != t.message?.trim()) append(I18n.s(R.string.engine_1afce1)).append(c.javaClass.simpleName).append(": ").append(cm).append('）')
            }
        }
        return I18n.s(R.string.engine_22de1b, summary, raw.take(600))
    }

    /**
     * A hint for the SDK's error texts (the JNI throws "Llm create failed: <geniex_get_error_message>",
     * e.g. "File not found or inaccessible", "Parameter not supported by this plugin").
     */
    fun codeHint(message: String?, qairt: Boolean = false): String? {
        val m = message.orEmpty().lowercase()
        // an AI Hub bundle that fails here is almost always built for another QAIRT version or chip.
        if (qairt && ("model loading failed" in m || "invalid model" in m || "context" in m && "binary" in m))
            return I18n.s(R.string.geniex241_loadfail, QAIRT_VERSION)
        return when {
            "parameter not supported" in m -> I18n.s(R.string.engine_77a0f4)
            "file not found" in m -> I18n.s(R.string.engine_8931e5)
            "unknown device" in m -> I18n.s(R.string.engine_5d92a6)
            "plugin" in m && ("load" in m || "invalid" in m || "not found" in m) -> I18n.s(R.string.engine_1bcb6b)
            "memory allocation" in m -> I18n.s(R.string.engine_d8e6a6)
            "model loading failed" in m || "invalid model" in m -> I18n.s(R.string.engine_f4bcd9)
            else -> null
        }
    }
}

/**
 * Hexagon generation of a Snapdragon SoC and the GenieX libraries it needs. The 0.13.0 AAR ships
 * 52 libraries (≈ 92 MB); a phone needs at most 20 of them: the HTP skel/stub of its own Hexagon
 * generation only, no HTA / SNPE / LPAI, no profiling readers / Optrace, no PlatformValidator /
 * calculator samples, no NetRun tools, no libQnnHtpPrepare (online graph compiler — GGUF does not use
 * QNN at all and QAIRT bundles are pre-compiled context binaries), no libomp (nothing links it).
 */
object GenieXLibs {
    data class Pin(val size: Long, val sha256: String)

    /** One file to install: [entry] in the AAR → [path] relative to the runtime directory. */
    data class Lib(val entry: String, val path: String, val pin: Pin)

    const val AAR_NAME = "geniex-android-${GenieX.VERSION}.aar"
    const val AAR_BYTES = 95_441_574L
    const val AAR_SHA256 = "c17fbc62efd09f2c56e4dbd1147e71319a56781b2ceb40e3654642904462cafe"
    val AAR_URLS = listOf(
        "https://repo1.maven.org/maven2/com/qualcomm/qti/geniex-android/${GenieX.VERSION}/$AAR_NAME",
        "https://maven.aliyun.com/repository/central/com/qualcomm/qti/geniex-android/${GenieX.VERSION}/$AAR_NAME",
    )

    /** GenieX's registry scans `<GENIEX_PLUGIN_PATH>/<id>/libgeniex_plugin.so` at init. */
    const val PLUGIN_FILE = "libgeniex_plugin.so"

    /** Size + SHA-256 of every library we may install, taken from the Maven Central 0.13.0 AAR (3.6.2; same 52 entries and NEEDED lists as 0.10.0 / 0.12.0). */
    val PINS: Map<String, Pin> = mapOf(
        "libnpu_jni.so" to Pin(480096L, "85904fdd47c94f0da0de3c445728be366c70ad1ed4900311b596b41ce7a928d4"),
        "libgeniex.so" to Pin(5191872L, "5f0f73a3f3e48a36dd0f8e77754121dfd74d68f13a7fa82ce59b55ff78c33b8c"),
        "libggml-base.so" to Pin(1064976L, "4c13ee2d24b9783c95946944681976b6e0f074af16ff8276d26e90e33f1ff0ff"),
        "libggml-cpu.so" to Pin(898688L, "b4dcf0ef76f5cf7f9b912e0abb8de3538dbfa59bf04e6078d9d6c822ed137ead"),
        "libggml-opencl.so" to Pin(4829432L, "28dd8cf3a83b1deade63734140dcbb76821dfa8f0240bc03e610bae1d60b7a8e"),
        "libggml-hexagon.so" to Pin(1177864L, "fecd2378fe3cfb27c72fb0a87befe2233d3fb338623ec87d2fb664e76aba9c25"),
        "libggml.so" to Pin(30480L, "a20514e249b324a609e8c3664d1518bf2c64c542085dcaf258f75b40fb0f5d47"),
        "libllama.so" to Pin(4452696L, "5a023502fa2d897a52e8eac74aadb587320480ad91efb02abc4acdd0d289e7a0"),
        "libllama-common.so" to Pin(4347192L, "d30c9ba96dac79cd8f21537215314452e07058a438b4dcce0366ded103d8a512"),
        "libmtmd.so" to Pin(2080200L, "a9fb2999e0c44ec30c404de18ceea4f371021795db472788560c6d694f3a6cee"),
        "libgeniex_plugin_llama_cpp.so" to Pin(367776L, "ff120065363d4166b826dcb21343adf0351ac30298b342d8527fecd114413e43"),
        "libgeniex-proc.so" to Pin(7194960L, "17fd9c2d34cae938337d737f8258c3bf9eb0b1f3dfb565a304bacb8fe79d0dbd"),
        "libgeniex-proc-vision.so" to Pin(525920L, "dbc2a80903c6cf2210afd38544ac285ed10be58a1a12782be63181e182b8a5b8"),
        "libgeniex_core.so" to Pin(1206240L, "2a6fa187d5ca143b5c3afa8d7fa81f5fd0ee8fdcfea94590f9fc3b48985b51e8"),
        "libgeniex_vlm.so" to Pin(362240L, "6ce29c27f29d072661bb00d957f474165243057e107f710eb91d4a1f171eadc2"),
        "libgeniex_plugin_qairt.so" to Pin(325008L, "54f9da24e165447bca16bfa84ba95aa707c53bf0c462d745a7e7211bd9478172"),
        "libQnnSystem.so" to Pin(4125232L, "199371bf2d3e61188bdfd19fbc6c34273d53ba11794444d85ef60e482807ce54"),
        "libQnnHtp.so" to Pin(4158224L, "06bd420b3e8f19a6ab0e8181d1aac37d7fccd55b5958a102458b4125bbd7373f"),
        "libQnnHtpNetRunExtensions.so" to Pin(1102816L, "bb08211c70be8433cb3d7825a4511ba4ca016015a56176d6effc3984d0802b83"),
        "libggml-htp-v73.so" to Pin(1856444L, "2b89f52fa4a78872ccc879072a5952278c3c5b90b392a5865a6299e374318053"),
        "libggml-htp-v75.so" to Pin(1860540L, "c9a0cb88ff9daa2ce4a9df5453d2377af101f80a076d40a815de747c95e7064a"),
        "libggml-htp-v79.so" to Pin(1856564L, "6e833345dc8f7d324b1544dabb960b1d187b8ca0961e0d1a1fe31b61b25ee350"),
        "libggml-htp-v81.so" to Pin(1881144L, "73bdb4c877a379dd0953ca8098ede7892d392725edbcbf3941c2407c3a850670"),
        "libQnnHtpV79Stub.so" to Pin(802632L, "bb7deaf56f7a507bffd2b125e1064cdcb8d82dfefeb03678f2f140c6992fa05f"),
        "libQnnHtpV79Skel.so" to Pin(13215784L, "df007e8507b4fe8c4d7177384bf645df582f674dbbaa299903368ee3750f7494"),
        "libQnnHtpV81Stub.so" to Pin(827056L, "d26d6ba50964d0fcaead5a518b34360feb728e09bb0742dfc54c65eeb56f20c8"),
        "libQnnHtpV81Skel.so" to Pin(14198532L, "0b1f3aae009f1dd94404fda56b8b18494c44d01f9f475960729189f5cf5b1371"),
    )

    /** Hexagon generations GenieX ships a ggml-htp kernel for (0.10.0+ ships v85, no phone SoC maps to it yet). */
    val LLAMA_ARCHS = setOf(73, 75, 79, 81)
    /** …and a QNN HTP stub/skel for (8 Elite, 8 Elite Gen 5). */
    val QAIRT_ARCHS = setOf(79, 81)

    /** Hexagon arch of a Qualcomm SoC (Build.SOC_MANUFACTURER / SOC_MODEL); null = not a supported Snapdragon. */
    fun hexagonArch(manufacturer: String?, socModel: String?): Int? {
        if (!isQualcomm(manufacturer)) return null
        // 3.1.3：经 NpuIds 的别名表（平板 / 变体编号、平台代号）
        return when (com.iris.localai.engine.NpuIds.baseSocId(socModel)) {
            "sm8850" -> 81
            "sm8750" -> 79
            "sm8650" -> 75
            "sm8550" -> 73
            else -> null
        }
    }

    fun isQualcomm(manufacturer: String?): Boolean =
        manufacturer.equals("QTI", true) || manufacturer.orEmpty().contains("qualcomm", true)

    /** Why GenieX cannot run on this chip, or null when it can. */
    fun unsupportedReason(manufacturer: String?, socModel: String?): String? = when {
        !isQualcomm(manufacturer) -> I18n.s(R.string.engine_78eb36, manufacturer.orEmpty().ifBlank { I18n.s(R.string.engine_1df01e) }, socModel.orEmpty()).trim()
        hexagonArch(manufacturer, socModel) == null -> I18n.s(R.string.engine_2cc6d9, socModel.orEmpty())
        else -> null
    }

    private fun lib(name: String, path: String = name) = Lib("jni/arm64-v8a/$name", path, PINS.getValue(name))

    /** Host libraries in load (dependency) order: every NEEDED entry comes before its user. */
    val CORE_LOAD_ORDER = listOf(
        "libggml-base.so", "libggml-cpu.so", "libggml-opencl.so", "libggml-hexagon.so", "libggml.so",
        "libllama.so", "libllama-common.so", "libmtmd.so", "libgeniex.so",
        "libgeniex-proc.so", "libgeniex-proc-vision.so", "libgeniex_core.so", "libgeniex_vlm.so",
    )

    /** JNI bridge, loaded last: its JNI_OnLoad runs geniex_init(), which scans the plugin folders. */
    const val JNI = "libnpu_jni.so"

    /** QNN host libraries for QAIRT, preloaded (in this order) only when a QAIRT bundle is loaded. */
    fun qnnLoadOrder(arch: Int): List<String> =
        if (arch in QAIRT_ARCHS) listOf("libQnnSystem.so", "libQnnHtp.so", "libQnnHtpV${arch}Stub.so", "libQnnHtpNetRunExtensions.so") else emptyList()

    /** Every file installed for [arch], with where it goes. DSP-side skels are installed but never System.load()ed. */
    fun forArch(arch: Int): List<Lib> {
        require(arch in LLAMA_ARCHS) { "unsupported Hexagon v$arch" }
        val out = ArrayList<Lib>()
        CORE_LOAD_ORDER.forEach { out += lib(it) }
        out += lib(JNI)
        out += lib("libggml-htp-v$arch.so")
        out += lib("libgeniex_plugin_llama_cpp.so", "${GenieX.RUNTIME_LLAMA_CPP}/$PLUGIN_FILE")
        if (arch in QAIRT_ARCHS) {
            out += lib("libgeniex_plugin_qairt.so", "${GenieX.RUNTIME_QAIRT}/$PLUGIN_FILE")
            qnnLoadOrder(arch).forEach { out += lib(it) }
            out += lib("libQnnHtpV${arch}Skel.so")
        }
        return out
    }

    fun installedBytes(arch: Int): Long = forArch(arch).sumOf { it.pin.size }

    /**
     * version of an older runtime still on disk (sibling folders `rt-<version>-v<arch>`), or null.
     * GenieX 0.8.0 (QAIRT 2.45) cannot run bundles built with QAIRT 2.50, so it is offered as 「重新下载」.
     */
    fun oldRuntime(siblings: Collection<String>, current: String): String? =
        siblings.asSequence().filter { it != current }
            .mapNotNull { RX_2.find(it)?.groupValues?.get(1) }
            .firstOrNull { it != GenieX.VERSION }

    fun oldRuntimeReason(old: String): String =
        I18n.s(R.string.geniex241_oldrt, old, GenieX.VERSION, GenieX.QAIRT_VERSION)

    // ---------------------------------------------------------------- install marker

    fun markerText(arch: Int, libs: List<Lib>): String = buildString {
        append("geniex=").append(GenieX.VERSION).append(" arch=v").append(arch).append('\n')
        libs.forEach { append(it.path).append('\t').append(it.pin.size).append('\t').append(it.pin.sha256).append('\n') }
    }

    sealed interface Check {
        data object Ok : Check
        data object NotInstalled : Check
        data class Broken(val reason: String) : Check
    }

    /**
     * Installed = marker for this version/arch present and every expected file has its pinned size.
     * (SHA-256 is verified at install time; the per-query check is presence + size.)
     */
    fun check(arch: Int, marker: String?, sizeOf: (String) -> Long?): Check {
        if (marker == null) return Check.NotInstalled
        val header = marker.lineSequence().firstOrNull().orEmpty()
        if (header != "geniex=${GenieX.VERSION} arch=v$arch") return Check.Broken(I18n.s(R.string.engine_6a0843, header))
        for (l in forArch(arch)) {
            val got = sizeOf(l.path) ?: return Check.Broken(I18n.s(R.string.engine_d99bd6, l.path))
            if (got != l.pin.size) return Check.Broken(I18n.s(R.string.engine_4a161b, l.path, got, l.pin.size))
        }
        return Check.Ok
    }
}

/** Qualcomm AI Hub (QAIRT / Genie) bundle folders. */
object QairtBundle {
    const val GENIE_CONFIG = "genie_config.json"
    const val METADATA = "metadata.json"
    const val TOKENIZER = "tokenizer.json"
    const val VISION_ENCODER = "vision_encoder.bin"

    /** A folder is a QAIRT bundle when it has context-binary shards and the Genie config or AI Hub metadata. */
    fun isFileSet(names: Set<String>): Boolean =
        names.any { it.lowercase().endsWith(".bin") } && (GENIE_CONFIG in names || METADATA in names) && "llm.mnn" !in names

    /** What a load needs that is missing, or null. */
    fun missing(names: Set<String>): String? = when {
        names.none { it.lowercase().endsWith(".bin") } -> I18n.s(R.string.engine_0d698d)
        GENIE_CONFIG !in names -> I18n.s(R.string.engine_d99bd6, GENIE_CONFIG)
        TOKENIZER !in names -> I18n.s(R.string.engine_d99bd6, TOKENIZER)
        else -> null
    }

    const val TOOL_VERSIONS = "tool-versions.yaml"

    /**
     * vc339: an AI Hub 「Genie」 runtime export (genie_config.json + context binaries, no metadata.json).
     * GenieX's QAIRT plugin builds its pipeline from metadata.json, so such a package always fails with a bare
     * "Model loading failed"; refuse it at import / load with [legacyMessage] instead. Pure.
     */
    fun isLegacyGenie(names: Set<String>): Boolean =
        names.any { it.lowercase().endsWith(".bin") } && GENIE_CONFIG in names && METADATA !in names

    private val TOOL_QAIRT = Regex("(?m)^\\s*[\"']?qairt[\"']?\\s*:\\s*[\"']?v?(\\d+)\\.(\\d+)")

    /** "2.45" from tool-versions.yaml's `qairt: 2.45.0.260326154327`, or null. */
    fun toolVersionsQairt(yaml: String?): String? = yaml?.let { TOOL_QAIRT.find(it)?.let { m -> m.groupValues[1] + "." + m.groupValues[2] } }

    /** 「这是旧版 Genie 模型包，缺少 metadata.json…」 plus the QAIRT version it was packaged with when known. */
    fun legacyMessage(qairt: String?): String =
        I18n.s(R.string.v339_genie_old) + (qairt?.let { I18n.s(R.string.v339_genie_old_ver, it) } ?: "")

    /** The plugin only uses the parent directory of model_path; point it at genie_config.json. */
    fun modelPathName(names: Set<String>): String =
        if (GENIE_CONFIG in names) GENIE_CONFIG else names.filter { it.lowercase().endsWith(".bin") }.minOrNull() ?: GENIE_CONFIG

    fun isVision(names: Set<String>): Boolean = VISION_ENCODER in names

    /** "Qwen3-4B-Instruct-2507_genie_bundle" → "Qwen3 4B Instruct 2507". */
    fun displayName(folder: String): String {
        val base = folder.replace(RX_3, "")
        return base.replace(RX_4, " ").replace(RX_5, " ").trim().ifEmpty { folder }
    }

    /** Context size compiled into the bundle (`"context": {"size": N}` in genie_config.json), or null. */
    fun contextSize(genieConfig: String): Int? =
        RX_6.find(genieConfig)?.groupValues?.get(1)?.toIntOrNull()
}

/**
 * what an AI Hub bundle was compiled for, checked before the load so a mismatch gets a clear
 * Chinese reason instead of GenieX's "Model loading failed". `htp_backend_ext_config.json` names the
 * Hexagon generation (`"dsp_arch": "v79"`); `metadata.json` / `genie_config.json` may carry the QAIRT
 * (QNN SDK) version the context binaries were built with. Missing fields = no verdict (load as before).
 */
object QairtCompat {
    const val HTP_EXT_CONFIG = "htp_backend_ext_config.json"

    data class Info(val dspArch: Int?, val qairt: String?)

    private val DSP_ARCH = Regex("\"dsp_arch\"\\s*:\\s*\"?[vV]?(\\d{2,3})\"?")
    private val QAIRT_VER = Regex("\"(?:qairt|qnn|qnn_sdk|qairt_sdk)(?:_version)?\"\\s*:\\s*\"v?(\\d+)\\.(\\d+)")

    fun dspArch(json: String?): Int? = json?.let { DSP_ARCH.find(it)?.groupValues?.get(1)?.toIntOrNull() }

    /** "2.37" from `"qairt": "2.37.1.250807…"` / `"qnn_sdk_version": "v2.45.0…"`, or null. */
    fun qairtVersion(json: String?): String? = json?.let { QAIRT_VER.find(it)?.let { m -> m.groupValues[1] + "." + m.groupValues[2] } }

    /** [files]: file name → text for the bundle's htp_backend_ext_config.json, metadata.json, genie_config.json (those present). */
    fun info(files: Map<String, String>): Info {
        val order = listOf(HTP_EXT_CONFIG, QairtBundle.GENIE_CONFIG, QairtBundle.METADATA)
        return Info(
            dspArch = order.firstNotNullOfOrNull { dspArch(files[it]) },
            qairt = listOf(QairtBundle.METADATA, QairtBundle.GENIE_CONFIG, HTP_EXT_CONFIG).firstNotNullOfOrNull { qairtVersion(files[it]) },
        )
    }

    /** -1 / 0 / 1 comparing "major.minor" versions. */
    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun chipName(arch: Int): String = when (arch) {
        73 -> "骁龙 8 Gen 2"
        75 -> "骁龙 8 Gen 3"
        79 -> "骁龙 8 Elite"
        81 -> "骁龙 8 Elite Gen 5"
        else -> "Hexagon V$arch"
    }

    /** Why this bundle cannot load on this phone ([deviceArch] null = unknown → no arch verdict), or null. */
    fun problem(info: Info, deviceArch: Int?, runtimeQairt: String = GenieX.QAIRT_VERSION): String? {
        val b = info.dspArch
        if (b != null && deviceArch != null && b != deviceArch) {
            return I18n.s(R.string.geniex241_arch, chipName(b), b, chipName(deviceArch), deviceArch)
        }
        val q = info.qairt
        if (q != null && compare(q, runtimeQairt) > 0) {
            return I18n.s(R.string.geniex241_qairt, q, runtimeQairt)
        }
        return null
    }
}

/** Vision projector (mmproj) next to a GGUF file, for GenieX's VLM path. */
object GenieXVision {
    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private val QUANT = Regex("(?i)[-_.](iq\\d_[a-z]+|q\\d_k_[sml]|q\\d_k|q\\d_\\d|q\\d|f16|bf16|f32)$")

    private fun stem(fileName: String): String = fileName.substringBeforeLast('.').replace(QUANT, "")

    /** True for projector files (`mmproj-*.gguf`, `*.mmproj*.gguf`): never offered as chat models by this engine. */
    fun isProjector(fileName: String): Boolean {
        val n = fileName.lowercase()
        return n.endsWith(".gguf") && "mmproj" in n
    }

    /**
     * The projector for [modelFile] among [siblings]: one whose name (without "mmproj" and the quant tag)
     * matches the model's name; else, when the folder holds exactly one projector and the model name
     * looks like a VLM ("vl", "vision", "llava", "omni", "gemma-3"), that one. Null = text-only.
     */
    fun findMmproj(modelFile: String, siblings: Collection<String>): String? {
        if (isProjector(modelFile)) return null
        val projectors = siblings.filter { isProjector(it) && it != modelFile }
        if (projectors.isEmpty()) return null
        val m = norm(stem(modelFile))
        projectors.firstOrNull { p ->
            val ps = norm(stem(p).replace(RX_7, ""))
            ps.isNotEmpty() && (m.contains(ps) || ps.contains(m))
        }?.let { return it }
        val lower = modelFile.lowercase()
        val vlmName = listOf("vl", "vision", "llava", "omni", "gemma-3", "gemma3", "minicpm-v", "smolvlm").any { it in lower }
        return projectors.singleOrNull()?.takeIf { vlmName }
    }
}

/**
 * QAIRT keeps the conversation in its KV cache and templates only the messages after the last
 * assistant turn (qairt llm.cpp apply_chat_template). So a request may continue the cache only when
 * the history it gets is exactly what the cache holds plus new messages after our own last reply.
 */
object GenieXTurns {
    data class Msg(val role: String, val content: String)

    /** True = keep the KV cache and send only the new tail; false = reset first and send everything. */
    fun canContinue(cached: List<Msg>, next: List<Msg>): Boolean {
        if (cached.isEmpty() || next.size <= cached.size) return false
        if (cached.last().role != "assistant") return false
        if (next.subList(0, cached.size) != cached) return false
        val tail = next.subList(cached.size, next.size)
        return tail.none { it.role == "assistant" || it.role == "system" }
    }
}

/** GenieX GGUF on Hexagon sometimes finished a regenerate with no tokens at all. */
object GenieXRetry {
    val EMPTY_MESSAGE: String get() = I18n.s(R.string.engine_d792e1)

    fun shouldRetryEmpty(attempt: Int, cancelled: Boolean, emptyOutput: Boolean, reason: StopReason?): Boolean =
        attempt == 0 && !cancelled && emptyOutput && reason != StopReason.CANCELLED
}

/** What the app shows and drives for the downloadable GenieX runtime (implemented in the full flavour). */
interface GenieXSupport {
    /** e.g. "SM8750 · Hexagon V79"; null when this chip cannot run GenieX. */
    val chipLabel: String?
    val state: StateFlow<NpuState>
    /** This chip can run AI Hub QAIRT bundles (8 Elite / 8 Elite Gen 5). */
    val qairtSupported: Boolean
    val downloadBytes: Long
    val installedBytes: Long
    suspend fun install()
    fun delete()
    fun refreshState(): NpuState
}

/** Backend options / features of the two GenieX model kinds (used by [com.iris.localai.engine.BackendCapabilities]). */
object GenieXRules {
    /** Why GenieX cannot be used, from the runtime state (null runtime = not in this build); null = ready. */
    fun block(state: NpuState?): String? = when (state) {
        null -> GenieX.NOT_IN_BUILD
        is NpuState.Unsupported -> state.reason
        NpuState.Installed -> null
        is NpuState.NeedsRepair -> I18n.s(R.string.engine_af7b98, state.reason)
        is NpuState.Downloading -> I18n.s(R.string.engine_00acad)
        NpuState.NotInstalled, is NpuState.Failed -> GenieX.NEED_RUNTIME
    }

    fun ggufOptions(env: BackendEnvironment): List<BackendOption> {
        val b = env.geniexBlock
        if (b != null) return Backend.entries.map { BackendOption(it, false, b) }
        val noCl = env.noGpuReason()
        return listOf(
            BackendOption(Backend.CPU, true, detail = I18n.s(R.string.engine_a1a409)),
            BackendOption(Backend.GPU, env.hasOpenCl, if (env.hasOpenCl) null else noCl, I18n.s(R.string.engine_2de3e4)),
            BackendOption(Backend.NPU, true, detail = I18n.s(R.string.engine_95046e)),
        )
    }

    fun qairtOptions(env: BackendEnvironment): List<BackendOption> {
        val onlyNpu = I18n.s(R.string.engine_2dca88)
        val npuReason = env.geniexBlock ?: if (!env.geniexQairt) I18n.s(R.string.engine_b96a2e) else null
        return listOf(
            BackendOption(Backend.CPU, false, onlyNpu),
            BackendOption(Backend.GPU, false, onlyNpu),
            BackendOption(Backend.NPU, npuReason == null, npuReason, "GenieX · QAIRT · Hexagon"),
        )
    }

    /**
     * llama.cpp inside GenieX: its own sampler (min-p, penalties, seed), batch, and context shift
     * (GenerationConfig.slidingWindow); no KV quant / Flash Attention / mmap switches.
     */
    val GGUF_FEATURES = EngineFeatures(
        contextShift = true, presenceFrequency = true, seed = true, batchSize = true,
    )

    /** QAIRT: context and KV fixed in the bundle; sampling still per request. */
    val QAIRT_FEATURES = EngineFeatures(
        presenceFrequency = true, seed = true,
    )
}

/** Per-request mapping from the app's sampling settings to GenieX's SamplerConfig / GenerationConfig. */
object GenieXSampling {
    /**
     * 3.1.4 (GenieX 0.12, PR #1693): SamplerConfig fields are nullable; a value that is set is used
     * as given, 0 included, and only a null field falls back to the plugin / bundle default. So every
     * field carries the user's setting with the same meaning as IRIDIS's own llama.cpp engine:
     * temperature 0 = greedy (now real greedy, top-k 1 kept), top-k 0 = off, top-p outside (0, 1) = off
     * (1.0), min-p 0 = off, repeat penalty ≤ 0 = off (1.0). Only a random seed (-1) stays null, which
     * keeps the plugin's own random seed (0.10 had to send 0 for that, which is now a literal seed 0).
     */
    data class Args(
        val temperature: Float,
        val topP: Float,
        val topK: Int,
        val minP: Float,
        val repetitionPenalty: Float,
        val presencePenalty: Float,
        val frequencyPenalty: Float,
        /** null = plugin default (random seed). */
        val seed: Int?,
    )

    fun args(p: SamplingConfig): Args {
        val greedy = p.temperature <= 0f
        return Args(
            temperature = if (greedy) 0f else p.temperature,
            topP = if (p.topP > 0f && p.topP < 1f) p.topP else 1f,
            topK = if (greedy) 1 else p.topK.coerceAtLeast(0),
            minP = p.minP.coerceIn(0f, 1f),
            repetitionPenalty = if (p.repeatPenalty > 0f) p.repeatPenalty else 1f,
            presencePenalty = p.presencePenalty,
            frequencyPenalty = p.frequencyPenalty,
            seed = p.seed.takeIf { it >= 0 },
        )
    }

    /** ProfilingData.stopReason ("eos" / "stop_sequence" / "user" / "length") → the app's reason. */
    fun stopReason(raw: String?, cancelled: Boolean, generated: Long, maxNewTokens: Int): StopReason {
        val r = raw.orEmpty().lowercase()
        return when {
            cancelled || r == "user" -> StopReason.CANCELLED
            r == "length" -> if (maxNewTokens > 0 && generated in 0 until maxNewTokens.toLong()) StopReason.CONTEXT_FULL
                else StopReason.MAX_TOKENS
            else -> StopReason.END
        }
    }

    /** Models whose chat template has a thinking switch (Qwen3 hybrids, *-Thinking, R1 distills, QwQ). */
    fun thinkingModel(name: String): Boolean {
        val n = name.lowercase()
        if ("thinking" in n || "qwq" in n || "deepseek-r1" in n || RX_8.containsMatchIn(n)) return true
        return "qwen3" in n && "instruct" !in n && "-vl" !in n && "_vl" !in n
    }
}

// 预编译的正则（原先在函数体内每次调用都编译）。
private val RX_1 = Regex("^(sm|qcs)(\\d{4})")
private val RX_2 = Regex("^rt-([0-9][0-9A-Za-z.]*)-v\\d+$")
private val RX_3 = Regex("[-_.]?(genie[-_]?bundle|qairt|aihub|geniex)$", RegexOption.IGNORE_CASE)
private val RX_4 = Regex("[_-]+")
private val RX_5 = Regex("\\s+")
private val RX_6 = Regex("\"context\"\\s*:\\s*\\{[^{}]*?\"size\"\\s*:\\s*(\\d+)")
private val RX_7 = Regex("(?i)mmproj")
private val RX_8 = Regex("(^|[-_ ])r1([-_ .]|$)")
