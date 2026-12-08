package com.imjotag.rentscan.obd

/**
 * Convierte el texto que devuelve el ELM (con cabeceras activadas, ATH1 + ATS1)
 * en mensajes completos agrupados por quién respondió.
 *
 * CAN 11 bits:  "7E8 10 14 49 02 01 57 56 57"  (cabecera = 1 token de 3 caracteres)
 * CAN 29 bits:  "18 DA F1 10 06 43 ..."         (cabecera = 4 bytes)
 * K-Line/J1850: "48 6B 10 43 01 33 00 00 00 00 CS" (3 bytes de cabecera + checksum al final)
 *
 * En CAN se rearman los mensajes ISO-TP (primer frame + frames consecutivos).
 */
object ElmParser {

    enum class Bus { CAN11, CAN29, LEGACY }

    data class Message(val from: String, val data: ByteArray) {
        val hex: String get() = data.joinToString(" ") { "%02X".format(it) }
    }

    private val ERRORS = listOf(
        "NO DATA", "CAN ERROR", "UNABLE TO CONNECT", "BUS INIT", "BUS ERROR",
        "STOPPED", "BUFFER FULL", "FB ERROR", "DATA ERROR", "ERR", "?"
    )

    fun isError(raw: String): Boolean {
        val t = raw.trim().uppercase()
        return t.isEmpty() || ERRORS.any { t.startsWith(it) || t == it }
    }

    fun parse(raw: String, bus: Bus): List<Message> {
        val lines = raw.uppercase()
            .split('\r', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !isError(it) }

        return when (bus) {
            Bus.LEGACY -> parseLegacy(lines)
            else -> parseCan(lines, bus)
        }
    }

    private fun tokens(line: String): List<String> =
        line.split(' ').filter { it.isNotEmpty() }

    private fun isHexByte(t: String) = t.length == 2 && t.all { it in "0123456789ABCDEF" }

    private fun parseCan(lines: List<String>, bus: Bus): List<Message> {
        class Pending(val from: String, val total: Int, val buf: MutableList<Byte>)

        val result = mutableListOf<Message>()
        val pending = LinkedHashMap<String, Pending>()

        for (line in lines) {
            val tk = tokens(line)
            val header: String
            val bytesTk: List<String>
            if (bus == Bus.CAN11) {
                if (tk.isEmpty() || tk[0].length != 3) continue
                header = tk[0]
                bytesTk = tk.drop(1)
            } else {
                if (tk.size < 5 || !tk.take(4).all(::isHexByte)) continue
                header = tk.take(4).joinToString("")
                bytesTk = tk.drop(4)
            }
            if (!bytesTk.all(::isHexByte) || bytesTk.isEmpty()) continue
            val b = bytesTk.map { it.toInt(16) }

            val pci = b[0] shr 4
            when (pci) {
                0 -> { // frame único
                    val len = b[0] and 0x0F
                    val data = b.drop(1).take(len).map { it.toByte() }
                    result += Message(header, data.toByteArray())
                }
                1 -> { // primer frame de un mensaje largo
                    if (b.size < 2) continue
                    val len = ((b[0] and 0x0F) shl 8) or b[1]
                    pending[header] = Pending(header, len, b.drop(2).map { it.toByte() }.toMutableList())
                }
                2 -> { // frame consecutivo
                    val p = pending[header] ?: continue
                    p.buf += b.drop(1).map { it.toByte() }
                    if (p.buf.size >= p.total) {
                        result += Message(header, p.buf.take(p.total).toByteArray())
                        pending.remove(header)
                    }
                }
                else -> { /* 3 = control de flujo, se ignora */ }
            }
        }
        // Mensajes incompletos: se devuelven igual (mejor algo que nada)
        pending.values.forEach { result += Message(it.from, it.buf.toByteArray()) }
        return result
    }

    private fun parseLegacy(lines: List<String>): List<Message> {
        val result = mutableListOf<Message>()
        for (line in lines) {
            val tk = tokens(line)
            if (tk.size < 5 || !tk.all(::isHexByte)) continue
            val b = tk.map { it.toInt(16).toByte() }
            val from = tk[2]                      // dirección de la ECU
            val data = b.subList(3, b.size - 1)   // sin cabecera ni checksum
            result += Message(from, data.toByteArray())
        }
        return result
    }

    /** Convierte "19 02 FF" o "1902FF" a bytes. */
    fun hexToBytes(s: String): ByteArray =
        s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

fun Byte.u(): Int = this.toInt() and 0xFF
