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

    /** Devuelve un texto con el resultado: "Registro enviado" o el motivo exacto del error. */
    suspend fun sendLog(key: String, action: String, log: List<String>): String = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext "Falta cargar la clave"
        try {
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
            when (val code = c.responseCode) {
                200 -> "Registro enviado"
                401 -> "La clave no coincide con la del servidor"
                404 -> "No se encontró $URL_BASE/registro.php (¿se subió la carpeta?)"
                else -> "El servidor respondió error $code"
            }
        } catch (e: java.net.UnknownHostException) {
            "Sin internet (no encuentra imjotag.com)"
        } catch (e: java.net.SocketTimeoutException) {
            "El servidor no respondió a tiempo"
        } catch (e: Exception) {
            "Error: ${e.javaClass.simpleName} ${e.message ?: ""}"
        }
    }
}
