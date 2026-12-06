package dev.omalauncher.ui.store

import org.junit.Assert.assertEquals
import org.junit.Test

class StoreOrderingTest {
    private data class Entry(
        val name: String,
        val added: String?,
        val rating: Double?,
    )

    private fun sort(entries: List<Entry>, sort: StoreSort) =
        sortStoreEntries(entries, sort, Entry::added, Entry::rating, Entry::name).map { it.name }

    @Test
    fun listedKeepsTheCatalogOrder() {
        val entries = listOf(Entry("z", null, null), Entry("a", "2026-01-01", 4.0))

        assertEquals(listOf("z", "a"), sort(entries, StoreSort.LISTED))
    }

    @Test
    fun newestPutsMissingDatesLastAndBreaksTiesByName() {
        val entries = listOf(Entry("z", null, 2.0), Entry("b", "2026-03-01", 3.0), Entry("a", "2026-03-01", 4.0), Entry("c", "2026-04-01", 1.0))

        assertEquals(listOf("c", "a", "b", "z"), sort(entries, StoreSort.NEWEST))
    }

    @Test
    fun ratingPutsUnratedEntriesLastAndBreaksTiesByName() {
        val entries = listOf(Entry("z", null, null), Entry("b", null, 4.0), Entry("a", null, 4.0), Entry("c", null, 5.0))

        assertEquals(listOf("c", "a", "b", "z"), sort(entries, StoreSort.RATING))
    }
}
