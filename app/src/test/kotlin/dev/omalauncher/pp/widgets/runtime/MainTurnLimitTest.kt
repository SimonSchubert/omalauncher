package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.Budget
import dev.omalauncher.pp.widgets.lang.WidgetStopped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class MainTurnLimitTest {
    private var now = 0L
    private var cpu = 0L
    private val turnEnds = ArrayList<() -> Unit>()
    private var stops = 0
    private var refusals = 0

    private val limit = MainTurnLimit(Thread.currentThread(), { now }, { cpu }, { turnEnds += it }, { stops++ }, { refusals++ })
    private val budget = Budget(turn = limit)

    private fun work(
        ms: Long,
        cpuMs: Long = ms,
    ) = budget.run {
        now += ms * 1_000_000
        cpu += cpuMs * 1_000_000
    }

    private fun endTurn() = turnEnds.toList().also { turnEnds.clear() }.forEach { it() }

    @Test fun manySmallNodesInOneTurnAreStoppedTogether() {
        repeat(20) { work(100) }
        assertTrue(limit.stopped)
        assertEquals(1, stops)
        assertThrows(WidgetStopped::class.java) { work(1) }
        assertEquals(1, refusals)
    }

    @Test fun theSameWorkSpreadOverTurnsGoesOn() {
        repeat(200) {
            work(100)
            endTurn()
        }
        assertFalse(limit.stopped)
    }

    @Test fun aLongTurnJustUnderTheLimitGoesOnInTheNext() {
        repeat(3) {
            repeat(19) { work(100) }
            endTurn()
        }
        assertFalse(limit.stopped)
    }

    @Test fun lightWorkAsksForNoTurnEnd() {
        repeat(20) { work(10) }
        assertTrue(turnEnds.isEmpty())
    }

    @Test fun nestedWorkCountsOnce() {
        budget.run { repeat(15) { work(100) } }
        assertFalse(limit.stopped)
    }

    @Test fun timeThePhoneSpentAsleepOrElsewhereIsNotTheWidgets() {
        work(60_000, cpuMs = 5)
        assertFalse(limit.stopped)
    }

    @Test fun oneLongNodeStopsWhatComesAfterIt() {
        work(3_000)
        assertTrue(limit.stopped)
    }

    @Test fun otherThreadsAreNotCountedOrRefused() {
        thread { repeat(30) { work(100) } }.join()
        assertFalse(limit.stopped)
        repeat(20) { work(100) }
        var ran = false
        thread { budget.run { ran = true } }.join()
        assertTrue(ran)
    }

    @Test fun resumingRunsAgainAndCanStopAgain() {
        repeat(20) { work(100) }
        endTurn()
        limit.resume()
        work(100)
        assertFalse(limit.stopped)
        repeat(19) { work(100) }
        assertTrue(limit.stopped)
        assertEquals(2, stops)
    }
}
