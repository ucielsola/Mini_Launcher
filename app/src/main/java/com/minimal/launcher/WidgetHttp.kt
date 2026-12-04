package com.minimal.launcher

import java.net.HttpURLConnection
import java.net.URL

internal object WidgetHttp {
    fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 7_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "MiniLauncher/1.3.4")
            connection.useCaches = false
            val status = connection.responseCode
            check(status == 200) { "HTTP $status" }
            return connection.inputStream.bufferedReader().use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count == -1) break
                    check(text.length + count <= 512_000) { "Respuesta demasiado grande" }
                    text.append(buffer, 0, count)
                }
                text.toString()
            }
        } finally {
            connection.disconnect()
        }
    }
}
