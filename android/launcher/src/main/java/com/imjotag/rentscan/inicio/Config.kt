package com.imjotag.rentscan.inicio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Un botón de la pantalla de inicio.
 * tipo: "app" (destino = paquete instalado), "web" (destino = link), "camara".
 */
data class Tile(
    val id: String,
    val titulo: String,
    val subtitulo: String,
    val tipo: String,
    val destino: String,
    val video: String?,     // URL del video en el panel (se baja y se guarda en la tablet)
    val foto: String? = null // URL de la foto del botón
)

data class LauncherConfig(val pin: String, val tiles: List<Tile>)

/** Configuración que se edita en el panel (launcher.php) y queda guardada en la tablet. */
object Config {
    const val BASE = "https://imjotag.com/rentscan"

    val default = LauncherConfig(
        pin = "1234",
        tiles = listOf(
            Tile("escanear", "Escanear", "Fallas, airbag y datos en vivo", "app", "com.imjotag.rentscan", null),
            Tile("rentwork", "RentWork", "Reportes y taller", "web", "", null),
            Tile("danios", "Fotos de daños", "Revisión del auto", "web", "", null),
            Tile("camara", "Cámara", "Sacar una foto", "camara", "", null),
        )
    )

    private fun parse(text: String): LauncherConfig {
        val j = JSONObject(text)
        val arr = j.optJSONArray("tiles") ?: JSONArray()
        val tiles = (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Tile(
                it.optString("id"), it.optString("titulo"), it.optString("subtitulo"),
                it.optString("tipo", "web"), it.optString("destino"),
                it.optString("video").ifBlank { null },
                it.optString("foto").ifBlank { null }
            )
        }.filter { it.titulo.isNotBlank() }
        return LauncherConfig(j.optString("pin").ifBlank { "1234" }, tiles.ifEmpty { default.tiles })
    }

    fun cached(ctx: Context): LauncherConfig {
        val f = File(ctx.filesDir, "launcher.json")
        return if (f.exists()) runCatching { parse(f.readText()) }.getOrDefault(default) else default
    }

    /** Baja la configuración del panel; si no hay internet, queda la guardada. */
    suspend fun fetch(ctx: Context): LauncherConfig? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/launcher.php").openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 10000
            if (c.responseCode != 200) return@runCatching null
            val text = c.inputStream.bufferedReader().use { it.readText() }
            val cfg = parse(text)
            File(ctx.filesDir, "launcher.json").writeText(text)
            cfg
        }.getOrNull()
    }

    private fun videoFile(ctx: Context, url: String): File {
        val name = url.substringAfterLast('=').substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(File(ctx.filesDir, "videos").apply { mkdirs() }, name)
    }

    /** Video ya guardado en la tablet (sin esperar nada), o null. */
    fun cachedVideo(ctx: Context, url: String?): File? =
        url?.let { videoFile(ctx, it) }?.takeIf { it.exists() && it.length() > 0 }

    /** Devuelve el video guardado en la tablet; si no está, lo baja. */
    suspend fun localVideo(ctx: Context, url: String): File? = withContext(Dispatchers.IO) {
        val f = videoFile(ctx, url)
        val dir = f.parentFile!!
        val name = f.name
        if (f.exists() && f.length() > 0) return@withContext f
        runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 60000
            if (c.responseCode != 200) return@runCatching null
            val tmp = File(dir, "$name.part")
            c.inputStream.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
            tmp.renameTo(f)
            f
        }.getOrNull()
    }
}
