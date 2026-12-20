package dev.omalauncher.pp.ui.home

import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

sealed interface PageBackground {
    data class Image(val file: File) : PageBackground

    data class Animated(val file: String) : PageBackground
}

data class BackdropLayer(val background: PageBackground?, val alpha: Float, val shift: Float)

fun backdropLayers(
    slots: List<PageBackground?>,
    position: Float,
    slide: Boolean,
    ready: (PageBackground) -> Boolean,
): List<BackdropLayer> {
    if (slots.isEmpty()) return emptyList()
    val at = position.coerceIn(0f, (slots.size - 1).toFloat())
    val low = floor(at).toInt()
    val high = ceil(at).toInt()
    val fraction = at - low
    fun backgroundAt(slot: Int): PageBackground? = slots[slot]?.takeIf(ready)
    val first = backgroundAt(low)
    val second = backgroundAt(high)
    if (low == high || first == second) return listOf(BackdropLayer(first, 1f, 0f))
    return if (slide) {
        listOf(BackdropLayer(first, 1f, -fraction), BackdropLayer(second, 1f, 1f - fraction))
    } else {
        listOf(BackdropLayer(first, 1f, 0f), BackdropLayer(second, fraction, 0f))
    }
}

fun slotBackground(pages: List<Int>, backgroundOf: (Int) -> PageBackground?): PageBackground? =
    pages.firstNotNullOfOrNull(backgroundOf)

fun withoutCommon(layers: List<BackdropLayer>): List<BackdropLayer> =
    layers.mapIndexedNotNull { i, layer ->
        layer.background?.let {
            val covering = layers.drop(i + 1).filter { above -> above.background == null && above.shift == layer.shift }
            layer.copy(alpha = covering.fold(layer.alpha) { alpha, above -> alpha * (1f - above.alpha) })
        }
    }

fun pageBackdropFile(
    slots: List<PageBackground?>,
    slot: Int,
    common: File?,
    pageImagesShown: Boolean,
): File? =
    if (!pageImagesShown) {
        common
    } else {
        when (val background = slots.getOrNull(slot)) {
            is PageBackground.Image -> background.file
            is PageBackground.Animated -> null
            null -> common
        }
    }

fun nearestBackdropFile(
    slots: List<PageBackground?>,
    position: Float,
    common: File?,
    pageImagesShown: Boolean,
): File? = pageBackdropFile(slots, position.roundToInt(), common, pageImagesShown)

fun pageBackdropShift(
    slots: List<PageBackground?>,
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

fun resolvePageBackground(
    name: String?,
    wallpapers: Set<String>,
    image: (String) -> File?,
    commonAnimated: String?,
    live: Boolean,
): PageBackground? =
    when {
        name == null -> null
        name.endsWith(".owl") ->
            if (name in wallpapers && !(live && name == commonAnimated)) PageBackground.Animated(name) else null
        else -> image(name)?.let { PageBackground.Image(it) }
    }

fun commonCovered(layers: List<BackdropLayer>): Boolean = layers.isNotEmpty() && layers.all { it.background != null }
