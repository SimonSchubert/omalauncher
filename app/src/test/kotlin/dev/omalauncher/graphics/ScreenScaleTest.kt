package dev.omalauncher.graphics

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

    @Test fun aWallpaperIsNeverStretchedOverAScreenItCanFill() {
        for ((w, h) in listOf(1080 to 2400, 2400 to 1080, 1968 to 2184)) {
            for ((imageW, imageH) in listOf(3840 to 3840, 5120 to 2880, 2880 to 5120)) {
                val decoded = screenScale(imageW, imageH, sideToCover(w, h)).coerceAtMost(1f)
                val drawn = placeWallpaper((imageW * decoded).toInt(), (imageH * decoded).toInt(), w, h, 0.5f)
                assertTrue("$imageW x $imageH on $w x $h", drawn.scale <= 1.001f)
            }
        }
    }
}
