package com.iris.localai.engine.mobi

import android.content.Context
import android.util.Log
import com.iris.localai.util.io.HttpDownload
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * MobiInfer 引擎库：不进 IRIDIS 安装包，第一次用时从其官方 GitHub Release 下载安装包（固定版本 + SHA-256），
 * 取出 lib/arm64-v8a 里需要的 .so 放到 filesDir/mobi，再按依赖顺序 System.load。
 * 它和 GenieX 都带 libllama.so（同名），一个进程只能载一套：已载 GenieX 时要求重启 App。
 */
object MobiRuntime {
    const val VERSION = "0.5.16.1"
    const val APK_URL = "https://github.com/IPADS-SAI/Mobiinfer-Android/releases/download/v0.5.16.1/MobiInfer-Android-v0.5.16.1.apk"
    const val APK_BYTES = 59_230_350L
    const val APK_SHA256 = "b7ac688e9fa6844b9f130fe4d464f2f5796acc9324250ae0fbf84fbd446b5574"

    /** System.load 顺序（被依赖的在前）。 */
    val LOAD_ORDER = listOf(
        "libomp.so", "libggml-base.so", "libggml-cpu.so", "libggml-vulkan.so", "libggml-hexagon.so",
        "libggml.so", "libllama.so", "libllama-common.so", "libmtmd.so", "libomni.so", "libmobiinfer.so",
    )
    /** 只解出不加载：CPU 变体、KleidiAI、DSP 端 skel（ADSP_LIBRARY_PATH 指到这个目录）。 */
    val EXTRA = listOf("libggml-cpu-v86.so", "libkleidiai.so") +
        listOf(73, 75, 79, 81, 85).map { "libggml-htp-v$it.so" }
    val FILES: List<String> get() = LOAD_ORDER + EXTRA

    private const val TAG = "MobiRuntime"
    private const val MARKER = ".installed-$VERSION"
    private val lock = Any()
    @Volatile private var loaded = false
    @Volatile var engine: com.mobiinfer.demo.LlamaEngine? = null
        private set

    fun dir(context: Context): File = File(context.filesDir, "mobi")

    fun installed(context: Context): Boolean = File(dir(context), MARKER).isFile && FILES.all { File(dir(context), it).isFile }

    /** 下载并解出引擎库（约 59 MB 下载，解出约 85 MB）。[onProgress] 0..1。 */
    suspend fun install(context: Context, onProgress: (Float) -> Unit) {
        if (installed(context)) return
        val d = dir(context).apply { mkdirs() }
        val apk = File(context.cacheDir, "mobiinfer-$VERSION.apk")
        if (!(apk.isFile && apk.length() == APK_BYTES && HttpDownload.sha256Of(apk) == APK_SHA256)) {
            apk.delete()
            HttpDownload.fetchOnce(APK_URL, apk, APK_BYTES, APK_SHA256) { got -> onProgress((got.toFloat() / APK_BYTES).coerceIn(0f, 1f)) }
        }
        ZipFile(apk).use { zip ->
            for (name in FILES) {
                val e = zip.getEntry("lib/arm64-v8a/$name") ?: throw IOException("MobiInfer 安装包缺少 $name")
                val tmp = File(d, "$name.tmp")
                zip.getInputStream(e).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                if (!tmp.renameTo(File(d, name))) throw IOException("写入 $name 失败")
            }
        }
        File(d, MARKER).writeText(VERSION)
        apk.delete()
    }

    /** 本进程里别处来的 libllama.so（GenieX 的）。 */
    private fun foreignLlama(d: File): String? = runCatching {
        File("/proc/self/maps").useLines { lines ->
            lines.map { it.substringAfterLast(' ') }.firstOrNull { it.endsWith("/libllama.so") && !it.startsWith(d.absolutePath) }
        }
    }.getOrNull()

    /** true = MobiInfer 的 libllama.so 已在本进程（GenieX 加载前要检查）。 */
    fun inProcess(): Boolean = loaded

    /** 加载引擎库并 init（一次）。失败抛 IllegalStateException（中文）。 */
    fun ensureLoaded(context: Context): com.mobiinfer.demo.LlamaEngine = synchronized(lock) {
        engine?.let { return it }
        val d = dir(context)
        if (!installed(context)) throw IllegalStateException("MobiInfer 引擎库未安装")
        foreignLlama(d)?.let { throw IllegalStateException("本次已加载过 GenieX 引擎（同名库冲突）。请彻底退出 IRIDIS 再打开，然后先加载 MobiInfer 模型") }
        for (name in LOAD_ORDER) {
            try { System.load(File(d, name).absolutePath) } catch (t: Throwable) {
                throw IllegalStateException("加载 MobiInfer 库 $name 失败：${t.message ?: t.javaClass.simpleName}", t)
            }
        }
        loaded = true
        com.mobiinfer.demo.nativeSetFilesDir(context.filesDir.absolutePath)
        val e = com.mobiinfer.demo.LlamaEngine()
        runCatching { e.nativeSetCacheDir(context.cacheDir.absolutePath) }
        // 崩溃标记：上次 NPU 初始化把进程带崩了，这次只用 GPU/CPU。
        val probe = File(d, "htp-probe")
        val allowHtp = !probe.exists()
        e.init(d.absolutePath, allowHtp, probe.absolutePath)
        Log.i(TAG, "MobiInfer $VERSION loaded, htp=$allowHtp, backend=${runCatching { e.nativeGetActiveBackend() }.getOrNull()}")
        engine = e
        e
    }
}
