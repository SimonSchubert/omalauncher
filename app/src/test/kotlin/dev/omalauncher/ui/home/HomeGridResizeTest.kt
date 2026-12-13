package dev.omalauncher.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGridResizeTest {
    @Test
    fun rightResizeHandleIncludesTheOuterGrabBoundary() {
        val edges = edgesAt(IntRect(0, 0, 100, 100), Offset(120f, 50f), grab = 20, sideGrab = 30)

        assertTrue(edges.right)
    }
}
