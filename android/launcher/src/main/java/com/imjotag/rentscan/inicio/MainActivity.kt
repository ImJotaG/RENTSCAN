package com.imjotag.rentscan.inicio

import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Lo que manda el panel. */
    private var serverConfig: LauncherConfig? = null
    /** Lo que se muestra: el panel + las apps elegidas en la tablet para cada botón. */
    var config by mutableStateOf<LauncherConfig?>(null)

    private val prefs by lazy { getSharedPreferences("inicio", MODE_PRIVATE) }

    /** App elegida en la tablet para un botón (gana sobre lo que diga el panel). */
    fun chosenApp(tileId: String): String? = prefs.getString("app_$tileId", null)

    fun chooseApp(tileId: String, pkg: String?) {
        prefs.edit().apply { if (pkg == null) remove("app_$tileId") else putString("app_$tileId", pkg) }.apply()
        applyConfig()
    }

    private fun applyConfig() {
        val base = serverConfig ?: return
        config = base.copy(tiles = base.tiles.map { t ->
            chosenApp(t.id)?.let { t.copy(tipo = "app", destino = it) } ?: t
        })
    }

    fun appLabel(pkg: String): String =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    var update by mutableStateOf<Updater.Release?>(null)
    var battery by mutableIntStateOf(-1)
    var charging by mutableStateOf(false)
    /** Cambia cada vez que se vuelve al inicio: dispara de nuevo las animaciones de entrada. */
    var returns by mutableIntStateOf(0)

    private val updater by lazy { Updater(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        serverConfig = Config.cached(this)
        applyConfig()
        // En la pantalla de inicio "atrás" no hace nada
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })
        setContent { InicioTheme { HomeScreen(this) } }
    }

    /** Pantalla completa: sin barra de notificaciones ni botones de abajo (aparecen un momento deslizando desde el borde). */
    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        returns++
        readBattery()
        lifecycleScope.launch {
            Config.fetch(this@MainActivity)?.let { if (it != serverConfig) { serverConfig = it; applyConfig() } }
            update = runCatching { updater.check() }.getOrNull()
        }
    }

    private fun readBattery() {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        battery = if (level >= 0) level * 100 / scale else -1
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
    }

    fun refreshBattery() = readBattery()

    /** Abre lo que corresponde a cada botón. */
    fun open(t: Tile) {
        val intent: Intent? = when (t.tipo) {
            "app" -> packageManager.getLaunchIntentForPackage(t.destino)
            "web" -> if (t.destino.isBlank()) null else Intent(Intent.ACTION_VIEW, Uri.parse(t.destino))
            "camara" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            else -> null
        }
        if (intent == null) {
            val why = when {
                t.tipo == "web" && t.destino.isBlank() -> "Falta cargar el link de ${t.titulo} en el panel"
                t.tipo == "app" -> "${t.titulo} no está instalada"
                else -> "No se pudo abrir ${t.titulo}"
            }
            Toast.makeText(this, why, Toast.LENGTH_LONG).show()
            return
        }
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(this, "No se pudo abrir ${t.titulo}", Toast.LENGTH_LONG).show() }
    }

    fun openApp(pkg: String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openAndroidSettings() {
        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Botón "Buscar actualización" en Otras apps: avisa siempre el resultado. */
    fun checkUpdateNow() {
        lifecycleScope.launch {
            try {
                update = updater.check()
                Toast.makeText(this@MainActivity,
                    update?.let { "Hay una versión nueva: ${it.name}. Tocá Actualizar en el inicio." } ?: "Ya tenés la última versión (${BuildConfig.VERSION_NAME})",
                    Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "No se pudo buscar: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun installUpdate(onProgress: (Float) -> Unit, onDone: () -> Unit) {
        val r = update ?: return
        if (!updater.canInstall()) {
            Toast.makeText(this, "Activá 'Permitir de esta fuente' y volvé a tocar Actualizar", Toast.LENGTH_LONG).show()
            updater.openInstallPermission()
            onDone()
            return
        }
        lifecycleScope.launch {
            try {
                updater.downloadAndInstall(r, onProgress)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "No se pudo descargar: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                onDone()
            }
        }
    }

    /** Apps instaladas que se pueden abrir (para "Otras apps", detrás del PIN). */
    fun installedApps(): List<Pair<String, String>> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(i, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }
}
