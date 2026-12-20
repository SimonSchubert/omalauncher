package dev.omalauncher.pp.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreImagesTest {
    private var clock = 0L
    private val images = StoreImages(maxBytes = 1000, maxFetchedBytes = 100, retryMs = 60_000, now = { clock })

    @Test fun fetchedBytesStayWithinTheirBoundAndTheLeastRecentGoFirst() {
        images.fetched("a", ByteArray(40))
        images.fetched("b", ByteArray(40))
        assertNotNull(images.fetched("a"))
        images.fetched("c", ByteArray(40))
        assertNull("b was used least recently", images.fetched("b"))
        assertNotNull(images.fetched("a"))
        assertNotNull(images.fetched("c"))
        assertTrue(images.mayFetch("b"))
        assertFalse(images.mayFetch("a"))
    }

    @Test fun oneImageOverTheBoundIsStillKept() {
        images.fetched("a", ByteArray(40))
        images.fetched("big", ByteArray(500))
        assertNull(images.fetched("a"))
        assertEquals(500, images.fetched("big")?.size)
    }

    @Test fun aFailureIsTriedAgainAfterAWhile() {
        clock = 1_000
        images.fetched("x", null)
        assertFalse(images.mayFetch("x"))
        clock += 59_999
        assertFalse(images.mayFetch("x"))
        clock += 1
        assertTrue(images.mayFetch("x"))
        images.fetched("x", ByteArray(1))
        assertNotNull(images.fetched("x"))
    }
}
