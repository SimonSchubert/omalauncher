package dev.omalauncher.pp.graphics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenScaleTest {
    @Test fun aPhotoFillsTheScreenByItsShortSide() {
        assertEquals(0.6f, screenScale(4000, 3000, 1800), 1e-6f)
    }

    @Test fun aSmallImageIsntShrunk() {
        assertTrue(screenScale(800, 600, 1800) >= 1f)
    }

    @Test fun aPanoramaStaysWithinATexture() {
        val scale = screenScale(20000, 2000, 1800)
        assertTrue(20000 * scale <= 8192f)
        assertTrue(scale < 1f)
    }

    @Test fun anUltraWideWallpaperKeepsItsScreenSize() {
        assertEquals(1600f / 1440, screenScale(5120, 1440, 1600), 1e-6f)
    }
}
