package dev.omalauncher.pp.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchpadScrollTest {
    @Test fun movesBatchedIntoOneEventAllCount() {
        assertEquals(Offset(3f, -18f), touchpadScroll(Offset(1f, -6f), listOf(Offset(1f, -6f), Offset(1f, -6f)), scale = 1f))
    }

    @Test fun aScaledWindowScrollsInItsOwnPixels() {
        assertEquals(Offset(0f, -3f), touchpadScroll(Offset(0f, -6f), emptyList(), scale = 2f))
    }
}
