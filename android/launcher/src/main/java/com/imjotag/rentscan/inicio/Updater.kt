package com.imjotag.rentscan.inicio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.imjotag.rentscan.inicio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Busca la última versión publicada en GitHub (Releases del repo) y la instala.
 * El número de versión es el número de compilación de GitHub (v0.1.N -> N).
 */
class Updater(private val ctx: Context) {

    data class Release(val number: Int, val name: String, val apkUrl: String)

    private val api = "https://api.github.com/repos/ImJotaG/RENTSCAN/releases/latest"

    /** Devuelve la versión nueva del launcher (versiones "inicio-v0.1.N") si hay una mayor a la instalada. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/ImJotaG/RENTSCAN/releases?per_page=100").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) throw IllegalStateException("GitHub respondió ${c.responseCode}")
        val arr = org.json.JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        // GitHub no las devuelve en orden de número: se busca la mayor
        var best: Release? = null
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            val tag = j.getString("tag_name")
            if (!tag.startsWith("inicio-v")) continue
            val number = tag.substringAfterLast('.').toIntOrNull() ?: continue
            val assets = j.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name") == "rentscan-inicio.apk" } ?: continue
            if (best == null || number > best.number) {
                best = Release(number, tag.removePrefix("inicio-v"), apk.getString("browser_download_url"))
            }
        }
        best?.takeIf { it.number > BuildConfig.VERSION_CODE }
    }

    /** Android pide una sola vez permitir instalar apps desde RentScan. */
    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    suspend fun downloadAndInstall(r: Release, onProgress: (Float) -> Unit) {
        val file = File(ctx.cacheDir, "updates/Inicio-${r.number}.apk")
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            var url = URL(r.apkUrl)
            var c: HttpURLConnection
            // GitHub redirige a otro servidor: seguir a mano por si cambia de host
            var hops = 0
            while (true) {
                c = url.openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 10000
                c.readTimeout = 60000
                val code = c.responseCode
                if (code in 300..399 && hops < 5) {
                    url = URL(url, c.getHeaderField("Location")); hops++; continue
                }
                if (code != 200) throw IllegalStateException("Descarga falló: $code")
                break
            }
            val total = c.contentLengthLong
            c.inputStream.use { inp ->
                file.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var done = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
