package dev.omalauncher.pp.graphics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperPositionTest {
    private fun xAt(offset: Float) = placeWallpaper(3232, 1818, 1080, 2424, offset).x

    @Test
    fun `equal swipe steps move the wallpaper equally, however small`() {
        val steps = (0..200).map { xAt(0.5f + it * 0.0005f) }.zipWithNext { a, b -> a - b }
        steps.forEach { assertEquals(540 * 0.0005f, it, 0.01f) }
    }

    @Test
    fun `the wallpaper covers the screen at both ends`() {
        for ((bmpW, bmpH) in listOf(3232 to 1818, 1818 to 3232, 1080 to 2424, 1100 to 2424)) {
            for (offset in listOf(-1f, 0f, 0.5f, 1f, 2f)) {
                val at = placeWallpaper(bmpW, bmpH, 1080, 2424, offset)
                assertTrue(at.x <= 0.01f && at.x + bmpW * at.scale >= 1079.99f)
                assertTrue(at.y <= 0.01f && at.y + bmpH * at.scale >= 2423.99f)
            }
        }
    }

    @Test
    fun `half way is the middle`() {
        val at = placeWallpaper(3232, 1818, 1080, 2424, 0.5f)
        assertEquals((1080 - 3232 * at.scale) / 2, at.x, 0.01f)
    }
}
