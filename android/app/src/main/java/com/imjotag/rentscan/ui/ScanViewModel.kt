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
    val dtcs = mutableStateListOf<Dtc>()

    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    var showLog by mutableStateOf(false)

    val log: List<String> get() = elm?.log?.toList() ?: emptyList()

    private fun task(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        viewModelScope.launch {
            busy = label
            try {
                block()
            } catch (e: Exception) {
                message = e.message ?: e.javaClass.simpleName
            } finally {
                busy = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun loadPaired() {
        val bm = getApplication<Application>().getSystemService(BluetoothManager::class.java)
        paired = runCatching { bm?.adapter?.bondedDevices?.sortedBy { it.name ?: "" } }
            .getOrNull() ?: emptyList()
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) = task("Conectando con ${device.name}…") {
        disconnect()
        val c = ElmConnection(device)
        elm = c
        c.connect()
        busy = "Detectando el auto…"
        val o = ObdService(c)
        o.init()
        obd = o
        protocol = o.protocol
        voltage = o.voltage
        connected = true
        dtcs.clear()
        readOnce = false
    }

    fun disconnect() {
        elm?.close()
        obd = null
        connected = false
    }

    fun read() = task("Leyendo fallas…") {
        val o = obd ?: return@task
        val list = o.readAll()
        dtcs.clear(); dtcs.addAll(list)
        readOnce = true
    }

    fun clear() = task("Borrando fallas…") {
        val o = obd ?: return@task
        if (o.clear()) {
            delay(1500)
            val list = o.readAll()
            dtcs.clear(); dtcs.addAll(list)
            message = if (list.isEmpty()) "Fallas borradas"
            else "Quedaron ${list.size}: la causa sigue presente"
        } else {
            message = "El auto no aceptó el borrado. Probá con motor apagado y contacto puesto."
        }
    }

    override fun onCleared() = disconnect()
}
