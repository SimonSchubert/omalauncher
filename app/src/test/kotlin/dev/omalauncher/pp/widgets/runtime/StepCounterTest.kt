package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.FALSE
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StepCounterTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun at(
        day: Int,
        hour: Int,
    ) = LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun theFirstReadingStartsTheCountThen() {
        val d = StepDay.next(null, 5000, at(16, 15), at(16, 15), 1_000, 1, zone)
        assertEquals(0, d.today(at(16, 15), zone))
        assertEquals(at(16, 15) / 1000, d.since(at(16, 15), zone))
        val later = StepDay.next(d, 5400, at(16, 16), at(16, 16), 2_000, 1, zone)
        assertEquals(400, later.today(at(16, 16), zone))
    }

    @Test fun aNewDayCountsFromItsMidnight() {
        var d = StepDay.next(null, 5000, at(16, 15), at(16, 15), 1_000, 1, zone)
        d = StepDay.next(d, 6000, at(16, 22), at(16, 22), 2_000, 1, zone)
        assertEquals(0, d.today(at(17, 7), zone))
        assertEquals(at(17, 0) / 1000, d.since(at(17, 7), zone))
        d = StepDay.next(d, 6300, at(17, 8), at(17, 8), 3_000, 1, zone)
        assertEquals(300, d.today(at(17, 8), zone))
        assertEquals(at(17, 0) / 1000, d.since(at(17, 8), zone))
    }

    @Test fun stepsHeldBackPastMidnightCountOnTheDayTheyWereWalked() {
        var d = StepDay.next(null, 5000, at(16, 18), at(16, 18), 1_000, 1, zone)
        val lastStepAt = at(16, 23)
        d = StepDay.next(d, 8000, lastStepAt, at(17, 7), 2_000, 1, zone)
        assertEquals(0, d.today(at(17, 7), zone))
        d = StepDay.next(d, 8200, at(17, 8), at(17, 8), 3_000, 1, zone)
        assertEquals(200, d.today(at(17, 8), zone))
    }

    @Test fun aReadingFromAnEarlierDayKeepsTheDay() {
        var d = StepDay.next(null, 5000, at(17, 9), at(17, 9), 1_000, 1, zone)
        d = StepDay.next(d, 5100, at(16, 23), at(17, 9), 2_000, 1, zone)
        assertEquals(100, d.today(at(17, 10), zone))
    }

    @Test fun theFirstReadingCountsFromWhenItCameNotFromTheCountersLastStep() {
        val d = StepDay.next(null, 5000, at(16, 9), at(16, 14), 1_000, 1, zone)
        assertEquals(at(16, 14) / 1000, d.since(at(16, 15), zone))
    }

    @Test fun aRestartKeepsTheStepsBeforeIt() {
        var d = StepDay.next(null, 5000, at(16, 9), at(16, 9), 50_000, 1, zone)
        d = StepDay.next(d, 5800, at(16, 10), at(16, 10), 60_000, 1, zone)
        d = StepDay.next(d, 100, at(16, 11), at(16, 11), 5_000, 2, zone)
        assertEquals(900, d.today(at(16, 11), zone))
        d = StepDay.next(d, 2000, at(16, 12), at(16, 12), 70_000, 2, zone)
        d = StepDay.next(d, 2500, at(16, 13), at(16, 13), 1_000, 3, zone)
        assertEquals(5300, d.today(at(16, 13), zone))
    }

    @Test fun aRestartOnANewDayStartsFromZero() {
        var d = StepDay.next(null, 5000, at(16, 9), at(16, 9), 50_000, 1, zone)
        d = StepDay.next(d, 120, at(17, 9), at(17, 9), 1_000, 1, zone)
        assertEquals(120, d.today(at(17, 9), zone))
    }

    @Test fun aRestartTheUptimeDoesntShowIsFoundByTheBootCount() {
        var d = StepDay.next(null, 5000, at(16, 9), at(16, 9), 3_600_000, 1, zone)
        d = StepDay.next(d, 6000, at(16, 12), at(16, 12), 7_200_000, 2, zone)
        assertEquals(6000, d.today(at(16, 12), zone))
    }

    @Test fun withoutABootCountTheUptimeFindsARestart() {
        var d = StepDay.next(null, 5000, at(16, 9), at(16, 9), 50_000, StepDay.UNKNOWN_BOOT, zone)
        d = StepDay.next(d, 6000, at(16, 12), at(16, 12), 5_000, 2, zone)
        assertEquals(6000, d.today(at(16, 12), zone))
    }

    @Test fun daysWithoutAReadingStartTheCountAgain() {
        var d = StepDay.next(null, 5000, at(13, 9), at(13, 9), 1_000, 1, zone)
        d = StepDay.next(d, 20000, at(16, 9), at(16, 9), 2_000, 1, zone)
        assertEquals(0, d.today(at(16, 9), zone))
        assertEquals(at(16, 9) / 1000, d.since(at(16, 9), zone))
        d = StepDay.next(d, 20300, at(16, 10), at(16, 10), 3_000, 1, zone)
        assertEquals(300, d.today(at(16, 10), zone))
    }

    @Test fun aClockSetBackPastMidnightKeepsTodaysCount() {
        val west = ZoneId.of("America/New_York")
        var d = StepDay.next(null, 5000, at(17, 1), at(17, 1), 1_000, 1, zone)
        d = StepDay.next(d, 5400, at(17, 2), at(17, 2), 2_000, 1, zone)
        assertEquals(400, d.today(at(17, 3), west))
        d = StepDay.next(d, 5500, at(17, 3), at(17, 3), 3_000, 1, west)
        assertEquals(500, d.today(at(17, 3), west))
    }

    @Test fun valueBeforeItsAllowed() {
        val v = (StepCounter.value(false, true, null, at(16, 9), zone) as Obj).fields
        assertEquals(FALSE, v["granted"])
        assertEquals(Num(0.0), v["today"])
        assertEquals(Null, v["since"])
    }
}
