package com.imjotag.rentscan.net

import android.os.Build
import com.imjotag.rentscan.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Sube el registro de comunicación al hosting (server/registro.php). */
object Uploader {
    const val URL_BASE = "https://imjotag.com/rentscan"

    /** Devuelve el id del registro guardado, o null si no hay internet, no hay clave o falla. */
    suspend fun sendLog(key: String, action: String, log: List<String>): String? = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext null
        runCatching {
            val text = buildString {
                append("RentScan ${BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · $action\n")
                log.forEach { append(it).append('\n') }
            }
            val c = URL("$URL_BASE/registro.php").openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("X-Key", key.trim())
            c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            c.outputStream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            Regex("\"id\":\"([^\"]+)\"").find(body)?.groupValues?.get(1)
        }.getOrNull()
    }
}
