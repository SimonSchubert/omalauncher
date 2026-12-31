package dev.omalauncher.wayland

import android.util.Log
import java.io.File
import java.io.IOException

/** Spare keys bound to characters US keys can't type, the way wtype does it. */
class Keymap(
    base: String,
    private val dir: File,
) {
    private val keycodes: String
    private val symbols: String
    private val rest: String

    private val bound = LinkedHashMap<Int, Int>(SLOTS, 0.75f, true)

    private var generation = 0

    init {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    /** Clients parse the keymap as a C string. */
    var file: File = write(base)
        private set

    init {
        val keycodesEnd = base.indexOf("\n};", base.indexOf("xkb_keycodes"))
        val symbolsEnd = base.indexOf("\n};", base.indexOf("xkb_symbols"))
        require(keycodesEnd in 0 until symbolsEnd) { "unexpected keymap layout" }
        keycodes =
            base.substring(0, keycodesEnd).replace(Regex("maximum\\s*=\\s*\\d+;")) {
                "maximum = ${FIRST_SLOT + SLOTS - 1 + 8};"
            }
        symbols = base.substring(keycodesEnd, symbolsEnd)
        rest = base.substring(symbolsEnd)
    }

    fun slotFor(codePoint: Int): Pair<Int, Boolean>? {
        bound[codePoint]?.let { return FIRST_SLOT + it to false }
        val evicted = if (bound.size < SLOTS) null else bound.entries.first().toPair()
        evicted?.let { bound.remove(it.first) }
        val slot = evicted?.second ?: bound.size
        bound[codePoint] = slot
        try {
            file = write(render())
        } catch (e: IOException) {
            Log.w("wl.input", "cannot write the keymap", e)
            bound.remove(codePoint)
            evicted?.let { (oldest, was) -> bound[oldest] = was }
            return null
        }
        return FIRST_SLOT + slot to true
    }

    private fun render() =
        buildString {
            append(keycodes)
            for (slot in bound.values) append("\n\t<OW$slot> = ${FIRST_SLOT + slot + 8};")
            append(symbols)
            for ((cp, slot) in bound) append("\n\tkey <OW$slot> { [ U${"%04X".format(cp)} ] };")
            append(rest)
        }

    private fun write(text: String): File {
        val f = File(dir, "keymap-$generation.xkb")
        f.writeBytes(text.toByteArray() + 0)
        File(dir, "keymap-${generation - 1}.xkb").delete()
        generation++
        return f
    }

    private companion object {
        /** Past evdev's KEY_MAX (0x2ff). */
        const val FIRST_SLOT = 0x300
        const val SLOTS = 32
    }
}
