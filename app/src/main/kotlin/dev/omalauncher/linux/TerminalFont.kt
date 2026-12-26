package dev.omalauncher.linux

import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.R
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.wayland.XdgToplevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * foot reads foot.ini's include of [PATH] as it starts: one already open catches up on the size when it's shown
 * again, with its own zoom keys ([catchUp]), but keeps its family.
 */
@MainThread
class TerminalFont(
    private val proot: Proot,
    private val style: StyleStore,
) {
    val family get() = style.style[Style.TERMINAL_FONT]

    val em get() = style.style[Style.TERMINAL_TEXT].toFloat()

    var families by mutableStateOf(listOf(family))
        private set

    var size by mutableDoubleStateOf(DEFAULT_SIZE)
        private set

    private var scale = 1

    private var density = 0f
    private var fontScale = 1f

    private var widthPx = 0

    private val ownSize = HashSet<String>()

    private val shown = WeakHashMap<XdgToplevel, Double>()

    private var written: String? = null

    /** [scale] is the integer wl_output scale foot multiplies point sizes by. */
    fun update(
        density: Float,
        fontScale: Float,
        scale: Int,
        widthPx: Int,
    ) {
        this.density = density
        this.fontScale = fontScale
        this.scale = scale
        this.widthPx = widthPx
        write()
    }

    suspend fun refreshFamilies() {
        val found =
            withContext(Dispatchers.IO) {
                sortedSetOf<String>().also { found ->
                    runCatching { proot.run(LIST_FAMILIES) { it.trim().takeIf(::isTextFont)?.let(found::add) } }
                        .onFailure { Log.w(TAG, "can't list fonts", it) }
                }
            }
        families = (found + family).sorted()
    }

    fun optionFor(
        appId: String,
        command: String?,
    ): String {
        val fit = sizeOf(command)
        if (fit == null) {
            ownSize -= appId
            return ""
        }
        ownSize += appId
        return " -o " + shellQuote("main.font=$family:size=${format(fit)}")
    }

    fun sizeOf(command: String?): Double? {
        val fit = if (command == "btop") fitting(BTOP_COLUMNS, widthPx, scale, size) else size
        return fit.takeIf { it < size }
    }

    fun hasOwnSize(appId: String) = appId in ownSize

    fun track(window: XdgToplevel) {
        shown[window] = size
    }

    fun catchUp(window: XdgToplevel): Int {
        val at = shown[window] ?: return 0
        val steps = ((size - at) / STEP).roundToInt()
        shown[window] = at + steps * STEP
        return steps
    }

    fun columns(widthPx: Int) = columns(widthPx, scale, size)

    val emPx get() = emPx(size)

    fun emPx(points: Double) = (points * PX_PER_PT * scale).toFloat()

    val padPx get() = PAD * scale

    fun write() {
        if (density == 0f) return
        size = pointSize(density, fontScale, scale, em)
        val content = "[main]\nfont=$family:size=${format(size)}\n"
        val file = File(proot.home, PATH.removePrefix("~/"))
        if (content == written && file.isFile) return
        written = content
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(content)
        }.onFailure {
            written = null
            Log.w(TAG, "can't write the terminal font", it)
        }
    }

    companion object {
        const val PATH = "~/.local/state/omalauncher/foot-font.ini"

        /** omarchy-font-list's: one family per monospace font file. */
        private const val LIST_FAMILIES = "fc-list :spacing=100 -f '%{family[0]}\\n'"

        /** foot's font-size-adjustment: what its Ctrl+= and Ctrl+- change the size by, in points. */
        const val STEP = 0.5

        /** foot's pixels per point at scale 1 (96 dpi, without dpi-aware). */
        private const val PX_PER_PT = 96f / 72f

        /** JetBrains Mono's advance, in ems. */
        private const val ADVANCE = 0.6f

        private const val PAD = 8

        private const val BTOP_COLUMNS = 80

        private const val DEFAULT_SIZE = 8.0
        private const val MIN_SIZE = 4.0
        private const val MAX_SIZE = 40.0
        private const val TAG = "terminal-font"

        /**
         * The point size that draws an em of [em] dp, times [fontScale], in a
         * foot at integer [scale] on a screen of [density]: foot multiplies
         * points by the scale, which rounds the density down (2.625 -> 2).
         * In half points, as foot.ini sizes go.
         */
        fun pointSize(
            density: Float,
            fontScale: Float,
            scale: Int,
            em: Float = TerminalText.Default.em,
        ): Double = (halves(em * fontScale * density / (scale * PX_PER_PT))).coerceIn(MIN_SIZE, MAX_SIZE)

        /** The columns across [widthPx] at [size]: foot rounds each cell to whole pixels. */
        fun columns(
            widthPx: Int,
            scale: Int,
            size: Double,
        ): Int {
            val cell = (ADVANCE * size * PX_PER_PT * scale).roundToInt().coerceAtLeast(1)
            return (widthPx - 2 * PAD * scale) / cell
        }

        fun fitting(
            columns: Int,
            widthPx: Int,
            scale: Int,
            size: Double,
        ): Double {
            val cellPerPt = ADVANCE * PX_PER_PT * scale
            val fit = (widthPx - 2 * PAD * scale) / (cellPerPt * (columns + 1)).toDouble()
            return minOf(size, floor(fit * 2.0) / 2).coerceAtLeast(MIN_SIZE)
        }

        fun isTextFont(family: String) = family.isNotEmpty() && !Regex("emoji|signwriting|omarchy|symbols", RegexOption.IGNORE_CASE).containsMatchIn(family)

        fun format(size: Double): String = String.format(Locale.ROOT, "%.1f", size)

        private fun halves(pt: Float) = (pt * 2).roundToInt() / 2.0
    }
}

enum class TerminalText(
    val id: String,
    @StringRes val label: Int,
    val em: Float,
) {
    Smaller("smaller", R.string.style_text_smaller, 10f),

    Default("default", R.string.style_text_default, 12f),
    Larger("larger", R.string.style_text_larger, 14f),
    ;

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Default
    }
}
