package dev.omalauncher.pp.ui.home

import java.io.File
import kotlin.math.ceil
import kotlin.math.floor

data class BackdropLayer(val image: File?, val alpha: Float, val shift: Float)

fun backdropLayers(
    slots: List<File?>,
    position: Float,
    slide: Boolean,
    ready: (File) -> Boolean,
): List<BackdropLayer> {
    if (slots.isEmpty()) return emptyList()
    val at = position.coerceIn(0f, (slots.size - 1).toFloat())
    val low = floor(at).toInt()
    val high = ceil(at).toInt()
    val fraction = at - low
    fun imageAt(slot: Int): File? = slots[slot]?.takeIf(ready)
    val first = imageAt(low)
    val second = imageAt(high)
    if (low == high || first == second) return listOf(BackdropLayer(first, 1f, 0f))
    return if (slide) {
        listOf(BackdropLayer(first, 1f, -fraction), BackdropLayer(second, 1f, 1f - fraction))
    } else {
        listOf(BackdropLayer(first, 1f, 0f), BackdropLayer(second, fraction, 0f))
    }
}

fun slotImage(pages: List<Int>, imageOf: (Int) -> File?): File? =
    pages.firstNotNullOfOrNull(imageOf)
