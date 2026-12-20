package dev.omalauncher.pp.graphics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import kotlin.math.roundToInt

class PixelArt(
    val rows: List<String>,
) {
    val cells get() = rows.size

    inline fun runs(draw: (letter: Char, y: Int, from: Int, to: Int) -> Unit) {
        for ((y, row) in rows.withIndex()) {
            var x = 0
            while (x < row.length) {
                var end = x + 1
                while (end < row.length && row[end] == row[x]) end++
                if (row[x] != EMPTY) draw(row[x], y, x, end)
                x = end
            }
        }
    }

    fun edges(size: Float): IntArray {
        val cell = (size / cells).roundToInt().coerceAtLeast(1)
        if (abs(cell * cells - size) > size * MAX_STRETCH) return IntArray(cells + 1) { (it * size / cells).roundToInt() }
        val start = ((size - cell * cells) / 2).roundToInt()
        return IntArray(cells + 1) { start + it * cell }
    }

    companion object {
        const val EMPTY = '.'
        private const val MAX_STRETCH = 0.2f
    }
}

object PixelIcons {
    private const val FILE = "pixel-icons.txt"

    @Volatile private var icons: Map<String, PixelArt>? = null

    fun named(
        context: Context,
        name: String,
    ): PixelArt? = (icons ?: parse(context.assets.open(FILE).bufferedReader().use { it.readText() }).also { icons = it })[name]

    fun parse(text: String): Map<String, PixelArt> =
        text.split("= ").filter { it.isNotBlank() }.associate { part ->
            val lines = part.trim().lines()
            lines.first() to PixelArt(lines.drop(1))
        }
}

class PixelPainter(
    private val art: PixelArt,
) : Painter() {
    private var alpha = 1f
    private var filter: ColorFilter? = null
    private var drawn: Pair<Size, Path>? = null

    override val intrinsicSize = Size.Unspecified

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        filter = colorFilter
        return true
    }

    override fun DrawScope.onDraw() {
        val path = drawn?.takeIf { it.first == size }?.second ?: outline(size).also { drawn = size to it }
        drawPath(path, Color.White, alpha, colorFilter = filter)
    }

    private fun outline(size: Size) =
        Path().apply {
            val side = size.minDimension
            val edges = art.edges(side)
            val left = ((size.width - side) / 2).roundToInt()
            val top = ((size.height - side) / 2).roundToInt()
            art.runs { _, y, from, to ->
                addRect(Rect((left + edges[from]).toFloat(), (top + edges[y]).toFloat(), (left + edges[to]).toFloat(), (top + edges[y + 1]).toFloat()))
            }
        }
}

fun pixelTile(
    art: PixelArt,
    size: Int,
    plate: Int,
    colors: Map<Char, Int>,
): Bitmap {
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (plate != 0) {
        paint.color = plate
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), size * PLATE_RADIUS, size * PLATE_RADIUS, paint)
    }
    val edges = art.edges(size * ART_SIDE)
    val start = (size - edges.last() - edges.first()) / 2
    paint.isAntiAlias = false
    art.runs { letter, y, from, to ->
        paint.color = colors.getValue(letter)
        canvas.drawRect((start + edges[from]).toFloat(), (start + edges[y]).toFloat(), (start + edges[to]).toFloat(), (start + edges[y + 1]).toFloat(), paint)
    }
    return bitmap
}

private const val PLATE_RADIUS = 56f / 256
private const val ART_SIDE = 0.62f
