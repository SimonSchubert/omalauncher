package dev.omalauncher.widgets.runtime

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.omalauncher.widgets.lang.sha256Hex
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.lang.Program
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class WidgetFonts(
    private val program: Program,
    private val services: Services,
    private val report: (String) -> Unit,
) {
    var scope: CoroutineScope? = null

    private val fonts = mutableStateMapOf<String, FontFamily?>()

    /** Main thread only. */
    private val requests = HashSet<String>()

    fun font(src: String): FontFamily? {
        if (src !in requests) {
            // Not from inside a draw: that would write state while drawing.
            scope?.launch {
                if (src in requests) return@launch
                if (requests.size >= MAX_FONTS) {
                    requests.clear()
                    fonts.clear()
                }
                requests.add(src)
                val loaded = withContext(Dispatchers.IO) { runCatching { load(src) } }
                loaded.exceptionOrNull()?.let { report("font '$src' ${it.message ?: it}") }
                fonts[src] = loaded.getOrNull()
            }
        }
        return fonts[src]
    }

    private suspend fun load(src: String): FontFamily? {
        val file =
            when {
                src.startsWith("asset:") -> program.asset(src.removePrefix("asset:"))?.let(::kept)
                src.startsWith("https://") -> services.remoteFile(src)
                else -> services.guestFile(src)?.takeIf { it.isFile }
            } ?: throw IllegalStateException(if (src.startsWith("https://")) "couldn't be downloaded" else "couldn't be found")
        if (file.length() > MAX_FILE_BYTES) throw IllegalStateException("is over ${MAX_FILE_BYTES shr 20} MB")
        val bytes = file.readBytes()
        if (bytes.size < 12) throw IllegalStateException("isn't a font")
        when (String(bytes, 0, 4, Charsets.ISO_8859_1)) {
            "\u0000\u0001\u0000\u0000", "OTTO", "true", "ttcf" -> {}
            "wOFF", "wOF2" -> throw IllegalStateException("is a WOFF web font, which Android can't read; use the TTF or OTF")
            else -> throw IllegalStateException("isn't a TTF or OTF font")
        }
        android.graphics.fonts.Font.Builder(file).build()
        // Compose picks a face per weight by fontWeight; one face alone it makes bold and italic itself.
        val axis = weightAxis(bytes) ?: return FontFamily(Font(file))
        val weights = (100..900 step 100).map { it.coerceIn(axis.first, axis.last) }.distinct()
        return FontFamily(weights.map { w -> Font(file, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) })
    }

    /** Android loads fonts from files. */
    private fun kept(bytes: ByteArray): File {
        val file = File(File(System.getProperty("java.io.tmpdir"), "owl-fonts").apply { mkdirs() }, sha256Hex(bytes))
        if (file.length() != bytes.size.toLong()) writeAtomically(file, bytes)
        return file
    }

    private companion object {
        private const val MAX_FONTS = 8

        private const val MAX_FILE_BYTES = 8 shl 20
    }
}

/** From the font's fvar table. In a collection (ttcf) only plain fonts are looked at. */
internal fun weightAxis(bytes: ByteArray): IntRange? {
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
    if (b.getInt(0) == 0x74746366) return null
    val tables = b.getShort(4).toInt() and 0xffff
    for (i in 0 until tables) {
        val record = 12 + 16 * i
        if (record + 16 > bytes.size) return null
        if (b.getInt(record) != 0x66766172) continue
        val fvar = b.getInt(record + 8)
        if (fvar < 0 || fvar + 16 > bytes.size) return null
        val axes = fvar + (b.getShort(fvar + 4).toInt() and 0xffff)
        val count = b.getShort(fvar + 8).toInt() and 0xffff
        val size = b.getShort(fvar + 10).toInt() and 0xffff
        for (a in 0 until count) {
            val at = axes + a * size
            if (at + 20 > bytes.size) return null
            if (b.getInt(at) != 0x77676874) continue
            // Fixed 16.16: the minimum, default and maximum.
            val min = b.getInt(at + 4) shr 16
            val max = b.getInt(at + 12) shr 16
            return if (min < max) min..max else null
        }
        return null
    }
    return null
}
