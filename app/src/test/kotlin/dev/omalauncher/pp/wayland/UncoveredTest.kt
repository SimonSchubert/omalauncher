package dev.omalauncher.pp.wayland

import org.junit.Assert.assertEquals
import org.junit.Test

class UncoveredTest {
    private fun strips(
        dirty: IntArray,
        l: Int,
        t: Int,
        r: Int,
        b: Int,
    ): List<List<Int>> {
        val out = IntArray(16)
        val n = uncovered(dirty, l, t, r, b, out)
        return (0 until n).map { out.slice(it * 4 until it * 4 + 4) }
    }

    private fun area(rects: List<List<Int>>) = rects.sumOf { (l, t, r, b) -> (r - l) * (b - t) }

    @Test fun aWindowCoveringTheDirtyRectLeavesNothingToClear() {
        assertEquals(emptyList<List<Int>>(), strips(intArrayOf(10, 20, 300, 400), 0, 0, 1080, 2000))
        assertEquals(emptyList<List<Int>>(), strips(intArrayOf(0, 0, 1080, 2000), 0, 0, 1080, 2000))
    }

    @Test fun aSmallerWindowLeavesTheFrameAroundIt() {
        val s = strips(intArrayOf(0, 0, 1080, 2400), 0, 0, 1080, 2000)
        assertEquals(listOf(listOf(0, 2000, 1080, 2400)), s)
        val centred = strips(intArrayOf(0, 0, 100, 100), 20, 30, 80, 60)
        assertEquals(
            listOf(listOf(0, 0, 100, 30), listOf(0, 30, 20, 60), listOf(80, 30, 100, 60), listOf(0, 60, 100, 100)),
            centred,
        )
        assertEquals(100 * 100 - 60 * 30, area(centred))
    }

    @Test fun aWindowOutsideTheDirtyRectClearsAllOfIt() {
        assertEquals(listOf(listOf(0, 0, 50, 50)), strips(intArrayOf(0, 0, 50, 50), 60, 0, 100, 50))
        assertEquals(listOf(listOf(0, 0, 50, 50)), strips(intArrayOf(0, 0, 50, 50), 0, 0, 0, 0))
    }

    @Test fun stripsNeverOverlapTheWindowOrEachOther() {
        val random = java.util.Random(7)
        repeat(2000) {
            fun span(): Pair<Int, Int> {
                val a = random.nextInt(60) - 10
                return a to a + random.nextInt(60)
            }
            val (dl, dr) = span()
            val (dt, db) = span()
            val (wl, wr) = span()
            val (wt, wb) = span()
            if (dl >= dr || dt >= db) return@repeat
            val s = strips(intArrayOf(dl, dt, dr, db), wl, wt, wr, wb)
            for (y in dt until db) for (x in dl until dr) {
                val inWindow = x in wl until wr && y in wt until wb
                val hits = s.count { (l, t, r, b) -> x in l until r && y in t until b }
                assertEquals("($x,$y) dirty $dl,$dt,$dr,$db window $wl,$wt,$wr,$wb", if (inWindow) 0 else 1, hits)
            }
        }
    }
}
