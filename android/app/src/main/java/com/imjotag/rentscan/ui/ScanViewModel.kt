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
import com.imjotag.rentscan.uds.UdsService
import org.json.JSONArray
import org.json.JSONObject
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
    private var uds: UdsService? = null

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
    var brandLogo by mutableStateOf<ImageBitmap?>(null); private set
    var waitSeconds by mutableStateOf(0); private set
    @Volatile private var cancelWait = false

    /** Botón Cancelar mientras se espera que el auto despierte. */
    fun cancelConnect() { cancelWait = true }

    /** Trae del panel los datos del auto (CarFlow) y la foto del modelo, sin frenar el análisis. */
    private fun loadAutoInfo(v: String) {
        if (serverKey.isBlank()) return
        viewModelScope.launch {
            val info = Server.auto(serverKey, v, brand) ?: return@launch
            autoInfo = info
            info.logoUrl?.let { url -> brandLogo = Server.foto(url)?.asImageBitmap() }
            info.fotoUrl?.let { url -> carPhoto = Server.foto(url)?.asImageBitmap() }
        }
    }

    /** Sube el resultado del análisis al panel. */
    private fun sendScan(accion: String) {
        if (serverKey.isBlank()) return
        val data = Server.json(mapOf(
            "vin" to vin,
            "matricula" to manualPlate,
            "equipo" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "version" to BuildConfig.VERSION_NAME,
            "accion" to accion,
            "check" to mil?.first,
            "bateria" to (battery ?: voltage),
            "protocolo" to protocol,
            "fallas" to (dtcs + moduleDtcs.values.flatten()).map { d ->
                val mod = modules.firstOrNull { it.requestId == d.module }?.label
                mapOf("codigo" to d.code, "tipo" to (mod ?: d.kind.name.lowercase()), "descripcion" to (d.description ?: ""))
            },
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

    /**
     * El escáner a usar sin preguntar: el último que funcionó, si no el que se llame
     * OBD / ELM / LINK, y si hay un solo dispositivo vinculado, ese.
     */
    @SuppressLint("MissingPermission")
    fun scanner(): BluetoothDevice? {
        val last = prefs.getString("ultimo_elm", null)
        paired.firstOrNull { it.address == last }?.let { return it }
        paired.firstOrNull {
            val n = (it.name ?: "").uppercase().replace(" ", "")
            n.contains("OBD") || n.contains("ELM") || n.contains("LINK") || n.contains("VGATE")
        }?.let { return it }
        return paired.singleOrNull()
    }

    /** El botón gigante "Conectarse al auto". */
    fun connectAuto() {
        loadPaired()
        val d = scanner()
        if (d == null) {
            message = if (paired.isEmpty()) "No hay ningún escáner vinculado en el Bluetooth de la tablet" else "No encontré el escáner OBD: elegilo de la lista"
            showDeviceList = true
            return
        }
        connect(d)
    }

    var showDeviceList by mutableStateOf(false)

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) = task("Conectando con ${device.name}…", "Conectar") {
        disconnect()
        try {
            connectStep = 1
            val c = ElmConnection(device)
            elm = c
            c.connect()
            connectStep = 2
            prefs.edit().putString("ultimo_elm", device.address).apply()
            busy = "Esperando al auto…"
            val o = ObdService(c)
            cancelWait = false
            waitSeconds = 0
            o.init(cancelled = { cancelWait }) { waitSeconds = it }
            obd = o
            uds = UdsService(o)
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

    // ---------- aviso de desenchufar ----------
    var showUnplug by mutableStateOf(false); private set
    private var alarmJob: Job? = null

    /** Botón Desconectar: corta y avisa a los gritos que hay que sacar el ELM del auto. */
    fun disconnectByUser() {
        disconnect()
        showUnplug = true
        alarmJob?.cancel()
        alarmJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            val vib = ctx.getSystemService(android.os.Vibrator::class.java)
            val tone = runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 90) }.getOrNull()
            try {
                while (isActive && showUnplug) {
                    runCatching { vib?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350), -1)) }
                    runCatching { tone?.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) }
                    delay(3500)
                }
            } finally {
                tone?.release()
            }
        }
    }

    fun unplugDone() {
        showUnplug = false
        alarmJob?.cancel()
    }

    // ---------- vincular un auto que no informa el VIN ----------
    var plateResults by mutableStateOf<List<Server.Resultado>>(emptyList()); private set
    var plateSearching by mutableStateOf(false); private set
    private var manualPlate: String? = null

    fun searchPlate(q: String) {
        if (serverKey.isBlank() || q.trim().length < 3) return
        viewModelScope.launch {
            plateSearching = true
            plateResults = Server.buscar(serverKey, q.trim())
            plateSearching = false
            if (plateResults.isEmpty()) message = "No encontré ese auto en el panel"
        }
    }

    fun linkCar(r: Server.Resultado) {
        vin = r.vin
        brand = Vin.brand(r.vin)
        manualPlate = r.matricula
        plateResults = emptyList()
        loadAutoInfo(r.vin)
        sendScan("Vincular a ${r.matricula}")
        message = "Escaneo vinculado a ${r.matricula}"
    }

    fun disconnect() {
        stopLive()
        livePids.clear(); live.clear(); battery = null; mil = null; tab = 0
        vin = null; brand = null; autoInfo = null; carPhoto = null; brandLogo = null
        manualPlate = null; plateResults = emptyList()
        uds = null; modules.clear(); moduleDtcs.clear(); moduleErrors.clear()
        elm?.close()
        obd = null
        connected = false
    }

    fun read() = task("Analizando el auto…", "Leer fallas") {
        val o = obd ?: return@task
        uds?.reset()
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
        uds?.reset()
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

    // ---------- módulos (airbag, ABS, carrocería…) ----------
    val modules = mutableStateListOf<UdsService.Module>()
    val moduleDtcs = mutableStateMapOf<String, List<Dtc>>()   // requestId -> fallas
    val moduleErrors = mutableStateMapOf<String, String>()
    var scanProgress by mutableStateOf<Float?>(null); private set

    private fun modelKey() = vin?.take(8)

    /** Los módulos encontrados se guardan por modelo: el próximo auto igual no hay que buscarlos. */
    private fun saveModules() {
        val k = modelKey() ?: return
        val arr = JSONArray()
        modules.forEach { arr.put(JSONObject().put("req", it.requestId).put("res", it.responseId).put("name", it.name).put("sys", it.systemName).put("part", it.partNumber)) }
        prefs.edit().putString("mods_$k", arr.toString()).apply()
    }

    private fun loadSavedModules(): Boolean {
        val k = modelKey() ?: return false
        val arr = runCatching { JSONArray(prefs.getString("mods_$k", null) ?: return false) }.getOrNull() ?: return false
        modules.clear()
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            modules += UdsService.Module(j.getString("req"), j.getString("res"), j.optString("name"), j.optString("part"), j.optString("sys"))
        }
        return modules.isNotEmpty()
    }

    fun openModulesTab() {
        if (modules.isEmpty()) loadSavedModules()
    }

    fun discoverModules() = task("Buscando módulos…", "Buscar módulos") {
        val u = uds ?: return@task
        if (obd?.isCan != true) throw IllegalStateException("Este auto no usa CAN: solo se pueden leer fallas de motor")
        analyzing = true
        try {
            scanProgress = 0f
            val found = u.discover { done, total, n ->
                scanProgress = done.toFloat() / total
                busy = "Buscando módulos… $n encontrados"
            }
            modules.clear(); modules.addAll(found)
            moduleDtcs.clear(); moduleErrors.clear()
            saveModules()
            message = if (found.isEmpty()) "No respondió ningún módulo" else "${found.size} módulos encontrados"
            // Leer las fallas de todos de una vez
            found.forEachIndexed { i, m ->
                scanProgress = i.toFloat() / found.size
                busy = "Leyendo ${m.label}…"
                readModuleInternal(u, m)
            }
        } finally {
            scanProgress = null
            analyzing = false
            runCatching { u.reset() }
        }
        sendScan("Buscar módulos")
    }

    fun readAllModules() = task("Leyendo módulos…", "Leer módulos") {
        val u = uds ?: return@task
        analyzing = true
        try {
            modules.forEachIndexed { i, m ->
                scanProgress = i.toFloat() / modules.size
                busy = "Leyendo ${m.label}…"
                readModuleInternal(u, m)
            }
        } finally {
            scanProgress = null
            analyzing = false
            runCatching { u.reset() }
        }
        sendScan("Leer módulos")
    }

    private suspend fun readModuleInternal(u: UdsService, m: UdsService.Module) {
        try {
            val list = u.readDtcs(m)
            list.forEach { it.description = com.imjotag.rentscan.obd.Descripciones.get(it.code) }
            moduleDtcs[m.requestId] = list
            moduleErrors.remove(m.requestId)
            // Si el módulo no dijo su nombre, deducirlo por sus fallas
            if (m.name.isBlank() && m.systemName.isBlank() && list.any { Dtc.looksLikeAirbag(it.code) }) {
                m.name = "Airbag (probable)"
                saveModules()
            }
        } catch (e: Exception) {
            moduleErrors[m.requestId] = e.message ?: "Error"
        }
    }

    fun clearModule(m: UdsService.Module) = task("Borrando ${m.label}…", "Borrar módulo ${m.requestId}") {
        val u = uds ?: return@task
        try {
            u.clearDtcs(m)
            delay(1000)
            readModuleInternal(u, m)
        } finally {
            runCatching { u.reset() }
        }
        val left = moduleDtcs[m.requestId]?.size ?: 0
        message = if (left > 0) "Quedaron $left fallas: la causa sigue presente" else "${m.label} sin fallas"
        sendScan("Borrar ${m.label}")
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
                runCatching { uds?.reset() }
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
