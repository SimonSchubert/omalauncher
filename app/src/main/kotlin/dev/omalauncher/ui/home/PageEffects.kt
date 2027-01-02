package dev.omalauncher.ui.home

import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlin.math.abs

/** The transforms of home.page-turn's "cube", "depth" and "cards"; "flat" and "curl" are left alone. */
internal fun Modifier.pageEffect(
    pager: PagerState,
    slot: Int,
    turn: String,
): Modifier {
    if (turn != "cube" && turn != "depth" && turn != "cards") return this
    // Under "depth" the next page waits beneath the one leaving.
    val ordered = if (turn == "depth") zIndex(-slot.toFloat()) else this
    // Read inside the layer, so a swipe redraws the pages without recomposing them.
    return ordered.graphicsLayer {
        // 0 for the page at rest, 1 for one a whole page to the right, -1 to the left.
        val at = slot - pager.currentPage - pager.currentPageOffsetFraction
        val away = abs(at).coerceAtMost(1f)
        if (away == 0f) return@graphicsLayer
        when (turn) {
            "cube" -> {
                transformOrigin = TransformOrigin(if (at < 0f) 1f else 0f, 0.5f)
                cameraDistance = 24f * density
                rotationY = 90f * at.coerceIn(-1f, 1f)
            }
            "depth" ->
                if (at > 0f) {
                    translationX = -at * size.width
                    scaleX = 1f - 0.25f * away
                    scaleY = scaleX
                    alpha = 1f - away
                }
            else -> {
                rotationZ = 12f * at.coerceIn(-1f, 1f)
                scaleX = 1f - 0.1f * away
                scaleY = scaleX
                translationY = 0.04f * size.height * away
                alpha = 1f - 0.4f * away
            }
        }
    }
}
