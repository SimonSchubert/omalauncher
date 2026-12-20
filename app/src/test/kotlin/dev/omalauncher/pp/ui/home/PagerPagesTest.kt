package dev.omalauncher.pp.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PagerPagesTest {
    @Test fun pagesOutOfSightAreMadeNearestFirst() {
        assertEquals(listOf(3, 4, 2, 5, 1), nearestFirst(current = 3, count = 8, reach = 2))
        assertEquals(listOf(0, 1, 2), nearestFirst(current = 0, count = 8, reach = 2))
        assertEquals(listOf(7, 6, 5), nearestFirst(current = 7, count = 8, reach = 2))
        assertEquals(listOf(0), nearestFirst(current = 0, count = 1, reach = 2))
    }

    @Test fun aPageThatWentOutOfReachIsMadeAgain() {
        val made = TilesMadeOutOfSight()
        listOf("near", "far").forEach(made::make)
        made.keepOnly(setOf("near", "new"))
        assertEquals(listOf(true, false, false), listOf("near" in made, "far" in made, "new" in made))
    }

    @Test fun bothAddAnEmptyPageAtEachEnd() {
        assertEquals(listOf(0, 1, 2, 3), pagerPages(listOf(1, 2), lastEmpty = false, emptyPageLeft = true, emptyPageRight = true))
    }

    @Test fun anEmptyLastPageIsTheOneAfter() {
        assertEquals(listOf(0, 1, 2), pagerPages(listOf(1, 2), lastEmpty = true, emptyPageLeft = true, emptyPageRight = true))
    }

    @Test fun theFacePageGoesLeftOfTheLeftmostFace() {
        assertEquals(listOf(-2, -1, 0, 1, 2), pagerPages(listOf(-1, 0, 1), lastEmpty = false, emptyPageLeft = true, emptyPageRight = true))
    }

    @Test fun withoutEitherOnlyHomesOwnPages() {
        assertEquals(listOf(1, 2), pagerPages(listOf(1, 2), lastEmpty = false, emptyPageLeft = false, emptyPageRight = false))
        assertEquals(listOf(0, 1), pagerPages(listOf(0, 1), lastEmpty = false, emptyPageLeft = false, emptyPageRight = false))
    }

    @Test fun carryingAddsOnlyThePageAfterTheLast() {
        assertEquals(listOf(1, 2, 3), pagerPages(listOf(1, 2), lastEmpty = false, emptyPageLeft = false, emptyPageRight = true))
    }

    @Test fun anEmptyHomeKeepsItsOnePage() {
        assertEquals(listOf(1), pagerPages(listOf(1), lastEmpty = true, emptyPageLeft = false, emptyPageRight = false))
    }

    @Test fun homeIsTheNamedPageOrTheNextOneAfterIt() {
        assertEquals(1, homePageIn(listOf(-1, 0, 1, 2), 1))
        assertEquals(0, homePageIn(listOf(-1, 0, 1, 2), 0))
        assertEquals(2, homePageIn(listOf(0, 2, 3), 1))
        assertEquals(-1, homePageIn(listOf(-1, 0, 1), -5))
    }

    @Test fun homeBeyondThePagesIsTheLastOne() {
        assertEquals(2, homePageIn(listOf(1, 2), 9))
        assertEquals(0, homePageIn(listOf(-1, 0), 1))
    }
}
