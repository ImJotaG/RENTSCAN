package com.imjotag.rentscan.uds

/**
 * Nombres por defecto para direcciones conocidas.
 * Solo las que son estándar de la norma; el resto se nombra desde el panel PHP
 * y se guarda en el perfil del modelo (así la app "aprende").
 */
object KnownModules {
    private val table = mapOf(
        "7E0" to "Motor (ECM)",
        "7E1" to "Transmisión (TCM)",
        "18DA10F1" to "Motor (ECM)",
        "18DA18F1" to "Transmisión (TCM)",
    )

    fun guess(requestId: String): String = table[requestId.uppercase()] ?: ""
}
