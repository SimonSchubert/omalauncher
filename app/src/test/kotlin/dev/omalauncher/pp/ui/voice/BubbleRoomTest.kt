package dev.omalauncher.pp.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleRoomTest {
    private val room = BubbleRoom(1000, 2100, 100)

    @Test fun itHangsAFifthOverEitherEdge() {
        assertEquals(-20f, room.edge(onRight = false), 0.01f)
        assertEquals(920f, room.edge(onRight = true), 0.01f)
        assertFalse(room.onRight(449f))
        assertTrue(room.onRight(451f))
    }

    @Test fun itKeepsItsHeightWhenThePhoneTurns() {
        val down = room.down(1500f)
        assertEquals(1500f, down * room.bottom, 0.01f)
        assertEquals(675f, down * BubbleRoom(2100, 1000, 100).bottom, 0.01f)
        assertEquals(1f, room.down(5000f), 0.01f)
        assertEquals(BubbleSize.START, BubbleRoom(1000, 50, 100).down(10f), 0.01f)
    }

    @Test fun itDropsWithinHalfItsSideOfTheBin() {
        assertTrue(room.reaches(450f, 1900f, 500f, 1999f))
        assertFalse(room.reaches(450f, 1900f, 500f, 2001f))
    }

    @Test fun onlyAGestureThatReachesItGoesThroughIt() {
        val at = 900f to 1000f
        assertTrue(room.under(at, 940f, 1040f, 940f, 1040f))
        assertFalse(room.under(at, 500f, 1000f, 500f, 1000f))
        assertTrue(room.under(at, 100f, 990f, 990f, 1010f))
        assertFalse(room.under(at, 900f, 1100f, 900f, 1800f))
    }
}
