package com.iris.localai.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/** 3.3.4：HttpServer 在读请求体之前先鉴权；/health 与 OPTIONS 不鉴权。 */
class V334ServerAuditTest {

    private fun withServer(handler: suspend (HttpRequest, HttpResponder) -> Unit, key: String, block: (Int) -> Unit) {
        var lastError: Exception? = null
        repeat(5) {
            val port = 20000 + (Math.random() * 20000).toInt()
            val server = HttpServer(InetAddress.getLoopbackAddress(), port, handler)
            server.authorize = { r -> ApiAuth.check(key, r.headers) }
            try { server.start() } catch (e: java.io.IOException) { lastError = e; return@repeat }
            try { block(port) } finally { server.stop() }
            return
        }
        throw AssertionError("no free port", lastError)
    }

    private fun request(port: Int, raw: String): String {
        val s = Socket().apply {
            connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 2000)
            soTimeout = 5000
        }
        s.use {
            it.getOutputStream().write(raw.toByteArray(Charsets.ISO_8859_1)); it.getOutputStream().flush()
            return BufferedReader(InputStreamReader(it.getInputStream(), Charsets.ISO_8859_1)).readText()
        }
    }

    @Test fun unauthorizedIsRejectedBeforeBodyAndHandler() {
        val called = AtomicBoolean(false)
        withServer({ _, res -> called.set(true); res.json(200, "{}") }, key = "secret") { port ->
            // Content-Length 声明了 1MB 但不发送请求体：鉴权失败应立即返回，不等请求体
            val r = request(port, "POST /v1/chat/completions HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 1000000\r\n\r\n")
            assertTrue(r, r.startsWith("HTTP/1.1 401"))
            assertTrue(r, r.contains("invalid or missing API key"))
            assertFalse(called.get())
        }
    }

    @Test fun authorizedHealthAndOptionsReachHandler() {
        withServer({ req, res -> if (req.method == "OPTIONS") res.preflight(req.headers) else res.json(200, "{\"ok\":1}") }, key = "secret") { port ->
            assertTrue(request(port, "GET /health HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").startsWith("HTTP/1.1 200"))
            assertTrue(request(port, "OPTIONS /v1/models HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").startsWith("HTTP/1.1 204"))
            val ok = request(port, "GET /v1/models HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer secret\r\n\r\n")
            assertTrue(ok, ok.startsWith("HTTP/1.1 200"))
        }
    }

    @Test fun ollamaPathGetsStringErrorBody() {
        withServer({ _, res -> res.json(200, "{}") }, key = "secret") { port ->
            val r = request(port, "GET /api/tags HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
            assertTrue(r, r.startsWith("HTTP/1.1 401"))
            assertEquals("{\"error\":\"invalid or missing API key\"}", r.substringAfter("\r\n\r\n"))
        }
    }
}
