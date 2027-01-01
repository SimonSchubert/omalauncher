package dev.omalauncher.ui.store

import dev.omalauncher.theme.CatalogTheme
import dev.omalauncher.theme.ThemeRepo
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.EntryRef
import dev.omalauncher.widgets.market.StoreLink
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

    @Test fun aLinkedEntryOpensAndBackShowsTheStore() {
        val nav = StoreNav(StoreLink.Entry(EntryRef(OwlKind.App, "ann/radio")))
        assertEquals(radio, nav.open)
        nav.back(wide = false)
        assertFalse(nav.canGoBack(wide = false))
    }

    @Test fun aLinkedAuthorOpensAndBackShowsTheStore() {
        val nav = StoreNav(StoreLink.Author("ann"))
        assertEquals("ann" to null, nav.author to nav.open)
        nav.back(wide = false)
        assertFalse(nav.canGoBack(wide = false))
    }

    @Test fun onlyAnEntryTheStoreNoLongerHasIsClosed() {
        val nav = StoreNav(StoreLink.Entry(EntryRef(OwlKind.Widget, "ann/clock")))
        assertNull(nav.closeMissing(OwlKind.Face, emptySet()))
        assertNull(nav.closeMissing(OwlKind.Widget, setOf("ann/clock")))
        assertEquals(clock, nav.open)
        assertEquals("ann/clock", nav.closeMissing(OwlKind.Widget, setOf("ann/other")))
        assertNull(nav.open)
    }

    @Test fun backWalksFromAnAuthorsThemeToTheirListFirst() {
        val nav = StoreNav(StoreLink.Author("ann"))
        nav.openTheme("github.com/ann/night")
        nav.back(wide = false)
        assertEquals("ann" to null, nav.author to nav.theme)
        nav.back(wide = false)
        assertFalse(nav.canGoBack(wide = false))
    }

    @Test fun onlyOneOfAnEntryAndAThemeIsOpen() {
        val nav = StoreNav(StoreLink.Author("ann"))
        nav.openEntry(clock)
        nav.openTheme("github.com/ann/night")
        assertNull(nav.open)
        nav.openEntry(radio)
        assertNull(nav.theme)
    }

    @Test fun anAuthorsThemesAreTheOnesInTheirGithubAccount() {
        fun theme(repo: String) = CatalogTheme(repo, checkNotNull(ThemeRepo.parse("https://github.com/$repo")), thumb = "", preview = "")
        val themes = listOf(theme("Ann/omarchy-night-theme"), theme("annie/omarchy-day-theme"), theme("bob/ann"))
        assertEquals(listOf("Ann/omarchy-night-theme"), themesBy("ann", themes).map { it.title })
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
