package com.minimal.launcher

import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class WidgetHttpTest {
    private fun response(status: Int, body: String, check: (String) -> Unit) {
        ServerSocket(0).use { server ->
            val worker = Executors.newSingleThreadExecutor()
            val request = worker.submit {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    val headers = mutableListOf<String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        headers.add(line)
                    }
                    assertTrue(headers.any { it.equals("Accept: application/json", ignoreCase = true) })
                    val bytes = body.toByteArray()
                    socket.getOutputStream().use { output ->
                        output.write("HTTP/1.1 $status Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        output.write(bytes)
                    }
                }
            }
            try {
                check("http://127.0.0.1:${server.localPort}/tickers")
                request.get(5, TimeUnit.SECONDS)
            } finally { worker.shutdownNow() }
        }
    }

    @Test fun `returns successful response body`() {
        response(200, "[]") { url -> assertEquals("[]", WidgetHttp.get(url)) }
    }

    @Test fun `rejects HTTP failures instead of treating body as a quote`() {
        response(503, "[]") { url ->
            val error = runCatching { WidgetHttp.get(url) }.exceptionOrNull()
            assertNotNull(error)
            assertEquals("HTTP 503", error!!.message)
        }
    }

    @Test fun `rejects excessively large responses`() {
        response(200, "x".repeat(512_001)) { url ->
            assertTrue(runCatching { WidgetHttp.get(url) }.isFailure)
        }
    }
}
