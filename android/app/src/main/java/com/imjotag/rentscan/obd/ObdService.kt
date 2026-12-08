package com.imjotag.rentscan.obd

import com.imjotag.rentscan.bt.ElmConnection
import com.imjotag.rentscan.obd.ElmParser.Bus

/**
 * OBD2 genérico: fallas de motor. Funciona en cualquier auto con OBD2.
 */
class ObdService(val elm: ElmConnection) {

    var bus: Bus = Bus.CAN11
        private set
    var protocol: String = ""
        private set
    var voltage: String = ""
        private set

    /** Configura el ELM y detecta el protocolo del auto. */
    suspend fun init() {
        elm.send("ATZ", 5000)
        elm.send("ATE0")   // sin eco
        elm.send("ATL0")   // sin saltos de línea extra
        elm.send("ATS1")   // con espacios
        elm.send("ATH1")   // con cabeceras (para saber qué módulo responde)
        elm.send("ATAT1")  // tiempos adaptativos
        elm.send("ATSP0")  // protocolo automático
        val probe = elm.send("0100", 15000)
        if (!probe.contains("41")) {
            throw IllegalStateException("El auto no responde. ¿Contacto puesto? (${probe.take(40)})")
        }
        val pn = elm.send("ATDPN").trim().trimStart('A').firstOrNull() ?: '0'
        bus = when (pn) {
            '6', '8', 'B' -> Bus.CAN11
            '7', '9', 'C' -> Bus.CAN29
            else -> Bus.LEGACY
        }
        protocol = elm.send("ATDP")
        voltage = elm.send("ATRV")
    }

    private val isCan get() = bus != Bus.LEGACY

    /** Modo 03 / 07 / 0A. */
    suspend fun readDtcs(kind: Dtc.Kind): List<Dtc> {
        val (cmd, sid) = when (kind) {
            Dtc.Kind.GUARDADA -> "03" to 0x43
            Dtc.Kind.PENDIENTE -> "07" to 0x47
            Dtc.Kind.PERMANENTE -> "0A" to 0x4A
            else -> error("No soportado")
        }
        val out = mutableListOf<Dtc>()
        for (m in ElmParser.parse(elm.send(cmd, 5000), bus)) {
            val d = m.data.map { it.u() }
            if (d.isEmpty() || d[0] != sid) continue
            // En CAN viene un byte con la cantidad; en K-Line no.
            var i = if (isCan) 2 else 1
            while (i + 1 < d.size) {
                Dtc.decode2(d[i], d[i + 1])?.let {
                    out += Dtc(it, kind, m.from, description = Descripciones.get(it))
                }
                i += 2
            }
        }
        return out.distinctBy { it.code + it.module }
    }

    suspend fun readAll(): List<Dtc> =
        readDtcs(Dtc.Kind.GUARDADA) +
            readDtcs(Dtc.Kind.PENDIENTE) +
            runCatching { readDtcs(Dtc.Kind.PERMANENTE) }.getOrDefault(emptyList())

    /** Modo 04: borra fallas de motor y apaga el check. */
    suspend fun clear(): Boolean = elm.send("04", 8000).contains("44")
}
