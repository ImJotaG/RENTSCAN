package com.imjotag.rentscan.obd

/**
 * Marca a partir de los primeros caracteres del VIN (código de fabricante).
 * Solo códigos conocidos; el modelo exacto y la foto vienen del panel.
 */
object Vin {
    private val wmi = listOf(
        "JT" to "Toyota", "9BR" to "Toyota", "8AJ" to "Toyota",
        "KMH" to "Hyundai", "KNA" to "Kia",
        "9BW" to "Volkswagen", "8AW" to "Volkswagen", "WVW" to "Volkswagen", "WV1" to "Volkswagen", "WV2" to "Volkswagen",
        "9BG" to "Chevrolet", "8AG" to "Chevrolet", "KL" to "Chevrolet",
        "9BF" to "Ford", "8AF" to "Ford", "WF0" to "Ford", "1F" to "Ford",
        "93Y" to "Renault", "8A1" to "Renault", "VF1" to "Renault",
        "VF3" to "Peugeot", "8AD" to "Peugeot",
        "VF7" to "Citroën", "935" to "Citroën",
        "9BD" to "Fiat", "8AP" to "Fiat", "ZFA" to "Fiat",
        "JN" to "Nissan", "3N" to "Nissan", "VSK" to "Nissan", "94D" to "Nissan",
        "JH" to "Honda", "93H" to "Honda",
        "JS" to "Suzuki", "JA" to "Mitsubishi", "JM" to "Mazda",
        "WBA" to "BMW", "WAU" to "Audi", "WDD" to "Mercedes-Benz", "W1K" to "Mercedes-Benz",
        "LGX" to "BYD", "LC0" to "BYD", "LSJ" to "MG",
    )

    fun brand(vin: String?): String? {
        val v = vin?.uppercase() ?: return null
        return wmi.firstOrNull { v.startsWith(it.first) }?.second
    }
}
