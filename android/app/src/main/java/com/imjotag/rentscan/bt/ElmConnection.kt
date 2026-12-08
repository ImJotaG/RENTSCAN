package com.imjotag.rentscan.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Conexión con un ELM327 por Bluetooth clásico (perfil SPP = puerto serie).
 * El ELM recibe texto terminado en '\r' y contesta texto terminado con el prompt '>'.
 */
class ElmConnection(private val device: BluetoothDevice) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private val mutex = Mutex()

    /** Log de todo lo que va y viene, útil para depurar autos raros. */
    val log = ArrayDeque<String>()

    val isConnected: Boolean get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    suspend fun connect() = withContext(Dispatchers.IO) {
        // En Android 12+ cancelar la búsqueda pide otro permiso; si no lo hay, se sigue igual
        try { BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery() } catch (_: SecurityException) {}
        val s = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
        } catch (e: IOException) {
            // Algunos clones solo aceptan el canal 1 por reflexión
            val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            (m.invoke(device, 1) as BluetoothSocket).also { it.connect() }
        }
        socket = s
        input = s.inputStream
        output = s.outputStream
    }

    fun close() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }

    /**
     * Manda un comando y devuelve la respuesta sin el prompt.
     * @param timeoutMs tiempo máximo esperando el '>'
     */
    suspend fun send(cmd: String, timeoutMs: Long = 4000): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val out = output ?: throw IOException("No conectado")
            val inp = input ?: throw IOException("No conectado")

            // Vaciar basura pendiente
            while (inp.available() > 0) inp.read()

            out.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
            out.flush()

            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (inp.available() > 0) {
                    val c = inp.read()
                    if (c < 0) break
                    if (c.toChar() == '>') break
                    sb.append(c.toChar())
                } else {
                    Thread.sleep(5)
                }
            }
            val resp = sb.toString()
                .replace("SEARCHING...", "")
                .replace("\u0000", "")
                .trim()
            addLog("> $cmd")
            addLog("< ${resp.replace("\r", " | ")}")
            resp
        }
    }

    private fun addLog(line: String) {
        log.addLast(line)
        while (log.size > 400) log.removeFirst()
    }
}
