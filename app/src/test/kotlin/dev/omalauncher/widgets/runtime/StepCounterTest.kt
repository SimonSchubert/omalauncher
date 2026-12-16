package dev.omalauncher.widgets.runtime

import dev.omalauncher.widgets.lang.FALSE
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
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
        val d = StepDay.next(null, 5000, at(16, 15), 1_000, zone)
        assertEquals(0, d.today(at(16, 15), zone))
        assertEquals(at(16, 15) / 1000, d.since(at(16, 15), zone))
        val later = StepDay.next(d, 5400, at(16, 16), 2_000, zone)
        assertEquals(400, later.today(at(16, 16), zone))
    }

    @Test fun aNewDayCountsFromItsMidnight() {
        var d = StepDay.next(null, 5000, at(16, 15), 1_000, zone)
        d = StepDay.next(d, 6000, at(16, 22), 2_000, zone)
        assertEquals(0, d.today(at(17, 7), zone))
        assertEquals(at(17, 0) / 1000, d.since(at(17, 7), zone))
        d = StepDay.next(d, 6300, at(17, 8), 3_000, zone)
        assertEquals(300, d.today(at(17, 8), zone))
        assertEquals(at(17, 0) / 1000, d.since(at(17, 8), zone))
    }

    @Test fun aRestartKeepsTheStepsBeforeIt() {
        var d = StepDay.next(null, 5000, at(16, 9), 50_000, zone)
        d = StepDay.next(d, 5800, at(16, 10), 60_000, zone)
        d = StepDay.next(d, 100, at(16, 11), 5_000, zone)
        assertEquals(900, d.today(at(16, 11), zone))
        d = StepDay.next(d, 2000, at(16, 12), 70_000, zone)
        d = StepDay.next(d, 2500, at(16, 13), 1_000, zone)
        assertEquals(5300, d.today(at(16, 13), zone))
    }

    @Test fun aRestartOnANewDayStartsFromZero() {
        var d = StepDay.next(null, 5000, at(16, 9), 50_000, zone)
        d = StepDay.next(d, 120, at(17, 9), 1_000, zone)
        assertEquals(120, d.today(at(17, 9), zone))
    }

    @Test fun valueBeforeItsAllowed() {
        val v = (StepCounter.value(false, true, null, at(16, 9), zone) as Obj).fields
        assertEquals(FALSE, v["granted"])
        assertEquals(Num(0.0), v["today"])
        assertEquals(Null, v["since"])
    }
}
