package com.iris.localai.testutil

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Minimal HTTP/1.1 test server with the subset of the com.sun.net.httpserver API the tests use.
 * The JDK's jdk.httpserver module is not on the Android unit-test compile classpath (android.jar),
 * so tests that used it did not compile under Gradle. One request per connection (Connection: close);
 * a response length of 0 streams until the handler closes the body, -1 sends no body.
 */
class MiniHttpServer private constructor(private val socket: ServerSocket) {
    class Headers {
        private val map = LinkedHashMap<String, MutableList<String>>()
        fun add(k: String, v: String) { map.getOrPut(k.lowercase()) { mutableListOf() }.add(v) }
        fun getFirst(k: String): String? = map[k.lowercase()]?.firstOrNull()
        internal fun lines(): List<String> = map.flatMap { (k, vs) -> vs.map { "$k: $it" } }
    }

    class Exchange internal constructor(private val sock: Socket, val requestMethod: String,
                                        val requestHeaders: Headers, val requestBody: InputStream) {
        val responseHeaders = Headers()
        private val raw: OutputStream = sock.getOutputStream()
        private var sent = false
        val responseBody: OutputStream = object : OutputStream() {
            override fun write(b: Int) = raw.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = raw.write(b, off, len)
            override fun flush() = raw.flush()
            override fun close() { runCatching { raw.flush() }; runCatching { sock.close() } }
        }
        fun sendResponseHeaders(code: Int, length: Long) {
            check(!sent); sent = true
            val sb = StringBuilder("HTTP/1.1 $code X\r\n")
            responseHeaders.lines().forEach { sb.append(it).append("\r\n") }
            when {
                length > 0 -> sb.append("content-length: $length\r\n")
                length < 0 -> sb.append("content-length: 0\r\n")
            }
            sb.append("connection: close\r\n\r\n")
            raw.write(sb.toString().toByteArray(Charsets.ISO_8859_1)); raw.flush()
        }
        fun close() = responseBody.close()
    }

    private val contexts = LinkedHashMap<String, (Exchange) -> Unit>()
    var executor: ExecutorService? = null
    val address: InetSocketAddress get() = InetSocketAddress(socket.inetAddress, socket.localPort)
    @Volatile private var running = false

    fun createContext(path: String, handler: (Exchange) -> Unit) { contexts[path] = handler }

    fun start() {
        running = true
        val pool = executor ?: Executors.newCachedThreadPool().also { executor = it }
        Thread {
            while (running) {
                val s = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute { handle(s) }
            }
        }.apply { isDaemon = true }.start()
    }

    fun stop(@Suppress("UNUSED_PARAMETER") delay: Int) {
        running = false; runCatching { socket.close() }; executor?.shutdownNow()
    }

    private fun handle(s: Socket) {
        try {
            val inp = BufferedInputStream(s.getInputStream())
            val line = readLine(inp) ?: return s.close()
            val parts = line.split(" ")
            val headers = Headers()
            while (true) {
                val h = readLine(inp) ?: break
                if (h.isEmpty()) break
                val i = h.indexOf(':'); if (i > 0) headers.add(h.substring(0, i).trim(), h.substring(i + 1).trim())
            }
            val len = headers.getFirst("Content-Length")?.toIntOrNull() ?: 0
            val body = ByteArray(len); var off = 0
            while (off < len) { val n = inp.read(body, off, len - off); if (n < 0) break; off += n }
            val path = parts.getOrElse(1) { "/" }.substringBefore('?')
            val handler = contexts.entries.filter { path.startsWith(it.key) }.maxByOrNull { it.key.length }?.value
            val ex = Exchange(s, parts[0], headers, ByteArrayInputStream(body, 0, off))
            if (handler == null) { ex.sendResponseHeaders(404, -1); ex.close() } else handler(ex)
        } catch (_: Exception) { runCatching { s.close() } }
    }

    private fun readLine(inp: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = inp.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
    }

    companion object {
        fun create(addr: InetSocketAddress, @Suppress("UNUSED_PARAMETER") backlog: Int) =
            MiniHttpServer(ServerSocket(addr.port, 50, addr.address))
    }
}
