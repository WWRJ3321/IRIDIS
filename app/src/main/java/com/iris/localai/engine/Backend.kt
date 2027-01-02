package com.iris.localai.engine

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.geniex.GenieX
import com.iris.localai.engine.geniex.GenieXRules
import com.iris.localai.engine.geniex.GgufEngineRule
import com.iris.localai.engine.llama.LlamaHtpRuntime
import com.iris.localai.engine.load.*
import com.iris.localai.engine.resources.*
import android.content.Context
import com.iris.localai.data.LocalModel
import com.iris.localai.data.ModelFormat

/**
 * one backend abstraction for all three engines. Every engine declares which of these it
 * can run a given model on ([BackendCapabilities]); [EngineManager] picks one, loads, falls back
 * along [BackendPlanner.chain] (NPU → GPU → CPU), remembers native crashes ([BackendCrashMemory])
 * and reports the backend that is really in use ([ModelDetails.activeBackend]).
 */
enum class Backend(val label: String) {
    CPU("CPU"),
    GPU("GPU"),
    NPU("NPU");

    companion object {
        /** Fallback order, most specialised first. */
        val FALLBACK_ORDER = listOf(NPU, GPU, CPU)

        fun parse(s: String?): Backend? = entries.firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) }
    }
}

/** One selectable backend for one model, with the reason when it cannot be used. */
data class BackendOption(val backend: Backend, val available: Boolean, val reason: String? = null, val detail: String = "")

/** What the device offers; gathered once per process (see [BackendEnvironment.probe]). */
data class BackendEnvironment(
    val hasOpenCl: Boolean,
    /** A Qualcomm NPU this build can drive (SoC with a matching LiteRT dispatch library). */
    val npuSoc: String?,
    /** QAIRT / dispatch runtime installed (downloaded in settings). */
    val npuRuntimeInstalled: Boolean,
    /** The full flavour ships LiteRT-LM and MNN. */
    val fullFlavor: Boolean,
    /** why GenieX cannot run right now (not in this build / not Snapdragon / runtime missing), null = ready. */
    val geniexBlock: String? = GenieX.NOT_IN_BUILD,
    /** this chip can run AI Hub QAIRT bundles through GenieX. */
    val geniexQairt: Boolean = false,
    /** the built-in llama.cpp Hexagon runtime (libiris_lhtp + upstream ggml-hexagon) can run GGUF on this chip's NPU. */
    val htpReady: Boolean = false,
    /** llama.cpp's Vulkan backend is used for GGUF on the GPU (non-Qualcomm SoC: Mali / Immortalis / Xclipse). */
    val hasVulkan: Boolean = false,
    /** 驱动文件在，但上次 CPU 加载崩溃后为安全关闭了 OpenCL（可在模型设置里「重新检测 GPU」）。 */
    val openClOff: Boolean = false,
) {
    /** GPU 不可用时的原因：被安全关闭 / 真没有驱动。 */
    fun noGpuReason(): String = if (openClOff) I18n.s(R.string.engine_cl_off) else I18n.s(R.string.engine_2d318f)

    /** the GGUF (llama.cpp) GPU path on this device: Adreno → OpenCL, anything else → Vulkan. */
    val ggufGpu: Boolean get() = if (hasVulkan) true else hasOpenCl

    companion object {
        private val OPENCL_PATHS = listOf(
            "/vendor/lib64/libOpenCL.so", "/system/vendor/lib64/libOpenCL.so", "/system/lib64/libOpenCL.so",
            "/vendor/lib64/egl/libGLES_mali.so",
        )

        /** base id (SM8750P / SM8750-AB → sm8750), the same rule the LiteRT engine uses ([NpuIds]). */
        private fun socModel(): String? =
            if (android.os.Build.VERSION.SDK_INT >= 31) NpuIds.baseSocId(android.os.Build.SOC_MODEL) else null

        fun probe(context: Context): BackendEnvironment {
            val npu = runCatching { EngineFactory.npu(context) }.getOrNull()
            val gx = runCatching { EngineFactory.geniex(context) }.getOrNull()
            val clDriver = OPENCL_PATHS.any { java.io.File(it).exists() }
            return BackendEnvironment(
                hasOpenCl = !BackendCrashMemory.openClDisabled && clDriver,
                openClOff = BackendCrashMemory.openClDisabled && clDriver,
                npuSoc = npu?.takeIf { it.chipLabel != null }?.let { socModel() },
                npuRuntimeInstalled = npu?.state?.value is NpuState.Installed,
                fullFlavor = ModelFormat.LITERT in EngineFactory.supportedFormats,
                geniexBlock = GenieXRules.block(gx?.state?.value),
                geniexQairt = gx?.qairtSupported == true,
                htpReady = runCatching { LlamaHtpRuntime.available(context) }.getOrDefault(false),
                hasVulkan = GpuPolicy.vulkanGguf(),
            )
        }
    }
}

/** Which features an engine supports for a model; the model settings page greys out the rest. */
data class EngineFeatures(
    val contextShift: Boolean = false,
    val flashAttention: Boolean = false,
    val kvQuant: Boolean = false,
    val mmap: Boolean = false,
    val minP: Boolean = true,
    val repeatPenalty: Boolean = true,
    val presenceFrequency: Boolean = false,
    val seed: Boolean = false,
    val batchSize: Boolean = false,
    /** Thread count can change between replies without reloading. */
    val liveThreads: Boolean = false,
    /** Context length is fixed by the model file (LiteRT NPU `_ekvNNNN`). */
    val fixedContext: Int? = null,
)

object BackendCapabilities {
    /** Matches `_sm8750` / `.sm8750.` / `-qcs8550.` in LiteRT-LM file names: AOT-compiled for one Qualcomm NPU ([NpuIds]). */
    fun npuTarget(fileName: String): String? = NpuIds.targetSoc(fileName)
    fun npuKv(fileName: String): Int? = NpuIds.kvCapacity(fileName)

    fun options(format: ModelFormat, fileName: String, env: BackendEnvironment, engine: String? = null): List<BackendOption> {
        val noCl = env.noGpuReason()
        return when (format) {
            // no engine given (the normal case) → the backend decides the engine (NPU = GenieX).
            ModelFormat.GGUF -> if (engine == null) {
                GgufEngineRule.options(env)
            } else if (engine == GenieX.ENGINE_GENIEX) {
                GenieXRules.ggufOptions(env)
            } else listOf(
                BackendOption(Backend.CPU, true, detail = "llama.cpp · ARM KleidiAI"),
                BackendOption(Backend.GPU, env.ggufGpu, if (env.ggufGpu) null else noCl, GpuPolicy.ggufGpuDetail(env)),
                BackendOption(Backend.NPU, false, I18n.s(R.string.engine_5d3c02)),
            )
            ModelFormat.LITERT -> {
                if (!env.fullFlavor) return listOf(
                    BackendOption(Backend.CPU, false, I18n.s(R.string.engine_68c04c)),
                    BackendOption(Backend.GPU, false, I18n.s(R.string.engine_68c04c)),
                    BackendOption(Backend.NPU, false, I18n.s(R.string.engine_68c04c)),
                )
                val target = npuTarget(fileName)
                if (target != null && NpuIds.isMediatekTarget(target)) {
                    // 3.4.6：天玑 NPU 已移除；老用户下过的天玑 NPU 版模型不能再加载，只能删除。
                    val gone = I18n.s(R.string.b346_mtk_gone)
                    listOf(BackendOption(Backend.CPU, false, gone), BackendOption(Backend.GPU, false, gone), BackendOption(Backend.NPU, false, gone))
                } else if (target != null) {
                    // AOT-compiled for one NPU: the graph cannot run anywhere else.
                    val onlyNpu = I18n.s(R.string.engine_38a7f5, target.uppercase())
                    val npuReason = when {
                        env.npuSoc == null -> I18n.s(R.string.engine_03e4b1)
                        !NpuIds.socMatches(target, env.npuSoc) -> I18n.s(R.string.engine_81efa3, target.uppercase(), env.npuSoc.uppercase())
                        !env.npuRuntimeInstalled -> I18n.s(R.string.engine_f2f7b2)
                        else -> null
                    }
                    listOf(
                        BackendOption(Backend.CPU, false, onlyNpu),
                        BackendOption(Backend.GPU, false, onlyNpu),
                        BackendOption(Backend.NPU, npuReason == null, npuReason, "Hexagon · QNN"),
                    )
                } else listOf(
                    BackendOption(Backend.CPU, true, detail = "XNNPACK"),
                    // an explicit GPU pick is still honoured, but say what it costs.
                    BackendOption(Backend.GPU, true, detail = "Adreno · ML Drift · $LITERT_GPU_WARNING"),
                    BackendOption(Backend.NPU, false, "通用 .litertlm 不能上 NPU；需要带 _${env.npuSoc ?: "sm8750"} 的 NPU 编译版"),
                )
            }
            ModelFormat.MNN -> {
                if (!env.fullFlavor) return listOf(
                    BackendOption(Backend.CPU, false, I18n.s(R.string.engine_1b7218)),
                    BackendOption(Backend.GPU, false, I18n.s(R.string.engine_1b7218)),
                    BackendOption(Backend.NPU, false, I18n.s(R.string.engine_1b7218)),
                )
                listOf(
                    BackendOption(Backend.CPU, true, detail = "ARMv8.2 FP16 · KleidiAI"),
                    BackendOption(Backend.GPU, env.hasOpenCl, if (env.hasOpenCl) null else noCl, "OpenCL"),
                    BackendOption(Backend.NPU, false, I18n.s(R.string.engine_e7293d)),
                )
            }
            ModelFormat.QAIRT -> GenieXRules.qairtOptions(env)
            // 3.3.6：外部模型只有一个「后端」（网络），借 CPU 位占位
            ModelFormat.REMOTE -> listOf(
                BackendOption(Backend.CPU, true, detail = "API"),
                BackendOption(Backend.GPU, false, "API"),
                BackendOption(Backend.NPU, false, "API"),
            )
            // MobiInfer 自己选后端（NPU 为主，不行退 GPU/CPU），IRIDIS 只给一个选项。
            ModelFormat.MOBI -> listOf(
                BackendOption(Backend.CPU, false, I18n.s(R.string.r403_mobi_npu_only)),
                BackendOption(Backend.GPU, false, I18n.s(R.string.r403_mobi_npu_only)),
                BackendOption(Backend.NPU, true, detail = "Hexagon · MobiInfer"),
            )
        }
    }

    fun features(format: ModelFormat, fileName: String, backend: Backend? = null, engine: String? = null): EngineFeatures = when (format) {
        ModelFormat.GGUF -> if (engine == GenieX.ENGINE_GENIEX) GenieXRules.GGUF_FEATURES else EngineFeatures(
            contextShift = true, flashAttention = true, kvQuant = true, mmap = true,
            presenceFrequency = true, seed = true, batchSize = true, liveThreads = true,
        )
        ModelFormat.LITERT -> EngineFeatures(
            minP = false, repeatPenalty = false,
            // compiled KV size, else the family default (Gemma 4 NPU 4096, unknown 1024).
            fixedContext = if (npuTarget(fileName) != null) NpuIds.historyBudget(fileName) else null,
        )
        ModelFormat.MNN -> EngineFeatures(mmap = true)
        ModelFormat.QAIRT -> GenieXRules.QAIRT_FEATURES
        ModelFormat.MOBI -> EngineFeatures(minP = false, repeatPenalty = false)
        ModelFormat.REMOTE -> EngineFeatures(minP = false, repeatPenalty = false, presenceFrequency = true, seed = true)
    }

    /** Reason context shift is unavailable for this engine, or null when it is supported. */
    fun contextShiftUnsupported(format: ModelFormat?): String? = when (format) {
        ModelFormat.GGUF, null -> null
        ModelFormat.LITERT -> I18n.s(R.string.engine_ee01f1)
        ModelFormat.MNN -> I18n.s(R.string.engine_4d508e)
        ModelFormat.QAIRT -> I18n.s(R.string.engine_c7c233)
        ModelFormat.MOBI -> I18n.s(R.string.r403_mobi_no_shift)
        ModelFormat.REMOTE -> null
    }

    /**
     * The backend "自动" picks: NPU-only files → NPU; LiteRT → GPU (Qwen3.5 / Agents-A1 → CPU, its GPU path
     * needs fp32 activations and minutes of init); GGUF / MNN → CPU (decode is bandwidth-bound and
     * the CPU path is the most robust). [allowGpu] = false keeps AUTO off the GPU (≤ 1.7.7 the 省电
     * tier did that; 1.7.8 never passes false any more — the tier only changes CPU resources).
     */
    fun autoBackend(format: ModelFormat, fileName: String, options: List<BackendOption>, allowGpu: Boolean = true): Backend {
        val avail = options.filter { it.available }.map { it.backend }.toSet()
        val wanted = when {
            // GGUF 自动 stays on the CPU even when GenieX makes the NPU available (NPU is an explicit pick).
            Backend.NPU in avail && format != ModelFormat.GGUF -> Backend.NPU
            format == ModelFormat.LITERT && allowGpu && !prefersCpu(fileName) && Backend.GPU in avail -> Backend.GPU
            else -> Backend.CPU
        }
        return if (wanted in avail) wanted else options.firstOrNull { it.available }?.backend ?: Backend.CPU
    }

    /**
     * the backend a load starts with. The user's explicit choice (model setting or the
     * engine's default backend) always wins and is independent of the resource tier; only 自动
     * ([explicit] == null) applies [autoBackend]'s fixed per-format policy.
     */
    fun preferred(explicit: Backend?, format: ModelFormat, fileName: String, options: List<BackendOption>): Backend =
        explicit ?: autoBackend(format, fileName, options, allowGpu = true)

    /** shown on the LiteRT GPU option (model settings / default backend). */
    val LITERT_GPU_WARNING: String get() = I18n.s(R.string.engine_2bac8a)

    /**
     * LiteRT models 自动 keeps on the CPU. Qwen3.5 (≤ 1.8.0) and, 1.9.0, Agents-A1 (a Qwen3.5-based
     * tool-calling fine-tune, e.g. `Agents-A1-4B_mixed_int4.litertlm`): on the GPU their first load
     * sat on 「加载中」 for minutes (shader compile + GPU cache, one blocking native call).
     */
    fun prefersCpu(fileName: String): Boolean {
        val n = fileName.lowercase()
        return CPU_FIRST.any { it in n }
    }

    /** Lower-case file-name fragments of [prefersCpu]. */
    val CPU_FIRST = listOf("qwen3.5", "qwen3_5", "qwen35", "agents-a1", "agents_a1")

}

object BackendPlanner {
    /**
     * Load order for a model: the chosen backend first, then every *available* backend below it in
     * NPU → GPU → CPU order, skipping backends that crashed the process for this model before.
     * An explicitly unavailable choice falls straight down the chain.
     */
    fun chain(preferred: Backend, options: List<BackendOption>, crashed: Set<Backend> = emptySet()): List<Backend> {
        val avail = options.filter { it.available }.map { it.backend }.toSet()
        val start = Backend.FALLBACK_ORDER.indexOf(preferred)
        val out = Backend.FALLBACK_ORDER.drop(start).filter { it in avail && it !in crashed }
        // A crash on every option: still try the most robust one rather than refusing to load.
        return out.ifEmpty { Backend.FALLBACK_ORDER.drop(start).filter { it in avail }.takeLast(1) }
    }
}

/**
 * Remembers that loading / first decode on a backend killed the process (an uncatchable native
 * abort). Armed before the risky step, disarmed after it; a mark still armed at the next start is
 * a crash. Replaces the per-engine NpuCrashGuard / MnnGpuGuard.
 */
class BackendCrashMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("iris_backend_crash", Context.MODE_PRIVATE)

    init {
        // A mark left armed means the process died during that step. Only a real crash counts:
        // being swiped away or killed in the background while armed is not the backend's fault.
        prefs.getString(KEY_ARMED, null)?.let { armed ->
            val e = prefs.edit().remove(KEY_ARMED)
            if (lastExitWasCrash(context)) {
                // any crash during a load turns on crash-safe mode for the next load (CPU only).
                e.putBoolean(KEY_SAFE_MODE, true)
                // A CPU load that still crashed: the OpenCL registry probe (runs for every load) is the
                // prime suspect on some Adreno drivers, so keep the vendor OpenCL driver out from now on.
                if (armed.startsWith(Backend.CPU.name + "|")) e.putBoolean(KEY_NO_OPENCL, true)
                else e.putBoolean(BAD_PREFIX + armed, true)
            }
            e.commit()
        }
        openClDisabled = prefs.getBoolean(KEY_NO_OPENCL, false)
        if (openClDisabled) runCatching { android.system.Os.setenv("IRIS_NO_OPENCL", "1", true) }
        // 3.2.5 vc335：常驻 MoE 用着时进程因内存不足被杀 → 记下这个模型，下次不再整模型常驻
        prefs.getString(KEY_RESIDENT_MOE, null)?.let { id ->
            val generating = prefs.getBoolean(KEY_RESIDENT_MOE_GEN, false)
            val since = prefs.getLong(KEY_RESIDENT_MOE_AT, 0L)
            val e = prefs.edit().remove(KEY_RESIDENT_MOE).remove(KEY_RESIDENT_MOE_GEN).remove(KEY_RESIDENT_MOE_AT)
            val killed = runCatching { lastMainExitLowMemory(context, since, generating) }.getOrDefault(false)
            android.util.Log.i("IrisLoad", "resident moe marker at start: generating=$generating lowMemoryKill=$killed")
            if (killed) e.putBoolean(LOWMEM_PREFIX + id, true)
            e.commit()
        }
    }

    private fun lastMainExitLowMemory(context: Context, since: Long, generating: Boolean): Boolean {
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val last = am.getHistoricalProcessExitReasons(context.packageName, 0, 8)
            .firstOrNull { it.processName == context.packageName } ?: return false
        if (since > 0 && last.timestamp < since) return false
        return MoeLowMemoryKill.lowMemoryKill(last.reason, last.status, last.importance, last.description, generating)
    }

    /** 常驻 MoE（CPU）开始加载 / 已加载：写标记（加载与生成全程保留，卸载或换模型时清掉）。 */
    fun markResidentMoe(modelId: String) {
        prefs.edit().putString(KEY_RESIDENT_MOE, modelId).putLong(KEY_RESIDENT_MOE_AT, System.currentTimeMillis())
            .remove(KEY_RESIDENT_MOE_GEN).commit()
    }

    fun clearResidentMoe() {
        if (prefs.contains(KEY_RESIDENT_MOE) || prefs.contains(KEY_RESIDENT_MOE_GEN))
            prefs.edit().remove(KEY_RESIDENT_MOE).remove(KEY_RESIDENT_MOE_GEN).remove(KEY_RESIDENT_MOE_AT).commit()
    }

    /** 常驻 MoE 生成中（只在标记存在时写）。 */
    fun residentMoeGenerating(on: Boolean) {
        if (!prefs.contains(KEY_RESIDENT_MOE)) return
        prefs.edit().putBoolean(KEY_RESIDENT_MOE_GEN, on).commit()
    }

    /** 这个模型常驻时被低内存杀过：自动设置下不再整模型常驻（手动关「专家按需加载」仍常驻）。 */
    fun lowMemoryKilled(modelId: String): Boolean = prefs.getBoolean(LOWMEM_PREFIX + modelId, false)

    /** true once after a load crashed the app; that next load runs on CPU only. */
    fun takeSafeMode(): Boolean {
        if (!prefs.getBoolean(KEY_SAFE_MODE, false)) return false
        prefs.edit().remove(KEY_SAFE_MODE).commit()
        return true
    }

    private fun lastExitWasCrash(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 30) return true
        return runCatching {
            val am = context.getSystemService(android.app.ActivityManager::class.java)
            // 4.0.0 Beta5：只看主进程的退出原因（:imagegen 等子进程崩了不该把主进程的 GPU 关掉）
            val last = am.getHistoricalProcessExitReasons(context.packageName, 0, 8)
                .firstOrNull { it.processName == context.packageName } ?: return true
            last.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ||
                last.reason == android.app.ApplicationExitInfo.REASON_CRASH ||
                last.reason == android.app.ApplicationExitInfo.REASON_SIGNALED ||
                last.reason == android.app.ApplicationExitInfo.REASON_ANR
        }.getOrDefault(true)
    }

    fun arm(modelId: String, backend: Backend) {
        prefs.edit().putString(KEY_ARMED, key(modelId, backend)).commit()
    }

    fun disarm() { prefs.edit().remove(KEY_ARMED).commit() }

    fun crashed(modelId: String): Set<Backend> =
        Backend.entries.filter { prefs.getBoolean(BAD_PREFIX + key(modelId, it), false) }.toSet()

    /** an OpenCL (llama.cpp GPU) load hung on this device; GGUF defaults to CPU until retried. */
    val openClHung: Boolean get() = prefs.getBoolean(KEY_CL_HUNG, false)

    /** Written before the process restarts: remember the hang and which model to reload on CPU. */
    fun markOpenClHung(detail: String, reloadFile: String) {
        prefs.edit().remove(KEY_ARMED).putBoolean(KEY_CL_HUNG, true).putString(KEY_CL_HANG_DETAIL, detail)
            .putString(KEY_PENDING_CPU, reloadFile).commit()
    }

    /** The model to reload on CPU after a GPU hang restart (read once). */
    fun takePendingCpuReload(): String? {
        val f = prefs.getString(KEY_PENDING_CPU, null) ?: return null
        prefs.edit().remove(KEY_PENDING_CPU).commit()
        return f
    }

    /**
     * 「重新检测 GPU」：清掉崩溃后关闭 OpenCL 的记录，本进程重新允许 OpenCL。
     * 返回 true 表示本进程启动时已关闭过 OpenCL（原生库可能已按此初始化），需重启应用才完全生效。
     */
    fun retryGpu(): Boolean {
        val wasOff = openClDisabled
        prefs.edit().remove(KEY_NO_OPENCL).remove(KEY_CL_HUNG).remove(KEY_CL_HANG_DETAIL).commit()
        openClDisabled = false
        runCatching { android.system.Os.unsetenv("IRIS_NO_OPENCL") }
        return wasOff
    }

    fun forget(modelId: String) {
        val e = prefs.edit().remove(KEY_NO_OPENCL).remove(KEY_CL_HUNG).remove(KEY_CL_HANG_DETAIL)
        Backend.entries.forEach { e.remove(BAD_PREFIX + key(modelId, it)) }
        e.remove(LOWMEM_PREFIX + modelId)
        e.apply()
    }

    private fun key(modelId: String, b: Backend) = "${b.name}|$modelId"

    companion object {
        /** OpenCL kept off for this process after a CPU load crashed (see init). */
        @Volatile var openClDisabled = false
            private set
        private const val KEY_ARMED = "armed"
        private const val KEY_SAFE_MODE = "safe_mode"
        private const val KEY_NO_OPENCL = "no_opencl"
        private const val KEY_CL_HUNG = "opencl_hung"
        private const val KEY_CL_HANG_DETAIL = "opencl_hang_detail"
        private const val KEY_PENDING_CPU = "pending_cpu_reload"
        private const val BAD_PREFIX = "bad:"
        private const val KEY_RESIDENT_MOE = "resident_moe"
        private const val KEY_RESIDENT_MOE_AT = "resident_moe_at"
        private const val KEY_RESIDENT_MOE_GEN = "resident_moe_gen"
        private const val LOWMEM_PREFIX = "lowmem:"
    }
}

/** Helper for the UI: the options of a model, plus whether a backend crashed before. */
fun LocalModel.backendOptions(env: BackendEnvironment, engine: String? = null): List<BackendOption> =
    BackendCapabilities.options(format, fileName, env, engine)

/**
 * which GPU API llama.cpp uses. Qualcomm (Adreno) stays on OpenCL, where llama.cpp has hand-tuned
 * kernels; other SoCs (MediaTek / Exynos / Tensor: Mali, Immortalis, Xclipse) use Vulkan. The native
 * side applies the same rule (GGML_DISABLE_VULKAN before the backend registry starts, iris_engine.cpp).
 */
object GpuPolicy {
    val qualcomm: Boolean by lazy {
        if (android.os.Build.VERSION.SDK_INT < 31) return@lazy android.os.Build.HARDWARE.lowercase().startsWith("qcom")
        val m = android.os.Build.SOC_MANUFACTURER.lowercase()
        m.contains("qualcomm") || m == "qti"
    }

    fun vulkanGguf(): Boolean = !BackendCrashMemory.openClDisabled && !qualcomm &&
        listOf("/system/lib64/libvulkan.so", "/vendor/lib64/libvulkan.so").any { java.io.File(it).exists() }

    fun ggufGpuDetail(env: BackendEnvironment): String =
        if (env.hasVulkan) I18n.s(R.string.engine_vk236)
        else I18n.s(R.string.engine_4abf01)
}
