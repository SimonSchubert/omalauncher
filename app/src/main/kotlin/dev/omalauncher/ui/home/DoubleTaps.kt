package dev.omalauncher.ui.home

import androidx.compose.ui.geometry.Offset

internal class DoubleTaps(
    private val timeoutMillis: Long,
    private val slop: Float,
) {
    private var lastUpAt = NONE
    private var lastAt = Offset.Zero

    fun tap(
        downAt: Long,
        upAt: Long,
        at: Offset,
    ): Boolean {
        val second = lastUpAt != NONE && downAt - lastUpAt in 0..timeoutMillis && (at - lastAt).getDistance() <= slop
        if (second) {
            lastUpAt = NONE
        } else {
            lastUpAt = upAt
            lastAt = at
        }
        return second
    }

    fun reset() {
        lastUpAt = NONE
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

internal sealed interface Press {
    data object Held : Press

    class Tapped(
        val at: Offset,
        val upAt: Long,
    ) : Press

    data object Other : Press
}
