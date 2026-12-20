package dev.omalauncher.pp.ui.voice

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.Palette
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

internal fun DrawScope.pixelRing(
    left: Float,
    top: Float,
    cell: Float,
    count: Int,
    radius: Float,
    back: Color,
    rim: Color,
) {
    val mid = count / 2f
    val dot = Size(cell, cell)
    val shade = rim.copy(alpha = rim.alpha * 0.5f)
    for (y in 0 until count) {
        for (x in 0 until count) {
            val dx = x + 0.5f - mid
            val dy = y + 0.5f - mid
            val d = sqrt(dx * dx + dy * dy)
            if (d >= radius) continue
            val color =
                when {
                    d >= radius - 1f -> rim
                    d >= radius - 2f && (x + y) % 2 == 0 -> shade
                    else -> back
                }
            drawRect(color, Offset(left + x * cell, top + y * cell), dot)
        }
    }
}

@Composable
internal fun PixelBin(
    over: Boolean,
    modifier: Modifier,
) {
    val back = Palette.background.copy(alpha = 0.9f)
    val rim = if (over) Palette.red else Palette.muted
    val mark = if (over) Palette.red else Palette.foreground
    Spacer(
        modifier.drawBehind {
            val cell = BIN_CELL.toPx()
            val count = floor(size.minDimension / cell).toInt()
            if (count < 6) return@drawBehind
            val left = (size.width - count * cell) / 2
            val top = (size.height - count * cell) / 2
            val mid = count / 2f
            pixelRing(left, top, cell, count, mid, back, rim)
            val arm = mid * CROSS
            val dot = Size(cell, cell)
            for (y in 0 until count) {
                for (x in 0 until count) {
                    val dx = x + 0.5f - mid
                    val dy = y + 0.5f - mid
                    if (abs(dx) > arm || abs(dy) > arm) continue
                    if (abs(dx - dy) < 0.75f || abs(dx + dy) < 0.75f) drawRect(mark, Offset(left + x * cell, top + y * cell), dot)
                }
            }
        },
    )
}

private val BIN_CELL = 3.dp

private const val CROSS = 0.42f
