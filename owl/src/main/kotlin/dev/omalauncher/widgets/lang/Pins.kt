package dev.omalauncher.widgets.lang

object Pins {
    private val HEX = Regex("[0-9a-f]{64}")

    /** Accepts openssl's form, with colons or spaces. */
    fun normalize(pin: String): String? = pin.lowercase().filter { it != ':' && !it.isWhitespace() }.takeIf { HEX.matches(it) }

    fun of(der: ByteArray): String = sha256Hex(der)
}
