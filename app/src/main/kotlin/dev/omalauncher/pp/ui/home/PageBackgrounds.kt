package dev.omalauncher.pp.ui.home

import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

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

fun withoutCommon(layers: List<BackdropLayer>): List<BackdropLayer> =
    layers.mapIndexedNotNull { i, layer ->
        layer.image?.let {
            val covering = layers.drop(i + 1).filter { above -> above.image == null && above.shift == layer.shift }
            layer.copy(alpha = covering.fold(layer.alpha) { alpha, above -> alpha * (1f - above.alpha) })
        }
    }

fun pageBackdropFile(
    slots: List<File?>,
    slot: Int,
    common: File?,
    pageImagesShown: Boolean,
): File? = slots.getOrNull(slot).takeIf { pageImagesShown } ?: common

fun nearestBackdropFile(
    slots: List<File?>,
    position: Float,
    common: File?,
    pageImagesShown: Boolean,
): File? = pageBackdropFile(slots, position.roundToInt(), common, pageImagesShown)

fun pageBackdropShift(
    slots: List<File?>,
    slot: Int,
    position: Float,
    slide: Boolean,
    commonMoves: Boolean,
    pageImagesShown: Boolean,
): Float {
    if (!slide || !pageImagesShown || slots.isEmpty()) return 0f
    val at = position.coerceIn(0f, (slots.size - 1).toFloat())
    if (slots[floor(at).toInt()] == slots[ceil(at).toInt()]) return 0f
    if (slots.getOrNull(slot) == null && !commonMoves) return 0f
    return slot - at
}
