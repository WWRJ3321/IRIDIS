@file:Suppress("unused", "FunctionName")

package com.mobiinfer.demo

/**
 * JNI 外壳：MobiInfer（上海交通大学 IPADS，Apache-2.0 + 商用附加条款）的 libmobiinfer.so 按类名
 * com.mobiinfer.demo.LlamaEngine 导出 JNI 方法，所以这里保留同名类，只声明 IRIDIS 用到的几个。
 * 签名与其 LlamaEngine.kt（v0.5.16.1）一致。原生库由 [com.iris.localai.engine.mobi.MobiRuntime] 运行时加载。
 */
external fun nativeSetFilesDir(filesDir: String)

class LlamaEngine {
    external fun init(nativeLibDir: String, allowHtp: Boolean, probePath: String)
    external fun nativeGetActiveBackend(): String
    external fun nativeGetBackendDescription(): String
    external fun load(modelPath: String, expertsPath: String?, memoryBudgetMb: Int, contextSize: Int): Int
    external fun setElasticResizeEnabledNative(enabled: Boolean)
    external fun setEnableThinkingNative(enable: Boolean)
    external fun setSamplingTemperatureNative(temp: Float)
    external fun prepare(): Int
    external fun lastErrorNative(): String
    external fun processSystemPrompt(systemPrompt: String): Int
    external fun processUserPrompt(userPrompt: String, predictLength: Int): Int
    external fun generateNextToken(): String?
    external fun restoreHistory(roles: Array<String>, texts: Array<String>, imageCounts: IntArray, images: Array<ByteArray>): Int
    external fun readPerformanceStatsNative(): DoubleArray
    external fun fullReset()
    external fun nativeCancelGeneration()
    external fun unload()
    external fun nativeMoeStats(): String
    external fun nativeSetCacheDir(cacheDir: String)

    /** 原生代码按名字回调（预填进度），没有也不影响。 */
    private fun onPrefillProgressFromNative(processed: Int, total: Int, cache: Int, timeMs: Long) {
        progress?.invoke(processed, total)
    }

    @Volatile var progress: ((Int, Int) -> Unit)? = null
}
