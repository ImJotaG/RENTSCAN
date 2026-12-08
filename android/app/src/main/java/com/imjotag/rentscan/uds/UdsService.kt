package com.imjotag.rentscan.uds

import com.imjotag.rentscan.obd.Dtc
import com.imjotag.rentscan.obd.ElmParser
import com.imjotag.rentscan.obd.ElmParser.Bus
import com.imjotag.rentscan.obd.ObdService
import com.imjotag.rentscan.obd.u

/**
 * UDS (ISO 14229) sobre CAN: habla con cada módulo por separado
 * (airbag, ABS, carrocería, etc). Solo se usan pedidos de lectura,
 * salvo clearDtcs que el usuario confirma.
 */
class UdsService(private val obd: ObdService) {

    private val elm get() = obd.elm
    private val bus get() = obd.bus

    data class Module(
        val requestId: String,     // a quién le hablamos, ej "7E0" o "18DA10F1"
        val responseId: String,    // quién contesta, ej "7E8" o "18DAF110"
        var name: String = "",
        var partNumber: String = "",
        var systemName: String = ""
    ) {
        val label: String
            get() = name.ifBlank { systemName.ifBlank { "Módulo $requestId" } }
    }

    class UdsException(val nrc: Int, msg: String) : Exception(msg)

    // ---------- direccionamiento ----------

    private var currentTarget: String? = null

    private suspend fun target(m: Module) {
        if (currentTarget == m.requestId) return
        if (bus == Bus.CAN11) {
            elm.send("ATSH ${m.requestId}")
            elm.send("ATCRA ${m.responseId}")
            // Control de flujo hacia el mismo módulo (sirve aunque no sea el par +8)
            elm.send("ATFCSH ${m.requestId}")
            elm.send("ATFCSD 30 00 00")
            elm.send("ATFCSM 1")
        } else {
            // 29 bits: 18 DA [destino] F1
            elm.send("ATCP ${m.requestId.substring(0, 2)}")
            elm.send("ATSH ${m.requestId.substring(2)}")
            elm.send("ATCRA ${m.responseId}")
            elm.send("ATFCSH ${m.requestId}")
            elm.send("ATFCSD 30 00 00")
            elm.send("ATFCSM 1")
        }
        currentTarget = m.requestId
    }

    /** Vuelve el ELM a modo OBD genérico. */
    suspend fun reset() {
        elm.send("ATCRA")     // sin filtro
        elm.send("ATAR")      // dirección de respuesta automática
        elm.send("ATFCSM 0")
        elm.send("ATST 32")   // timeout por defecto
        if (bus == Bus.CAN11) elm.send("ATSH 7DF") else {
            elm.send("ATCP 18"); elm.send("ATSH DB 33 F1")
        }
        currentTarget = null
    }

    /**
     * Manda un pedido UDS y devuelve la respuesta positiva.
     * Maneja "respuesta pendiente" (7F xx 78) esperando un poco más.
     */
    suspend fun request(m: Module, hex: String, timeout: Long = 4000): ByteArray {
        target(m)
        val sid = ElmParser.hexToBytes(hex)[0].u()
        val cmd = hex.replace(" ", "")
        var slowMode = false
        try {
            repeat(2) {
                val msgs = ElmParser.parse(elm.send(cmd, timeout), bus)
                val positive = msgs.lastOrNull { it.data.isNotEmpty() && it.data[0].u() == sid + 0x40 }
                if (positive != null) return positive.data
                val neg = msgs.lastOrNull { it.data.size >= 3 && it.data[0].u() == 0x7F }
                if (neg != null && neg.data[2].u() != 0x78) {
                    val nrc = neg.data[2].u()
                    throw UdsException(nrc, "Módulo ${m.requestId} rechazó $hex: ${nrcText(nrc)}")
                }
                if (neg == null) throw UdsException(-1, "Sin respuesta de ${m.requestId}")
                // 0x78 = "esperá, estoy procesando": subir el timeout del ELM (~1 s) y repetir
                // (solo se usan pedidos que se pueden repetir sin problema)
                elm.send("ATST FF")
                slowMode = true
            }
        } finally {
            if (slowMode) elm.send("ATST 32")
        }
        throw UdsException(-1, "Timeout esperando a ${m.requestId}")
    }

    // ---------- descubrimiento ----------

    /**
     * Recorre direcciones y devuelve los módulos que contestan.
     * Usa "Tester Present" (3E 00): no cambia nada en el auto.
     */
    suspend fun discover(
        onProgress: (done: Int, total: Int, found: Int) -> Unit
    ): List<Module> {
        require(obd.isCan) { "El escaneo de módulos requiere un auto con CAN" }
        val found = mutableListOf<Module>()
        reset()
        elm.send("ATST 19")   // timeout corto (~100 ms) para que el recorrido sea rápido
        elm.send("ATFCSM 0")

        if (bus == Bus.CAN11) {
            // Aceptar cualquier respuesta 0x7xx (no todas las marcas usan pedido + 8)
            elm.send("ATCF 700")
            elm.send("ATCM 700")
            val ids = (0x700..0x7F7).filter { it != 0x7DF }
            ids.forEachIndexed { i, id ->
                val req = "%03X".format(id)
                elm.send("ATSH $req")
                val msgs = ElmParser.parse(elm.send("3E00", 400), bus)
                val reply = msgs.firstOrNull { msg ->
                    msg.from != req && msg.data.isNotEmpty() &&
                        (msg.data[0].u() == 0x7E || (msg.data[0].u() == 0x7F && msg.data.getOrNull(1)?.u() == 0x3E))
                }
                if (reply != null && found.none { it.responseId == reply.from }) {
                    found += Module(req, reply.from)
                }
                onProgress(i + 1, ids.size, found.size)
            }
            elm.send("ATCM 000") // limpiar filtro (máscara 0 = acepta todo)
        } else {
            elm.send("ATCP 18")
            (0x00..0xFF).forEach { ecu ->
                val e = "%02X".format(ecu)
                elm.send("ATSH DA $e F1")
                elm.send("ATCRA 18DAF1$e")
                val msgs = ElmParser.parse(elm.send("3E00", 400), bus)
                if (msgs.any { it.data.isNotEmpty() && (it.data[0].u() == 0x7E || it.data[0].u() == 0x7F) }) {
                    found += Module("18DA${e}F1", "18DAF1$e")
                }
                onProgress(ecu + 1, 256, found.size)
            }
        }
        reset()

        // Identificar cada módulo (si lo soporta)
        found.forEach { m -> identify(m) }
        reset()
        return found
    }

    /** Lee nombre del sistema y número de parte (DIDs estándar de UDS). */
    suspend fun identify(m: Module) {
        m.systemName = readAscii(m, "22F197") ?: ""
        m.partNumber = readAscii(m, "22F187") ?: readAscii(m, "22F191") ?: ""
        if (m.name.isBlank()) m.name = KnownModules.guess(m.requestId)
    }

    private suspend fun readAscii(m: Module, hex: String): String? = runCatching {
        val d = request(m, hex, 1500)
        d.drop(3).map { it.u() }.filter { it in 0x20..0x7E }.map { it.toChar() }
            .joinToString("").trim().ifEmpty { null }
    }.getOrNull()

    // ---------- fallas ----------

    /** Servicio 19 02: fallas del módulo con su estado. */
    suspend fun readDtcs(m: Module): List<Dtc> {
        val data = try {
            request(m, "1902FF")
        } catch (e: UdsException) {
            if (e.nrc == 0x31 || e.nrc == 0x12) request(m, "19020D") else throw e
        }
        val d = data.map { it.u() }
        val out = mutableListOf<Dtc>()
        var i = 3 // 59 02 [máscara]
        while (i + 3 < d.size) {
            Dtc.decode3(d[i], d[i + 1], d[i + 2])?.let {
                out += Dtc(it, Dtc.Kind.MODULO, m.requestId, status = d[i + 3])
            }
            i += 4
        }
        return out
    }

    /** Servicio 14: borra todas las fallas del módulo. */
    suspend fun clearDtcs(m: Module): Boolean {
        return try {
            request(m, "14FFFFFF", 8000)
            true
        } catch (e: UdsException) {
            if (e.nrc == 0x7F || e.nrc == 0x22) {
                // Algunos módulos piden sesión extendida para borrar
                request(m, "1003")
                request(m, "14FFFFFF", 8000)
                runCatching { request(m, "1001") }
                true
            } else throw e
        }
    }

    companion object {
        fun nrcText(nrc: Int): String = when (nrc) {
            0x10 -> "rechazo general"
            0x11 -> "servicio no soportado"
            0x12 -> "subfunción no soportada"
            0x13 -> "largo incorrecto"
            0x22 -> "condiciones no correctas (¿motor en marcha?)"
            0x31 -> "fuera de rango"
            0x33 -> "acceso de seguridad requerido"
            0x7E, 0x7F -> "no soportado en esta sesión"
            else -> "código 0x%02X".format(nrc)
        }
    }
}
