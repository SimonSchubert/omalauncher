package dev.omalauncher.pp.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class PageBackgroundMapTest {
    @Test fun reorderKeepsBackgroundWithPage() =
        assertEquals(mapOf(3 to "a", 1 to "b"), renumbered(mapOf(1 to "a", 3 to "b"), mapOf(1 to 3, 2 to 2, 3 to 1)))

    @Test fun removedPageDropsBackground() =
        assertEquals(mapOf(1 to "c"), renumbered(mapOf(1 to "a", 2 to "c"), mapOf(2 to 1)))

    @Test fun vanishedPagePruned() =
        assertEquals(mapOf(1 to "a"), pruned(mapOf(1 to "a", 4 to "b"), listOf(1, 2, 3)))

    @Test fun screenGettingOwnPagesCopiesMain() {
        assertEquals(mapOf(0 to "f", 1 to "a", 2 to "c"), seededFor(Screen.UNFOLDED, mapOf(0 to "f", 1 to "a", 2 to "b", 3 to "c")))
        assertEquals(mapOf(1 to "a", 2 to "b"), seededFor(Screen.COVER, mapOf(1 to "a", 2 to "b")))
    }

    @Test fun removedImageClearsPages() =
        assertEquals(mapOf(2 to "b"), withoutImage(mapOf(1 to "a", 2 to "b", 3 to "a"), "a"))

    @Test fun missingImageFallsBackToCommon() {
        assertNull(pageImage("gone.jpg") { null })
        assertNull(pageImage(null) { File(it) })
        assertEquals(File("a.jpg"), pageImage("a.jpg") { File(it) })
    }
}
