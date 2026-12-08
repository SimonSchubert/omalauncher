package dev.omalauncher.ui.terminal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightTest {
    private fun covers(
        sources: Int,
        targets: Int,
    ) {
        val f = Flight.between(sources, targets)
        assertEquals((0 until sources).toSet(), f.from.toSet())
        assertEquals((0 until targets).toSet(), f.to.toSet())
        for (k in 1 until sources) assertTrue(f.to[k] >= f.to[k - 1])
    }

    @Test fun everyCharacterFliesAndEveryCellIsReached() {
        covers(500, 12)
        covers(12, 500)
        covers(300, 300)
        covers(1, 7)
        covers(7, 1)
    }

    @Test fun nothingToFly() {
        assertEquals(0, Flight.between(0, 10).from.size)
        assertEquals(0, Flight.between(10, 0).to.size)
    }

    @Test fun sameCountPairsInOrder() {
        val f = Flight.between(4, 4)
        assertArrayEquals(intArrayOf(0, 1, 2, 3), f.to)
    }
}
