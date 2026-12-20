package dev.omalauncher.pp.widgets.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class KeptPathsTest {
    private var made = 0

    private fun paths(max: Int = 8) = OpPaths(max) { Any().also { made++ } }

    private fun KeptPath<Any>.take(
        points: Any,
        vararg coords: Float,
        closed: Boolean = false,
    ) = take(points, closed, coords, coords.size)

    @Test fun theFirstBuildHasNotMoved() {
        val kp = paths().next(1)
        assertTrue(kp.take(listOf(1), 0f, 0f, 10f, 10f))
        assertFalse(kp.moved)
        assertEquals(4, kp.size)
    }

    @Test fun newPointsAtTheSamePlaceKeepThePath() {
        val kp = paths().next(1)
        kp.take(listOf(1), 0f, 0f, 10f, 10f)
        assertFalse(kp.take(listOf(2), 0f, 0f, 10f, 10f))
        assertFalse(kp.moved)
    }

    @Test fun pointsThatMovedBuildThePathAgainAndSaySo() {
        val kp = paths().next(1)
        kp.take(listOf(1), 0f, 0f, 10f, 10f)
        assertTrue(kp.take(listOf(2), 0f, 0f, 10f, 11f))
        assertTrue(kp.moved)
        assertEquals(11f, kp.coords[3])
        assertTrue(kp.take(listOf(3), 0f, 0f, 10f, 11f, 20f, 20f))
        assertEquals(6, kp.size)
        assertTrue(kp.moved)
    }

    @Test fun closingThePathBuildsItAgain() {
        val kp = paths().next(1)
        val points = listOf(1)
        kp.take(points, 0f, 0f, 10f, 10f)
        assertFalse(kp.isFor(points, closed = true))
        assertTrue(kp.take(points, 0f, 0f, 10f, 10f, closed = true))
    }

    @Test fun aPathThatStopsMovingIsNoLongerMoved() {
        val kp = paths().next(1)
        val points = listOf(2)
        kp.take(listOf(1), 0f, 0f, 10f, 10f)
        kp.take(points, 0f, 0f, 10f, 11f)
        assertTrue(kp.isFor(points, closed = false))
        kp.unchanged()
        assertFalse(kp.moved)
    }

    @Test fun eachDrawOfAnOpInOnePassHasItsOwnPath() {
        val op = paths()
        val a = op.next(1)
        val b = op.next(1)
        assertNotSame(a, b)
        assertSame(a, op.next(2))
        assertSame(b, op.next(2))
        assertEquals(2, made)
    }

    @Test fun drawsPastTheLimitAreNotKept() {
        val op = paths(max = 1)
        val a = op.next(1)
        val b = op.next(1)
        assertNotSame(a, b)
        assertSame(a, op.next(2))
        assertNotSame(b, op.next(2))
    }
}
