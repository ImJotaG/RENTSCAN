package com.imjotag.rentscan.obd

/**
 * Datos en vivo del modo 01 (norma SAE J1979). Cada auto soporta solo algunos:
 * la app le pregunta cuáles tiene y muestra solo esos.
 * A, B, C, D = bytes que devuelve el auto.
 */
object LivePids {

    data class Pid(
        val code: Int,
        val name: String,
        val unit: String,
        val decimals: Int,
        val fast: Boolean = false,           // se lee en cada vuelta (cambia rápido)
        val calc: (IntArray) -> Double
    )

    private fun ab(d: IntArray) = d[0] * 256 + d[1]

    val all = listOf(
        Pid(0x0C, "RPM", "rpm", 0, fast = true) { ab(it) / 4.0 },
        Pid(0x0D, "Velocidad", "km/h", 0, fast = true) { it[0].toDouble() },
        Pid(0x05, "Temp. motor", "°C", 0) { it[0] - 40.0 },
        Pid(0x5C, "Temp. aceite", "°C", 0) { it[0] - 40.0 },
        Pid(0x0F, "Temp. admisión", "°C", 0) { it[0] - 40.0 },
        Pid(0x46, "Temp. exterior", "°C", 0) { it[0] - 40.0 },
        Pid(0x42, "Voltaje módulo", "V", 2) { ab(it) / 1000.0 },
        Pid(0x04, "Carga motor", "%", 0, fast = true) { it[0] * 100 / 255.0 },
        Pid(0x11, "Acelerador", "%", 0, fast = true) { it[0] * 100 / 255.0 },
        Pid(0x49, "Pedal acelerador", "%", 0, fast = true) { it[0] * 100 / 255.0 },
        Pid(0x0B, "Presión admisión", "kPa", 0) { it[0].toDouble() },
        Pid(0x10, "Flujo de aire", "g/s", 1) { ab(it) / 100.0 },
        Pid(0x0E, "Avance encendido", "°", 1) { it[0] / 2.0 - 64 },
        Pid(0x06, "Corrección corta", "%", 1) { (it[0] - 128) * 100 / 128.0 },
        Pid(0x07, "Corrección larga", "%", 1) { (it[0] - 128) * 100 / 128.0 },
        Pid(0x2F, "Combustible", "%", 0) { it[0] * 100 / 255.0 },
        Pid(0x5E, "Consumo", "L/h", 1) { ab(it) / 20.0 },
        Pid(0x0A, "Presión combustible", "kPa", 0) { it[0] * 3.0 },
        Pid(0x33, "Presión barométrica", "kPa", 0) { it[0].toDouble() },
        Pid(0x1F, "Tiempo encendido", "s", 0) { ab(it).toDouble() },
        Pid(0x21, "Km con check", "km", 0) { ab(it).toDouble() },
        Pid(0x31, "Km desde borrado", "km", 0) { ab(it).toDouble() },
        Pid(0xA6, "Odómetro", "km", 1) {
            ((it[0].toLong() shl 24) + (it[1] shl 16) + (it[2] shl 8) + it[3]) / 10.0
        },
    )

    /** Cuántos bytes trae cada respuesta (para no leer basura). */
    fun bytesFor(code: Int): Int = when (code) {
        0x0C, 0x10, 0x1F, 0x21, 0x31, 0x42, 0x5E -> 2
        0xA6 -> 4
        else -> 1
    }

    fun format(p: Pid, v: Double): String =
        if (p.decimals == 0) "%,d".format(Math.round(v)).replace(',', '.')
        else "%.${p.decimals}f".format(v).replace('.', ',')
}
