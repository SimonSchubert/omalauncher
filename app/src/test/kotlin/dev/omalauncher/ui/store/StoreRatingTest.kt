package dev.omalauncher.ui.store

import dev.omalauncher.widgets.market.Catalog
import dev.omalauncher.widgets.market.CatalogEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class StoreRatingTest {
    private fun entry(
        id: String,
        elo: Int? = null,
        stars: Double? = null,
        ratings: Map<String, Int> = emptyMap(),
    ) = CatalogEntry(id, id.substringAfter("/"), id.substringBefore("/"), "1", "d", "MIT", "p", "sha", null, emptyMap(), emptyList(), null, elo = elo, stars = stars, ratings = ratings)

    @Test fun oldCatalogIsClaudeAlone() {
        val entries = listOf(entry("simon/a", elo = 1800, stars = 5.0), entry("simon/b", elo = 1400, stars = 3.8), entry("simon/c"))
        assertEquals(listOf(Catalog.DEFAULT_RANKING), StoreRating.models(entries))
        val byEntry = StoreRating.byEntry(entries)
        assertEquals(mapOf(Catalog.DEFAULT_RANKING to 5.0), byEntry["simon/a"])
        assertEquals(5.0, StoreRating.average(byEntry.getValue("simon/a").values))
        assertEquals(null, StoreRating.average(byEntry.getValue("simon/c").values))
    }

    @Test fun storeShowsTheAverageOfTheModelsThatRatedIt() {
        val claude = Catalog.DEFAULT_RANKING
        val grok = "grok-4.7"
        val entries = listOf(
            entry("simon/pinned", elo = 2000, stars = 5.0, ratings = mapOf(claude to 2000)),
            entry("simon/low", elo = 1200, stars = 3.8, ratings = mapOf(claude to 1200, grok to 1900)),
            entry("simon/high", elo = 1600, stars = 4.4, ratings = mapOf(claude to 1600, grok to 2100)),
        )
        assertEquals(listOf(claude, grok), StoreRating.models(entries))
        val byEntry = StoreRating.byEntry(entries)
        // Grok places its own two: best 5.0, last 3.8. Claude's stay the baked ones.
        assertEquals(mapOf(claude to 4.4, grok to 5.0), byEntry["simon/high"])
        assertEquals(4.7, StoreRating.average(byEntry.getValue("simon/high").values))
        assertEquals(3.8, StoreRating.average(byEntry.getValue("simon/low").values))
        // Grok hasn't rated it, so it's Claude's alone.
        assertEquals(mapOf(claude to 5.0), byEntry["simon/pinned"])
        assertEquals(5.0, StoreRating.average(byEntry.getValue("simon/pinned").values))
    }

    @Test fun rankingsAreNamedByFamily() {
        assertEquals(StoreRating.CLAUDE, StoreRating.family(Catalog.DEFAULT_RANKING))
        assertEquals(StoreRating.GROK, StoreRating.family("grok-4.7"))
        assertEquals(StoreRating.GROK, StoreRating.family("grok-5"))
    }

    @Test fun averageRoundsToTenths() {
        assertEquals(4.5, StoreRating.average(listOf(5.0, 4.0)))
        assertEquals(4.3, StoreRating.average(listOf(4.2, 4.3)))
    }
}
