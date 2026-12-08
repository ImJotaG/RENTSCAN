package com.imjotag.rentscan.obd

/**
 * Código de falla.
 * code: "P0301" o, para UDS, "B1A02-13" (el sufijo es el tipo de falla).
 * kind: GUARDADA (modo 03), PENDIENTE (07), PERMANENTE (0A) o MODULO (UDS 19 02).
 */
data class Dtc(
    val code: String,
    val kind: Kind,
    val module: String,          // dirección de quien la reportó, ej "7E8"
    val status: Int? = null,     // byte de estado UDS
    var description: String? = null
) {
    enum class Kind { GUARDADA, PENDIENTE, PERMANENTE, MODULO }

    /** Sistema por la primera letra. */
    val system: String
        get() = when (code.firstOrNull()) {
            'P' -> "Motor / transmisión"
            'C' -> "Chasis (ABS, dirección)"
            'B' -> "Carrocería (airbag, confort)"
            'U' -> "Red / comunicación"
            else -> "Desconocido"
        }

    /** En UDS el bit 0 del estado = falla presente ahora mismo. */
    val activeNow: Boolean? get() = status?.let { it and 0x01 != 0 }

    /** Bit 3 = confirmada (guardada). */
    val confirmed: Boolean? get() = status?.let { it and 0x08 != 0 }

    companion object {
        private const val LETTERS = "PCBU"

        /** Decodifica 2 bytes OBD2 -> "P0301". Devuelve null si es 0000 (relleno). */
        fun decode2(a: Int, b: Int): String? {
            if (a == 0 && b == 0) return null
            val letter = LETTERS[a shr 6]
            val d1 = (a shr 4) and 0x03
            return "%c%d%X%X%X".format(letter, d1, a and 0x0F, b shr 4, b and 0x0F)
        }

        /** Decodifica 3 bytes UDS -> "B1A02-13". */
        fun decode3(a: Int, b: Int, c: Int): String? {
            val base = decode2(a, b) ?: if (c == 0) return null else "P0000"
            return "%s-%02X".format(base, c)
        }

        /** Es un código de airbag (SRS)? Rango B00xx-B02xx genérico de la norma. */
        fun looksLikeAirbag(code: String): Boolean =
            code.startsWith("B00") || code.startsWith("B01") || code.startsWith("B02")
    }
}
