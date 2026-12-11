package dev.omalauncher.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class ArtStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun sniffRecognizesSupportedImageFormats() {
        assertEquals("png", ArtStore.sniff(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("jpg", ArtStore.sniff(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("gif", ArtStore.sniff("GIF87a\u0001\u0000".toByteArray(Charsets.US_ASCII)))
        assertEquals("gif", ArtStore.sniff("GIF89a\u0001\u0000".toByteArray(Charsets.US_ASCII)))
        assertEquals("webp", ArtStore.sniff("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)))
        assertEquals("avif", ArtStore.sniff("\u0000\u0000\u0000\u0018ftypavif".toByteArray(Charsets.US_ASCII)))
        assertEquals("heic", ArtStore.sniff("\u0000\u0000\u0000\u0018ftypheic".toByteArray(Charsets.US_ASCII)))
        assertNull(ArtStore.sniff("not an image".toByteArray(Charsets.US_ASCII)))
        assertNull(ArtStore.sniff(ByteArray(0)))
    }

    @Test
    fun fitsEnforcesStillAndAnimatedPixelLimits() {
        assertTrue(ArtStore.fits("png", 4000, 4000))
        assertFalse(ArtStore.fits("png", 20_000, 20_000))
        assertTrue(ArtStore.fits("gif", 1920, 1080))
        assertFalse(ArtStore.fits("gif", 5000, 5000))
        assertFalse(ArtStore.fits("webp", 5000, 5000))
        assertFalse(ArtStore.fits("png", 0, 100))
    }

    @Test
    fun importStoresValidGifAndRejectsEmptyOrUnknown() {
        val dir = temp.newFolder("art")
        var clock = 10_000_000L
        val store = ArtStore(dir, resolver = null, ours = { false }, bounds = { _, _ -> 320 to 240 }, now = { clock })

        val gif = "GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.US_ASCII)
        val id = store.import { ByteArrayInputStream(gif) }
        assertTrue(ArtStore.isId(id))
        val saved = store.file(id)
        assertNotNull(saved)
        assertEquals("gif", saved!!.extension)
        assertEquals(setOf(id), store.ids())

        val emptyErr = runCatching { store.import { ByteArrayInputStream(ByteArray(0)) } }.exceptionOrNull() as? ArtStore.Refused
        assertEquals(ArtStore.RefusalReason.EMPTY, emptyErr?.reason)

        val badErr = runCatching { store.import { ByteArrayInputStream("plain text".toByteArray()) } }.exceptionOrNull() as? ArtStore.Refused
        assertEquals(ArtStore.RefusalReason.NOT_IMAGE, badErr?.reason)
    }

    @Test
    fun sweepRespectsGracePeriodAndDeletesUnreferencedFiles() {
        val dir = temp.newFolder("art-sweep")
        var clock = 100_000_000L
        val store = ArtStore(dir, resolver = null, ours = { false }, bounds = { _, _ -> 64 to 64 }, now = { clock })
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00)
        val keepId = store.import { ByteArrayInputStream(png) }
        val dropId = store.import { ByteArrayInputStream(png) }
        val dropFile = store.file(dropId)!!
        dropFile.setLastModified(clock - ArtStore.GRACE_MILLIS - 1_000L)
        store.file(keepId)!!.setLastModified(clock - ArtStore.GRACE_MILLIS - 1_000L)

        val deleted = store.sweep(setOf(keepId))
        assertEquals(setOf(dropId), deleted)
        assertNotNull(store.file(keepId))
        assertNull(store.file(dropId))
        assertTrue(File(dir, "$keepId.png").isFile)
    }

    @Test
    fun coverSizeScalesDownToFillWithoutUpscaling() {
        assertEquals(400 to 200, ArtSizing.coverSize(800, 400, 200, 200))
        assertEquals(300 to 300, ArtSizing.coverSize(300, 300, 600, 600))
        assertEquals(1 to 1, ArtSizing.coverSize(0, 100, 200, 200))
    }
}
