package com.imjotag.rentscan.ui

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.imjotag.rentscan.bt.ElmConnection
import com.imjotag.rentscan.obd.Dtc
import com.imjotag.rentscan.obd.ObdService
import com.imjotag.rentscan.obd.LivePids
import com.imjotag.rentscan.obd.Vin
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import com.imjotag.rentscan.net.Uploader
import com.imjotag.rentscan.net.Server
import com.imjotag.rentscan.net.AutoInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.os.Build
import com.imjotag.rentscan.BuildConfig
import com.imjotag.rentscan.update.Updater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ScanViewModel(app: Application) : AndroidViewModel(app) {

    private var elm: ElmConnection? = null
    private var obd: ObdService? = null

    var paired by mutableStateOf<List<BluetoothDevice>>(emptyList()); private set
    var connected by mutableStateOf(false); private set
    var protocol by mutableStateOf(""); private set
    var voltage by mutableStateOf(""); private set
    var readOnce by mutableStateOf(false); private set
    var vin by mutableStateOf<String?>(null); private set
    var brand by mutableStateOf<String?>(null); private set
    /** 0 = nada, 1 = conectando Bluetooth, 2 = esperando que el auto responda (contacto) */
    var connectStep by mutableStateOf(0); private set
    var analyzing by mutableStateOf(false); private set
    var autoInfo by mutableStateOf<AutoInfo?>(null); private set
    var carPhoto by mutableStateOf<ImageBitmap?>(null); private set

    /** Trae del panel los datos del auto (CarFlow) y la foto del modelo, sin frenar el análisis. */
    private fun loadAutoInfo(v: String) {
        if (serverKey.isBlank()) return
        viewModelScope.launch {
            val info = Server.auto(serverKey, v) ?: return@launch
            autoInfo = info
            info.fotoUrl?.let { url -> carPhoto = Server.foto(url)?.asImageBitmap() }
        }
    }

    /** Sube el resultado del análisis al panel. */
    private fun sendScan(accion: String) {
        if (serverKey.isBlank()) return
        val data = Server.json(mapOf(
            "vin" to vin,
            "equipo" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "version" to BuildConfig.VERSION_NAME,
            "accion" to accion,
            "check" to mil?.first,
            "bateria" to (battery ?: voltage),
            "protocolo" to protocol,
            "fallas" to dtcs.map { mapOf("codigo" to it.code, "tipo" to it.kind.name.lowercase(), "descripcion" to (it.description ?: "")) },
            "vivo" to livePids.associate { it.name to "${live[it.code] ?: "—"} ${it.unit}" },
        ))
        viewModelScope.launch { Server.escaneo(serverKey, data) }
    }
    val dtcs = mutableStateListOf<Dtc>()

    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    var showLog by mutableStateOf(false)

    val log: List<String> get() = elm?.log?.toList() ?: emptyList()

    var lastUpload by mutableStateOf<String?>(null); private set

    // Clave del servidor: se carga una vez en la pantalla Registro (igual a server/config.php)
    private val prefs = app.getSharedPreferences("rentscan", android.content.Context.MODE_PRIVATE)
    var serverKey by mutableStateOf(prefs.getString("key", "") ?: "")
        private set

    fun saveKey(k: String) {
        serverKey = k.trim()
        prefs.edit().putString("key", serverKey).apply()
        message = "Clave guardada"
    }

    /** Ejecuta una acción y al terminar sube el registro al hosting (si hay internet). */
    private fun task(label: String, action: String, block: suspend () -> Unit) {
        if (busy != null) return
        stopLive() // el ELM atiende un pedido a la vez
        viewModelScope.launch {
            busy = label
            var result = "OK"
            try {
                block()
            } catch (e: Exception) {
                result = "ERROR: " + (e.message ?: e.javaClass.simpleName)
                message = e.message ?: e.javaClass.simpleName
            } finally {
                busy = null
            }
            upload("$action · $result")
        }
    }

    private suspend fun upload(action: String) {
        if (serverKey.isBlank()) { lastUpload = "Falta cargar la clave del servidor"; return }
        lastUpload = Uploader.sendLog(serverKey, action, log)
    }

    fun sendLogNow() {
        viewModelScope.launch {
            upload("Envío manual")
            message = lastUpload
        }
    }

    @SuppressLint("MissingPermission")
    fun loadPaired() {
        val bm = getApplication<Application>().getSystemService(BluetoothManager::class.java)
        paired = runCatching { bm?.adapter?.bondedDevices?.sortedBy { it.name ?: "" } }
            .getOrNull() ?: emptyList()
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) = task("Conectando con ${device.name}…", "Conectar") {
        disconnect()
        try {
            connectStep = 1
            val c = ElmConnection(device)
            elm = c
            c.connect()
            connectStep = 2
            busy = "Esperando al auto…"
            val o = ObdService(c)
            o.init()
            obd = o
            protocol = o.protocol
            voltage = o.voltage
            vin = runCatching { o.readVin() }.getOrNull()
            brand = Vin.brand(vin)
            vin?.let { loadAutoInfo(it) }
            dtcs.clear()
            readOnce = false
            connected = true
        } finally {
            connectStep = 0
        }
        // Primer análisis automático
        busy = "Analizando el auto…"
        analyzing = true
        try {
            val list = obd?.readAll() ?: emptyList()
            dtcs.clear(); dtcs.addAll(list)
            readOnce = true
            mil = runCatching { obd?.milStatus() }.getOrNull()
        } finally {
            analyzing = false
        }
        sendScan("Conectar y analizar")
    }

    fun disconnect() {
        stopLive()
        livePids.clear(); live.clear(); battery = null; mil = null; tab = 0
        vin = null; brand = null; autoInfo = null; carPhoto = null
        elm?.close()
        obd = null
        connected = false
    }

    fun read() = task("Analizando el auto…", "Leer fallas") {
        val o = obd ?: return@task
        analyzing = true
        try {
            val list = o.readAll()
            dtcs.clear(); dtcs.addAll(list)
            readOnce = true
            mil = runCatching { o.milStatus() }.getOrNull()
        } finally {
            analyzing = false
        }
        sendScan("Analizar")
    }

    fun clear() = task("Borrando fallas…", "Borrar fallas") {
        val o = obd ?: return@task
        if (o.clear()) {
            delay(1500)
            val list = o.readAll()
            dtcs.clear(); dtcs.addAll(list)
            mil = runCatching { o.milStatus() }.getOrNull()
            sendScan("Borrar fallas")
            message = if (list.isEmpty()) "Fallas borradas"
            else "Quedaron ${list.size}: la causa sigue presente"
        } else {
            message = "El auto no aceptó el borrado. Probá con motor apagado y contacto puesto."
        }
    }

    // ---------- datos en vivo ----------
    var tab by mutableStateOf(0)                       // 0 = Fallas, 1 = En vivo
    val livePids = mutableStateListOf<LivePids.Pid>()  // los que soporta este auto
    val live = mutableStateMapOf<Int, String>()        // código -> valor formateado
    val liveRaw = mutableStateMapOf<Int, Float>()      // código -> número (para los relojes)
    var battery by mutableStateOf<String?>(null); private set
    var mil by mutableStateOf<Pair<Boolean, Int>?>(null); private set
    private var liveJob: Job? = null

    fun startLive() {
        val o = obd ?: return
        if (liveJob != null || busy != null) return
        liveJob = viewModelScope.launch {
            try {
                if (livePids.isEmpty()) {
                    busy = "Preguntando qué datos tiene el auto…"
                    val supported = try { o.supportedPids() } finally { busy = null }
                    livePids.clear()
                    livePids.addAll(LivePids.all.filter { it.code in supported })
                    if (livePids.isEmpty()) message = "El auto no informa datos en vivo"
                }
                mil = runCatching { o.milStatus() }.getOrNull()
                var round = 0
                while (isActive) {
                    // Los que cambian rápido en cada vuelta; el resto cada 4 vueltas
                    for (p in livePids) {
                        if (!isActive) break
                        if (!p.fast && round % 4 != 0) continue
                        val d = runCatching { o.readPid(p.code, LivePids.bytesFor(p.code)) }.getOrNull()
                        val v = d?.let { runCatching { p.calc(it) }.getOrNull() }
                        live[p.code] = v?.let { LivePids.format(p, it) } ?: "—"
                        if (v != null) liveRaw[p.code] = v.toFloat() else liveRaw.remove(p.code)
                    }
                    if (round % 4 == 0) battery = runCatching { o.batteryVoltage() }.getOrNull()
                    round++
                    delay(100)
                }
            } catch (e: Exception) {
                message = "Datos en vivo: ${e.message}"
            } finally {
                if (liveJob === coroutineContext[Job]) liveJob = null
            }
        }
    }

    fun stopLive() {
        liveJob?.cancel()
        liveJob = null
    }

    // ---------- actualizaciones ----------
    private val updater = Updater(app)
    var update by mutableStateOf<Updater.Release?>(null); private set
    var updateProgress by mutableStateOf<Float?>(null); private set

    fun checkUpdate(manual: Boolean = false) {
        viewModelScope.launch {
            try {
                update = updater.check()
                if (manual && update == null) message = "Ya tenés la última versión"
            } catch (e: Exception) {
                if (manual) message = "No se pudo buscar actualización: ${e.message}"
            }
        }
    }

    fun installUpdate() {
        val r = update ?: return
        if (!updater.canInstall()) {
            message = "Activá 'Permitir de esta fuente' para RentScan y volvé a tocar Actualizar"
            updater.openInstallPermission()
            return
        }
        if (updateProgress != null) return
        viewModelScope.launch {
            updateProgress = 0f
            try {
                updater.downloadAndInstall(r) { updateProgress = it }
            } catch (e: Exception) {
                message = "No se pudo descargar: ${e.message}"
            } finally {
                updateProgress = null
            }
        }
    }

    override fun onCleared() = disconnect()
}
