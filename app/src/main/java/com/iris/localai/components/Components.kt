package com.iris.localai.components

import android.content.Context
import android.os.Build
import android.util.Log
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.DownloadSources
import com.iris.localai.engine.NpuIds
import com.iris.localai.engine.llama.LlamaHtpRules
import com.iris.localai.util.io.HttpDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream

/**
 * 4.0.0（RJ 12-20）：安装包瘦身——三个大引擎不再打进 APK，用到时从仓库的 components 分支下载（.gz），
 * 校验压缩包和解压后的 SHA-256 都对上才加载。国内连不上 GitHub 时走 [DownloadSources.GH_MIRRORS]。
 *
 *  - LITERT：LiteRT-LM 引擎（liblitertlm_jni.so）。先 System.load，LiteRT 自己的 NativeLibraryLoader
 *    用 nativeCheckLoaded 判断已加载就不再 loadLibrary。
 *  - VOICE：sherpa-onnx（语音识别、说话检测、朗读）。APK 里留一个几 KB 的占位 libsherpa-onnx-jni.so，
 *    sherpa 的类静态初始化 loadLibrary 照常成功；真库另名 libsherpa-onnx-real.so 用 System.load 加载，
 *    JNI 方法按符号在本 App 加载的库里找到。
 *  - NPU：骁龙 Hexagon 版 llama（只下本机芯片那一代的 skel）。
 */
object Components {
    private const val TAG = "Components"
    /** 仓库里放组件的分支（RJ 12-20 同意推这个分支）。 */
    const val BRANCH = "components-4.0.1" // 4.0.0 Beta2：LiteRT-LM 0.21.0（旧分支 components-4.0 留给 Beta1）
    const val BASE = "https://raw.githubusercontent.com/WWRJ3321/IRIDIS/$BRANCH/components/"
    /**
     * 4.0.0 Beta5（#42，RJ 12-23）：组件改放 GitHub Release 附件（比 raw 分支稳），先试 Release，
     * 再试 Release 的镜像，最后退回原来的分支地址。Release 里的文件名就是「文件名.gz」。
     */
    const val RELEASE_TAG = "components-r1"
    const val RELEASE_BASE = "https://github.com/WWRJ3321/IRIDIS/releases/download/$RELEASE_TAG/"
    const val RELEASE_PAGE = "https://github.com/WWRJ3321/IRIDIS/releases/tag/$RELEASE_TAG"

    data class CFile(val name: String, val gzSize: Long, val gzSha: String, val size: Long, val sha: String)

    enum class Id(val dir: String) { LITERT("litert"), VOICE("voice"), NPU("npu"), COMPAT("llama-compat") }

    data class Spec(val id: Id, val version: String, val files: List<CFile>) {
        val downloadBytes: Long get() = files.sumOf { it.gzSize }
        val installedBytes: Long get() = files.sumOf { it.size }
        fun url(f: CFile) = BASE + id.dir + "/" + f.name + ".gz"
        fun releaseUrl(f: CFile) = RELEASE_BASE + f.name + ".gz"
        /** 下载顺序：Release → Release 镜像 → 分支（兼容库只在 Release 里）。Pure. */
        fun urls(f: CFile): List<String> =
            DownloadSources.githubUrls(releaseUrl(f)) + (if (id == Id.COMPAT) emptyList() else DownloadSources.githubUrls(url(f)))
    }

    // 4.0.0 Beta2：LiteRT-LM 0.21.0。JNI 依赖 libLiteRt.so（先加载）；GPU 加速器按名字 dlopen，预先加载就能找到。
    val LITERT_RT_FILE = CFile("libLiteRt.so", 3733484L, "b7cb0e800423ac70f977fb8fcf70afa2d057b923992ebc8579364897fea392da", 8660792L, "266fee9eb93ff340dd92eda0c8f032683653bef89a8c6c47b22b17711ba67e52")
    val LITERT_GPU_FILE = CFile("libLiteRtClGlAccelerator.so", 1999268L, "1b4f3289e6b85926d98a68ceb2d298a010cc750f41d86572076b4e6bd2913a63", 4218336L, "3e16a192adf3388686c116f2923e2122d872ca118693e1bab47f52df067d7b4b")
    val LITERT_FILE = CFile("liblitertlm_jni.so", 4629895L, "d75d6d42f874f5215db60f1f1ca4f62d5e0aa3ac389565e3cd135648efa9a987", 10005600L, "4180e9a025a2e527d0fa4e3f81a43127e6b3645e4e3f2bd591e0c2efc368d189")
    val VOICE_FILE = CFile("libsherpa-onnx-real.so", 8969255L, "ff3d87223bbe0709247194645aa689071a120675102c8c0401aec8d057004882", 24169352L, "b4a53d915c19cb6d09b1cdc9a8084be54419b647aab9097ffdfb46f30c3c4dd8")
    val NPU_FILES = listOf(
        CFile("libiris_lhtp.so", 2972203L, "27556d147a427260edc08bb52ceeb53feba3a1d3241b9943c95f08f446121825", 7784344L, "dbc0bd6107b85f674b362a2191c63ac72f9dd5b7a50efac0c2cb989067f76d26"),
        CFile("libiris-hexagon.so", 459025L, "0e5f761767804f6cf450deb74448b9fdd5d1f2cc7d2348cf87f003fe3ca9a945", 1454793L, "5575076a47f85c158a384841e1057a7c6f4cb91fa5e299f57ae860780b9b72aa"),
        CFile("libiris-htp-v73.so", 1162353L, "dab4da7d3911500971e72fd82c0f8228f3ab185f5d8bfcc2e9c356d74e3f761a", 2005096L, "4996f34fd984bdd419a839bc118178165b28b70e8b3c599de361e469ff5b601d"),
        CFile("libiris-htp-v75.so", 1167465L, "2b6c682e8f2b7622c4fd357cf2cb7c964ee2deab1d2b425f6c88884d9d091300", 2009512L, "0cbce8c74b7748a88b91c15a254aab66e9bf67aa8786e162411cae3786533f99"),
        CFile("libiris-htp-v79.so", 1159106L, "0ab615030b225027e9dc5097b7a62df8f4685f5c681134a652bbe85b26c05d34", 2001480L, "2f6f1de3575e883bc565fedec5989e2e70d276a23ad1319e11f0866f2ad6d145"),
        CFile("libiris-htp-v81.so", 1173098L, "fa08dc25a1d260a813456020d2fd23f384062e001788f05eb13a725840eeeb40", 2029864L, "7971b041a62d9a878aa225f5aa5c9c55ed94bbef8cd65afbf7f08cf9004d5cf8"),
        CFile("libiris-htp-v85.so", 1173103L, "8958f4afaa29e92500383da037e241db448ce4508b10acf11db4d091b39aca14", 2029864L, "658a55a728559655c16a6a51004e6d12ba4a7aaaf2653ac2c76af7b12418624e"),
    )

    val LITERT = Spec(Id.LITERT, "0.21.0", listOf(LITERT_RT_FILE, LITERT_GPU_FILE, LITERT_FILE))
    val VOICE = Spec(Id.VOICE, "1.13.8", listOf(VOICE_FILE))

    /**
     * 4.0.0 Beta5（#41）：没有 i8mm 的老芯片（天玑 8100、骁龙 855–888 等）用的 GGUF 兼容引擎。
     * 以前要另装 legacy 安装包（2.5.0 之后没再发过）；现在作为组件下载，System.load 加载。
     * 第 3 包起用 CI（native-compat.yml）重编的 b13171（与主引擎同一份 llama.cpp 88405c1 与补丁，含 MiniCPM5 / LCO），
     * armv8.2-a+dotprod+fp16、无 KleidiAI；JNI 导出与主库一致（34 个）。
     */
    val COMPAT_FILE = CFile("libiris_llama_compat.so", 12181147L, "a11756bbd422ab7a788705599543db8a13aaf37eef82635352eb00bb7523f8e7", 38146809L, "779043a3358eea7df26b6f6aead9b403a6fad5c2904da6d4f6cd3c7f7b8dbb87")
    val COMPAT = Spec(Id.COMPAT, "b13171", listOf(COMPAT_FILE))

    /** 本机要不要兼容引擎（CPU 没 i8mm 但有 dotprod + fp16）。 */
    val needsCompat: Boolean by lazy {
        runCatching { com.iris.localai.engine.llama.CpuFeatures.llamaLibrary() == com.iris.localai.engine.llama.CpuFeatures.LIB_COMPAT }.getOrDefault(false)
    }

    /** 本机芯片要的 NPU 文件（JNI + host + 这一代的 skel）；不支持的芯片返回 null。Pure. */
    fun npuSpec(arch: Int?): Spec? {
        val a = arch?.takeIf { it in LlamaHtpRules.ARCHS } ?: return null
        val names = LlamaHtpRules.files(a).toSet()
        return Spec(Id.NPU, "v$a", NPU_FILES.filter { it.name in names })
    }

    val hexagonArch: Int? by lazy { runCatching { NpuIds.hexagonArch(Build.SOC_MANUFACTURER, Build.SOC_MODEL) }.getOrNull() }

    /** 本机能用的组件（NPU 只在支持的骁龙上出现）。 */
    fun all(): List<Spec> = listOfNotNull(COMPAT.takeIf { needsCompat }, LITERT, npuSpec(hexagonArch), VOICE)

    /** 组件页列出的（RJ 12-23「老芯片适配不放这吗」）：兼容引擎总是列出，新芯片上标「本机不需要」、不给下载。 */
    fun listed(): List<Spec> = listOfNotNull(COMPAT, LITERT, npuSpec(hexagonArch), VOICE)

    fun spec(id: Id): Spec? = when (id) { Id.LITERT -> LITERT; Id.VOICE -> VOICE; Id.NPU -> npuSpec(hexagonArch); Id.COMPAT -> COMPAT }

    fun dir(context: Context, s: Spec): File = File(context.filesDir, "components/${s.id.dir}-${s.version}")
    fun file(context: Context, s: Spec, name: String): File = File(dir(context, s), name)

    /** 装好了：标记在、每个文件大小对。 */
    fun installed(context: Context, s: Spec): Boolean {
        val d = dir(context, s)
        return File(d, ".ok").isFile && s.files.all { File(d, it.name).length() == it.size }
    }

    fun installed(context: Context, id: Id): Boolean = spec(id)?.let { installed(context, it) } ?: false

    /** 4.0.0 Beta2：装着旧版本（目录名版本不同、有 .ok）、新版还没装——要提示更新。 */
    fun outdated(context: Context, s: Spec): Boolean =
        !installed(context, s) && (File(context.filesDir, "components").listFiles()?.any {
            it.isDirectory && it.name.startsWith(s.id.dir + "-") && it.name != "${s.id.dir}-${s.version}" && File(it, ".ok").isFile
        } ?: false)

    /** 有更新的组件（开屏后提示一次用）。 */
    fun outdatedAll(context: Context): List<Spec> = all().filter { outdated(context, it) }

    /** 纯判断（单测）：目录名是不是这个组件的旧版本。 */
    fun isOldDir(name: String, s: Spec): Boolean = name.startsWith(s.id.dir + "-") && name != "${s.id.dir}-${s.version}"

    sealed interface State {
        data object Idle : State
        data class Downloading(val fraction: Float) : State
        data class Failed(val message: String) : State
    }

    private val states = Id.values().associateWith { MutableStateFlow<State>(State.Idle) }
    fun state(id: Id): StateFlow<State> = states.getValue(id).asStateFlow()

    /** 下载、校验、解压。成功返回 null，失败返回原因。 */
    suspend fun install(context: Context, s: Spec): String? = withContext(Dispatchers.IO) {
        val st = states.getValue(s.id)
        if (installed(context, s)) { st.value = State.Idle; return@withContext null }
        val d = dir(context, s)
        d.mkdirs()
        val total = s.downloadBytes.coerceAtLeast(1L)
        var done = 0L
        st.value = State.Downloading(0f)
        try {
            for (f in s.files) {
                val out = File(d, f.name)
                if (out.length() == f.size) { done += f.gzSize; continue }
                val gz = File(d, f.name + ".gz")
                var last: Throwable? = null
                for (u in s.urls(f)) {
                    try {
                        HttpDownload.fetchOnce(u, gz, f.gzSize, f.gzSha) { b -> st.value = State.Downloading(((done + b).toFloat() / total).coerceIn(0f, 1f)) }
                        last = null; break
                    } catch (t: Throwable) {
                        if (t is kotlinx.coroutines.CancellationException) throw t
                        last = t; Log.w(TAG, "${f.name} from $u failed: ${t.message}")
                    }
                }
                last?.let { throw it }
                val tmp = File(d, f.name + ".tmp")
                GZIPInputStream(gz.inputStream().buffered()).use { ins -> tmp.outputStream().use { ins.copyTo(it, 1 shl 20) } }
                if (tmp.length() != f.size) { tmp.delete(); throw IOException("${f.name} 解压后大小不对") }
                val sha = HttpDownload.sha256Of(tmp)
                if (!sha.equals(f.sha, true)) { tmp.delete(); throw IOException("${f.name} 校验失败") }
                if (!tmp.renameTo(out)) throw IOException("${f.name} 无法保存")
                gz.delete()
                done += f.gzSize
            }
            File(d, ".ok").writeText(s.version)
            // 新版校验通过后才删旧版（4.0.0 Beta2：之前是开始下载前就删）
            File(context.filesDir, "components").listFiles()?.filter { it.name.startsWith(s.id.dir + "-") && it != d }?.forEach { it.deleteRecursively() }
            st.value = State.Idle
            null
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) { st.value = State.Idle; throw t }
            val msg = t.message ?: t.javaClass.simpleName
            st.value = State.Failed(msg)
            msg
        }
    }

    /**
     * 4.0.0 Beta3（RJ 12-21「点更新之后好像没有更新」）：下载放在 App 级的后台作用域里。
     * 之前用的是弹窗 / 组件页自己的 scope：点完一离开主页或组件页，下载就被取消了。
     */
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    fun installAsync(context: Context, s: Spec, onDone: (String?) -> Unit = {}) {
        val app = context.applicationContext
        if (states.getValue(s.id).value is State.Downloading) return
        bg.launch {
            val err = runCatching { install(app, s) }.getOrElse { it.message ?: "error" }
            withContext(Dispatchers.Main) { onDone(err) }
        }
    }

    fun remove(context: Context, s: Spec) {
        dir(context, s).deleteRecursively()
        states.getValue(s.id).value = State.Idle
    }

    // ---- 加载 ----

    @Volatile private var litertLoaded = false
    @Volatile private var voiceLoaded = false

    /** 用 LiteRT-LM 前调用。null = 可以用；否则是给用户看的原因。 */
    @Synchronized
    fun ensureLiteRt(context: Context): String? {
        if (litertLoaded) return null
        if (!installed(context, LITERT)) { askMissing(Id.LITERT); return MISSING_LITERT }
        return runCatching {
            System.load(file(context, LITERT, LITERT_RT_FILE.name).absolutePath)
            // GPU 加速器可选：加载失败只是用不了 GPU
            runCatching { System.load(file(context, LITERT, LITERT_GPU_FILE.name).absolutePath) }.onFailure { Log.w(TAG, "LiteRT GPU accelerator: ${it.message}") }
            System.load(file(context, LITERT, LITERT_FILE.name).absolutePath); litertLoaded = true; null
        }
            .getOrElse { "LiteRT-LM 组件加载失败：${it.message}" }
    }

    /** 用语音（识别 / 说话检测 / 朗读）前调用。 */
    @Synchronized
    fun ensureVoice(context: Context): String? {
        if (voiceLoaded) return null
        if (!installed(context, VOICE)) { askMissing(Id.VOICE); return MISSING_VOICE }
        return runCatching { System.load(file(context, VOICE, VOICE_FILE.name).absolutePath); voiceLoaded = true; null }
            .getOrElse { "语音组件加载失败：${it.message}" }
    }

    /** 老芯片：先看安装包里有没有（旧 legacy 包），没有就加载下载的兼容引擎组件。null = 加载好了。 */
    @Synchronized
    fun loadCompat(context: Context?): String? {
        compatMissing = false
        if (runCatching { System.loadLibrary(com.iris.localai.engine.llama.CpuFeatures.LIB_COMPAT) }.isSuccess) return null
        val ctx = context ?: return MISSING_COMPAT.also { compatMissing = true }
        if (!installed(ctx, COMPAT)) return MISSING_COMPAT.also { compatMissing = true } // 弹窗只在真正要加载 GGUF 时问（LlamaEngine），开屏的检查不打扰
        return runCatching { System.load(file(ctx, COMPAT, COMPAT_FILE.name).absolutePath); null }
            .getOrElse { "兼容引擎组件加载失败：${it.message}" }
    }

    /** 4000049：上次 [loadCompat] 是因为兼容引擎组件没下载而失败。调用方据此弹下载窗，不再比较提示文字。 */
    @Volatile var compatMissing = false
        private set

    // ---- 从本地文件导入（#42：下载不顺时，在电脑上从 Release 页下好 .gz 再导入）----

    /** 本机可能用到的全部文件（含所有 NPU 代际）。 */
    fun known(): List<Pair<Spec, CFile>> =
        (listOf(COMPAT, LITERT, VOICE) + listOfNotNull(npuSpec(hexagonArch))).flatMap { s -> s.files.map { s to it } }

    /** 按 SHA-256 认文件：压缩包（true）或解压后的 .so（false）。Pure. */
    fun match(sha: String, size: Long, list: List<Pair<Spec, CFile>> = known()): Triple<Spec, CFile, Boolean>? {
        list.firstOrNull { it.second.gzSha.equals(sha, true) && it.second.gzSize == size }?.let { return Triple(it.first, it.second, true) }
        list.firstOrNull { it.second.sha.equals(sha, true) && it.second.size == size }?.let { return Triple(it.first, it.second, false) }
        return null
    }

    /**
     * 导入一个文件（已拷到 [tmp]）：认得就放进对应组件目录，组件文件齐了写 .ok。
     * 返回认出的组件；认不出返回 null（调用方提示「不是 IRIDIS 组件文件」）。
     */
    suspend fun importFile(context: Context, tmp: File): Spec? {
        val m = match(HttpDownload.sha256Of(tmp), tmp.length()) ?: return null
        val (s, f, gz) = m
        val d = dir(context, s); d.mkdirs()
        val out = File(d, f.name)
        val part = File(d, f.name + ".tmp")
        if (gz) GZIPInputStream(tmp.inputStream().buffered()).use { ins -> part.outputStream().use { ins.copyTo(it, 1 shl 20) } }
        else tmp.inputStream().use { ins -> part.outputStream().use { ins.copyTo(it, 1 shl 20) } }
        if (part.length() != f.size || !HttpDownload.sha256Of(part).equals(f.sha, true)) { part.delete(); throw IOException("${f.name} 校验失败") }
        out.delete(); if (!part.renameTo(out)) throw IOException("${f.name} 无法保存")
        if (s.files.all { File(d, it.name).length() == it.size }) {
            File(d, ".ok").writeText(s.version)
            File(context.filesDir, "components").listFiles()?.filter { it.name.startsWith(s.id.dir + "-") && it != d }?.forEach { it.deleteRecursively() }
        }
        states.getValue(s.id).value = State.Idle
        return s
    }

    // 4000049：缺组件提示按界面语言取（4.0 退回成了写死中文）
    val MISSING_COMPAT: String get() = I18n.s(R.string.b710_miss_compat)
    val MISSING_LITERT: String get() = I18n.s(R.string.b710_miss_litert)
    val MISSING_VOICE: String get() = I18n.s(R.string.b710_miss_voice)
    val MISSING_NPU: String get() = I18n.s(R.string.b710_miss_npu)

    /**
     * 4.0.0 Beta3（RJ 12-20 14:06「缺组件时能不能弹窗一键下载」）：缺组件时记一下，主页弹「要下载 XX 吗」，点下载就装。
     * 正在下载的不再问；同一个组件这次打开 App 只问一次（点「以后再说」后不再追着问，报错里仍写去哪下）。
     */
    private val _missing = MutableStateFlow<Id?>(null)
    val missing: StateFlow<Id?> = _missing.asStateFlow()
    private val dismissed = java.util.Collections.synchronizedSet(mutableSetOf<Id>())
    fun askMissing(id: Id) {
        if (MissingRules.shouldAsk(id in dismissed, states.getValue(id).value is State.Downloading)) _missing.value = id
    }
    fun answeredMissing(id: Id, later: Boolean) { if (later) dismissed += id; if (_missing.value == id) _missing.value = null }

    /** 抛给调用方的「缺组件」错误，界面可以据此给出去下载的按钮。 */
    class Missing(val id: Id, msg: String) : IllegalStateException(msg)
}

/** 纯判断（单测）：缺组件时弹不弹窗。 */
object MissingRules {
    fun shouldAsk(dismissedThisRun: Boolean, downloading: Boolean): Boolean = !dismissedThisRun && !downloading
}
