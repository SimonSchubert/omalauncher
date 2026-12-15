package dev.omalauncher.ui.terminal

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.util.Log
import androidx.annotation.WorkerThread
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.run
import dev.omalauncher.linux.shellQuote
import java.io.File

/** foot finds Claude Code's ⏵ and Nerd Font icons in fontconfig's fallback list for the family. */
class TerminalFaces(
    val regular: Typeface,
    val bold: Typeface,
    val italic: Typeface,
    val boldItalic: Typeface,
) {
    fun of(
        bold: Boolean,
        italic: Boolean,
    ) = when {
        bold && italic -> boldItalic
        bold -> this.bold
        italic -> this.italic
        else -> regular
    }

    companion object {
        private const val TAG = "terminal-faces"

        val Fallback =
            TerminalFaces(
                Typeface.MONOSPACE,
                Typeface.create(Typeface.MONOSPACE, Typeface.BOLD),
                Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC),
                Typeface.create(Typeface.MONOSPACE, Typeface.BOLD_ITALIC),
            )

        private const val FALLBACKS = 12

        private fun script(family: String): String {
            val f = shellQuote(family)
            return "for s in '' ':bold' ':italic' ':bold:italic'; do fc-match -f '%{file}\\n' $f\"\$s\"; done; " +
                "fc-match -s -f '%{file}\\n' $f"
        }

        private val STAMPED =
            listOf(
                "/etc/fonts",
                "/etc/fonts/conf.d",
                "/var/cache/fontconfig",
                "/usr/share/fonts",
                "${Proot.GUEST_HOME}/.cache/fontconfig",
                "${Proot.GUEST_HOME}/.config/fontconfig",
                "${Proot.GUEST_HOME}/.config/fontconfig/fonts.conf",
                "${Proot.GUEST_HOME}/.local/share/fonts",
            )

        @WorkerThread
        fun stamp(proot: Proot) = STAMPED.joinToString(" ") { proot.hostFile(it).lastModified().toString() }

        @WorkerThread
        fun ask(
            proot: Proot,
            family: String,
        ): List<String>? {
            val files = ArrayList<String>()
            return runCatching { proot.run(script(family)) { line -> files += line.trim() } }
                .onFailure { Log.w(TAG, "can't ask fontconfig", it) }
                .map { files.takeIf { it.size >= 4 } }
                .getOrNull()
        }

        @WorkerThread
        fun build(
            proot: Proot,
            family: String,
            files: List<String>,
        ): TerminalFaces {
            if (files.size < 4) return Fallback
            val (regular, bold, italic, boldItalic) = files.take(4).map { it.takeIf(String::isNotEmpty)?.let(proot::hostFile) }
            val base = regular?.let(::font) ?: return Fallback
            val own = setOf(regular, bold, italic, boldItalic)
            val fallbacks =
                files
                    .drop(4)
                    .asSequence()
                    .filter { it.isNotEmpty() }
                    .map(proot::hostFile)
                    .filter { it !in own }
                    .distinct()
                    .take(FALLBACKS)
                    .mapNotNull { file -> font(file)?.let { FontFamily.Builder(it).build() } }
                    .toList()
            fun face(
                file: File?,
                weight: Int,
                slant: Int,
            ): Typeface {
                val style = FontStyle(weight, slant)
                // Android makes the regular one bold or slanted itself.
                val own = file?.takeIf { it != regular }?.let { font(it, weight, slant) }
                val fonts = FontFamily.Builder(base)
                if (own != null) runCatching { fonts.addFont(own) }
                return runCatching {
                    val builder = Typeface.CustomFallbackBuilder(fonts.build()).setStyle(style).setSystemFallback("monospace")
                    fallbacks.forEach(builder::addCustomFallback)
                    builder.build()
                }.getOrElse {
                    Log.w(TAG, "can't build $family", it)
                    Typeface.MONOSPACE
                }
            }
            return TerminalFaces(
                face(null, FontStyle.FONT_WEIGHT_NORMAL, FontStyle.FONT_SLANT_UPRIGHT),
                face(bold, FontStyle.FONT_WEIGHT_BOLD, FontStyle.FONT_SLANT_UPRIGHT),
                face(italic, FontStyle.FONT_WEIGHT_NORMAL, FontStyle.FONT_SLANT_ITALIC),
                face(boldItalic, FontStyle.FONT_WEIGHT_BOLD, FontStyle.FONT_SLANT_ITALIC),
            )
        }

        private fun font(
            file: File,
            weight: Int? = null,
            slant: Int? = null,
        ): Font? =
            runCatching {
                Font.Builder(file).apply {
                    weight?.let(::setWeight)
                    slant?.let(::setSlant)
                }.build()
            }.onFailure { Log.w(TAG, "can't read $file", it) }.getOrNull()
    }
}

/** As foot.ini gets them from the Omarchy theme (GuestThemeConfig's footColors). All ARGB. */
class TerminalColors(
    val foreground: Int,
    val background: Int,
    val cursor: Int,
    val cursorText: Int,
    val palette: IntArray,
    val selectionBackground: Int,
    val selectionForeground: Int,
) {
    override fun equals(other: Any?) =
        other is TerminalColors && foreground == other.foreground && background == other.background && cursor == other.cursor &&
            cursorText == other.cursorText && palette.contentEquals(other.palette) &&
            selectionBackground == other.selectionBackground && selectionForeground == other.selectionForeground

    override fun hashCode() = palette.contentHashCode() * 31 + foreground * 7 + background

    companion object {
        private val XTERM =
            intArrayOf(
                0x000000, 0xcd0000, 0x00cd00, 0xcdcd00, 0x0000ee, 0xcd00cd, 0x00cdcd, 0xe5e5e5,
                0x7f7f7f, 0xff0000, 0x00ff00, 0xffff00, 0x5c5cff, 0xff00ff, 0x00ffff, 0xffffff,
            )

        /** An Omarchy theme's resolved colours: "#rrggbb" by name. */
        fun from(theme: Map<String, String>): TerminalColors {
            fun color(name: String) = theme[name]?.let(::parse)
            val palette = IntArray(16) { color("color$it") ?: (0xff000000.toInt() or XTERM[it]) }
            val fg = color("foreground") ?: palette[7]
            val bg = color("background") ?: palette[0]
            val accent = color("accent") ?: color("blue") ?: fg
            return TerminalColors(fg, bg, color("cursor") ?: fg, bg, palette, accent, bg)
        }

        fun parse(hex: String): Int? {
            val h = hex.trim().removePrefix("#").removePrefix("0x")
            if (h.length != 6) return null
            return h.toLongOrNull(16)?.let { (0xff000000 or it).toInt() }
        }
    }
}
