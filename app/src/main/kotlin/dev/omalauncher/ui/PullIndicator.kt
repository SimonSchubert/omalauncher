package dev.omalauncher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.unit.dp
import dev.omalauncher.theme.Palette

fun DrawScope.drawPullIndicator(
    painter: VectorPainter,
    distance: Float,
    threshold: Float,
    refreshing: Boolean,
    spin: Float,
) {
    if (distance <= 0f) return
    val disc = 36.dp.toPx()
    val icon = 20.dp.toPx()
    val progress = (distance / threshold).coerceAtMost(1f)
    val angle = if (refreshing) spin else progress * 270f
    val ready = refreshing || distance >= threshold
    clipRect {
        translate(size.width / 2 - disc / 2, distance - disc) {
            drawCircle(Palette.surface, disc / 2, Offset(disc / 2, disc / 2), alpha = progress)
            rotate(angle, Offset(disc / 2, disc / 2)) {
                translate((disc - icon) / 2, (disc - icon) / 2) {
                    with(painter) { draw(Size(icon, icon), progress, ColorFilter.tint(if (ready) Palette.accent else Palette.muted)) }
                }
            }
        }
    }
}
