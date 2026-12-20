package dev.omalauncher.pp.widgets.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetImageTest {
    @Test
    fun detectsAnimatedCandidatesByMagicBytes() {
        assertTrue(isMaybeAnimated("GIF89a\u0001\u0000".toByteArray(Charsets.US_ASCII)))
        assertTrue(isMaybeAnimated("GIF87a\u0001\u0000".toByteArray(Charsets.US_ASCII)))
        assertTrue(isMaybeAnimated("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)))
        assertFalse(isMaybeAnimated(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertFalse(isMaybeAnimated(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertFalse(isMaybeAnimated("<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray(Charsets.US_ASCII)))
        assertFalse(isMaybeAnimated(ByteArray(0)))
        assertFalse(isMaybeAnimated("GIF89".toByteArray(Charsets.US_ASCII)))
        assertFalse(isMaybeAnimated("RIFF\u0000\u0000\u0000\u0000WAVE".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun scaledTargetSizeKeepsSmallImagesUnscaled() {
        assertEquals(320 to 240, scaledTargetSize(320, 240, maxSide = 1080, maxBytes = 32L shl 20))
        assertEquals(1080 to 1080, scaledTargetSize(1080, 1080, maxSide = 1080, maxBytes = 32L shl 20))
    }

    @Test
    fun scaledTargetSizeDownscalesToMaxSidePreservingAspectRatio() {
        assertEquals(1080 to 540, scaledTargetSize(2160, 1080, maxSide = 1080, maxBytes = 32L shl 20))
        assertEquals(540 to 1080, scaledTargetSize(1080, 2160, maxSide = 1080, maxBytes = 32L shl 20))
    }

    @Test
    fun scaledTargetSizeRespectsMaxByteBudget() {
        val target = scaledTargetSize(2000, 2000, maxSide = 2000, maxBytes = 400_000L)
        assertTrue(target != null)
        val (w, h) = target!!
        assertTrue("expected $w*$h*4 <= 400000", w.toLong() * h * 4L <= 400_000L)
        assertEquals(w, h)
    }

    @Test
    fun scaledTargetSizeRejectsInvalidInputs() {
        assertNull(scaledTargetSize(0, 100, 1080, 32L shl 20))
        assertNull(scaledTargetSize(100, -1, 1080, 32L shl 20))
        assertNull(scaledTargetSize(100, 100, 0, 32L shl 20))
        assertNull(scaledTargetSize(100, 100, 1080, 0))
    }
}
