package dev.omalauncher.ui.store

import dev.omalauncher.widgets.lang.OwlKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreNavTest {
    private val clock = EntryRef(OwlKind.Widget, "ann/clock")
    private val radio = EntryRef(OwlKind.App, "ann/radio")

    @Test fun backWalksFromAnAuthorsEntryToWhereTheAuthorWasTapped() {
        val nav = StoreNav()
        nav.openEntry(clock)
        nav.openAuthor("ann", clock, wide = false)
        assertNull(nav.open)
        nav.openEntry(radio)

        nav.back(wide = false)
        assertEquals("ann" to null, nav.author to nav.open)
        nav.back(wide = false)
        assertEquals(null to clock, nav.author to nav.open)
        nav.back(wide = false)
        assertFalse(nav.canGoBack(wide = false))
    }

    @Test fun tappingTheSameAuthorAgainReturnsToTheirList() {
        val nav = StoreNav()
        nav.openAuthor("ann", clock, wide = false)
        nav.openEntry(radio)
        nav.openAuthor("ann", radio, wide = false)
        assertNull(nav.open)
        nav.back(wide = false)
        assertEquals(clock, nav.open)
    }

    @Test fun aWideStoreKeepsTheEntryBesideTheAuthorsList() {
        val nav = StoreNav()
        nav.openAuthor("ann", clock, wide = true)
        assertEquals(clock, nav.open)
        nav.openEntry(radio)
        assertTrue(nav.canGoBack(wide = true))
        nav.back(wide = true)
        assertEquals(null to clock, nav.author to nav.open)
        assertFalse(nav.canGoBack(wide = true))
    }
}
