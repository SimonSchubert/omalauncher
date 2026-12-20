package dev.omalauncher.pp.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperSurfaceTest {
    @Test
    fun anEmptySurfaceHasNothingToDrawOn() {
        assertNull(drawableSize(0, 2176))
        assertNull(drawableSize(1812, 0))
        assertNull(drawableSize(0, 0))
        assertNull(drawableSize(-1, 2176))
    }

    @Test
    fun aSurfaceWithAnAreaKeepsItsSize() {
        assertEquals(1812 to 2176, drawableSize(1812, 2176))
    }
}
