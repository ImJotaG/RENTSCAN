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

    /**
     * Configura el ELM y espera a que el auto responda (hasta [waitMs]).
     * Mientras el contacto no esté puesto, el ELM contesta "UNABLE TO CONNECT":
     * se reintenta cada 2 segundos. [onWait] recibe los segundos que van.
     */
    suspend fun init(waitMs: Long = 120_000, cancelled: () -> Boolean = { false }, onWait: (Int) -> Unit = {}) {
        elm.send("ATZ", 5000)
        elm.send("ATE0")   // sin eco
        elm.send("ATL0")   // sin saltos de línea extra
        elm.send("ATS1")   // con espacios
        elm.send("ATH1")   // con cabeceras (para saber qué módulo responde)
        elm.send("ATAT1")  // tiempos adaptativos
        elm.send("ATSP0")  // protocolo automático
        val start = System.currentTimeMillis()
        while (true) {
            val probe = elm.send("0100", 15000)
            if (probe.contains("41 00") || probe.contains("4100")) break
            val secs = ((System.currentTimeMillis() - start) / 1000).toInt()
            if (cancelled()) throw IllegalStateException("Cancelado")
            if (System.currentTimeMillis() - start > waitMs) {
                throw IllegalStateException("El auto no respondió en ${waitMs / 1000} segundos. ¿Contacto puesto? (${probe.take(40)})")
            }
            onWait(secs)
            kotlinx.coroutines.delay(2000)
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

    val isCan get() = bus != Bus.LEGACY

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

    /** Modo 09 PID 02: número de chasis (VIN). Algunos autos no lo informan. */
    suspend fun readVin(): String? {
        val bytes = mutableListOf<Int>()
        for (m in ElmParser.parse(elm.send("0902", 6000), bus)) {
            val d = m.data.map { it.u() }
            if (d.size < 3 || d[0] != 0x49 || d[1] != 0x02) continue
            bytes += d.drop(3)
        }
        val vin = bytes.filter { it in 0x30..0x5A }.map { it.toChar() }.joinToString("")
        return if (vin.length >= 17) vin.takeLast(17) else null
    }

    // ---------- datos en vivo ----------

    /** Pregunta al auto qué datos soporta (0100, 0120, 0140… cada uno trae 32 bits). */
    suspend fun supportedPids(): Set<Int> {
        val out = mutableSetOf<Int>()
        var base = 0x00
        while (base <= 0xC0) {
            val d = readPid(base, 4) ?: break
            val bits = (d[0].toLong() shl 24) or (d[1].toLong() shl 16) or (d[2].toLong() shl 8) or d[3].toLong()
            for (i in 1..32) {
                if (bits and (1L shl (32 - i)) != 0L) out += base + i
            }
            if (!out.contains(base + 0x20)) break   // no hay más páginas
            base += 0x20
        }
        return out
    }

    /** Lee un dato del modo 01. Devuelve los bytes A, B, C… o null si no respondió. */
    suspend fun readPid(code: Int, bytes: Int): IntArray? {
        val raw = elm.send("01%02X".format(code), 3000)
        for (m in ElmParser.parse(raw, bus)) {
            val d = m.data.map { it.u() }
            if (d.size >= 2 + bytes && d[0] == 0x41 && d[1] == code) {
                return d.subList(2, 2 + bytes).toIntArray()
            }
        }
        return null
    }

    /** Estado del check (0101): encendido o no, y cuántas fallas guardadas. */
    suspend fun milStatus(): Pair<Boolean, Int>? {
        val d = readPid(0x01, 4) ?: return null
        return (d[0] and 0x80 != 0) to (d[0] and 0x7F)
    }

    /** Voltaje de la batería medido por el propio ELM, ej "12.6V". */
    suspend fun batteryVoltage(): String = elm.send("ATRV", 1500).trim()
}
