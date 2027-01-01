package com.iris.localai.agent.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.iris.localai.ui.markdown.ThreeAssets
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 4.0.1 第2包：试运行用的网页窗口。每次新建一个、不显示、不共用内置浏览器的 cookie，跑完就销毁。
 * 只能读工作区里这个页面所在的文件；不出网（外部地址一律拦下并记成报错，内置的 three.js 除外）；不开文件访问、不给 JS 桥。
 */
class WebPreview(context: Context) : PagePreview {
    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    @SuppressLint("SetJavaScriptEnabled")
    override fun check(entry: File, root: File): PreviewReport {
        check(Looper.myLooper() != Looper.getMainLooper()) { "preview runs off the main thread" }
        val rootC = root.canonicalFile
        val rel = entry.canonicalFile.relativeTo(rootC).invariantSeparatorsPath
        val errors: MutableList<String> = Collections.synchronizedList(ArrayList())
        val finished = CountDownLatch(1)
        val title = AtomicReference("")
        val ref = AtomicReference<WebView?>()
        main.post {
            try {
                val w = WebView(ctx)
                ref.set(w)
                w.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mediaPlaybackRequiresUserGesture = true
                }
                val wSpec = View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY)
                val hSpec = View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY)
                w.measure(wSpec, hSpec); w.layout(0, 0, WIDTH, HEIGHT)
                w.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) errors += WebVerify.errorLine(m.message(), m.lineNumber(), m.sourceId())
                        return true
                    }
                }
                w.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse = serve(request, rootC, errors)
                    override fun onPageFinished(view: WebView, url: String?) { title.set(view.title.orEmpty()); finished.countDown() }
                }
                w.loadUrl("https://${WebVerify.HOST}/" + rel.split('/').joinToString("/") { android.net.Uri.encode(it) })
            } catch (t: Throwable) {
                errors += "试运行窗口打不开：${t.message ?: t.javaClass.simpleName}"
                finished.countDown()
            }
        }
        val loaded = finished.await(LOAD_S, TimeUnit.SECONDS)
        if (!loaded) errors += "页面 $LOAD_S 秒内没加载完（可能卡死或死循环）"
        else Thread.sleep(RUN_MS) // 让定时器、动画、首帧的脚本跑一会儿
        main.post { ref.getAndSet(null)?.let { runCatching { it.stopLoading(); it.destroy() } } }
        return PreviewReport(loaded, WebVerify.clean(errors.toList()), title.get())
    }

    private fun serve(request: WebResourceRequest, root: File, errors: MutableList<String>): WebResourceResponse {
        val url = request.url
        val s = url.toString()
        ThreeAssets.assetFor(s)?.let { asset ->
            return runCatching { WebResourceResponse(ThreeAssets.MIME, "utf-8", 200, "OK", ThreeAssets.HEADERS, ThreeAssets.open(asset) { ctx.assets.open(it) }) }
                .getOrElse { empty(404) }
        }
        if (url.host != WebVerify.HOST) {
            if (s.startsWith("http", ignoreCase = true)) errors += "离线试运行拦下了外部资源：${s.take(120)}（手机上预览同样拿不到，请改成本地文件或内联）"
            return empty(403)
        }
        val path = url.path.orEmpty().trimStart('/')
        if (path == "favicon.ico") return empty(404)
        val f = runCatching { File(root, path).canonicalFile }.getOrNull()
        if (f == null || !f.path.startsWith(root.path + File.separator) || !f.isFile) {
            errors += "找不到文件：$path"
            return empty(404)
        }
        return WebResourceResponse(mime(f.name), "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), FileInputStream(f))
    }

    private fun empty(code: Int) = WebResourceResponse("text/plain", "utf-8", code, if (code == 404) "Not Found" else "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private fun mime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "text/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "wasm" -> "application/wasm"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ttf" -> "font/ttf"
        "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 2160
        const val LOAD_S = 8L
        const val RUN_MS = 2500L
    }
}
