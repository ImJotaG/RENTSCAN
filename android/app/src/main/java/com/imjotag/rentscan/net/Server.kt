package com.imjotag.rentscan.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Datos del auto que devuelve el panel (vienen de CarFlow). */
data class AutoInfo(
    val marca: String?,
    val modelo: String?,
    val anio: String?,
    val matricula: String?,
    val color: String?,
    val km: Int?,
    val combustible: String?,
    val fotoUrl: String?,
    val error: String?,
    val estado: String? = null,       // "Libres", "Alquilados"…
    val cliente: String? = null,
    val afectacion: String? = null,   // número de afectación (contrato)
    val devolucion: String? = null,   // fecha de entrada prevista
    val logoUrl: String? = null
)

/** Comunicación con el panel en el hosting (auto.php, escaneo.php). */
object Server {
    private const val BASE = Uploader.URL_BASE

    private fun open(path: String, key: String): HttpURLConnection =
        (URL("$BASE/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 60000   // la primera consulta a CarFlow puede tardar
            setRequestProperty("X-Key", key.trim())
        }

    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifBlank { null }

    suspend fun auto(key: String, vin: String, marca: String?): AutoInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val q = "auto.php?vin=" + URLEncoder.encode(vin, "UTF-8") +
                (marca?.let { "&marca=" + URLEncoder.encode(it, "UTF-8") } ?: "")
            val c = open(q, key)
            if (c.responseCode != 200) return@runCatching null
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            AutoInfo(
                j.str("marca"), j.str("modelo"), j.str("anio"), j.str("matricula"), j.str("color"),
                if (j.isNull("km")) null else j.optInt("km"), j.str("combustible"), j.str("foto"), j.str("error"),
                j.str("estado"), j.str("cliente"), j.str("afectacion"), j.str("devolucion"), j.str("logo")
            )
        }.getOrNull()
    }

    data class Resultado(val vin: String, val matricula: String, val modelo: String)

    /** Autos cuya matrícula contiene lo escrito (para autos que no informan el VIN). */
    suspend fun buscar(key: String, matricula: String): List<Resultado> = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("buscar.php?matricula=" + URLEncoder.encode(matricula, "UTF-8"), key)
            val arr = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getJSONArray("autos")
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .map { Resultado(it.getString("vin"), it.getString("matricula"), it.getString("modelo")) }
        }.getOrDefault(emptyList())
    }

    suspend fun foto(url: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 20000
            c.inputStream.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    suspend fun escaneo(key: String, data: JSONObject): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("escaneo.php", key)
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(data.toString().toByteArray(Charsets.UTF_8)) }
            c.responseCode == 200
        }.getOrDefault(false)
    }

    fun json(map: Map<String, Any?>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) ->
            put(k, when (v) {
                null -> JSONObject.NULL
                is List<*> -> JSONArray(v.map { if (it is Map<*, *>) JSONObject(it) else it })
                is Map<*, *> -> JSONObject(v)
                else -> v
            })
        }
    }
}
