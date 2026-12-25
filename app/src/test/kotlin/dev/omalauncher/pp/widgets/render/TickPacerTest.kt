package dev.omalauncher.pp.widgets.render

import org.junit.Assert.assertEquals
import org.junit.Test

class TickPacerTest {
    private fun ticksPerSecond(
        fps: Int,
        screen: Int,
    ): Double {
        val pacer = TickPacer(0)
        val tick = 1_000_000_000L / fps
        val seconds = 10
        return (1..screen * seconds).count { pacer.ticks(it * 1_000_000_000L / screen, tick) } / seconds.toDouble()
    }

    @Test
    fun ticksAsOftenAsAskedOnAnyScreen() {
        for (screen in listOf(60, 90, 120)) {
            for (fps in listOf(5, 8, 10, 15, 20, 30, 60)) {
                assertEquals("$fps fps on a $screen Hz screen", fps.toDouble(), ticksPerSecond(fps, screen), fps * 0.03 + 0.2)
            }
        }
    }

    @Test
    fun aFasterRateTakesOverAtOnce() {
        val pacer = TickPacer(0)
        pacer.ticks(0, 1_000_000_000L)
        assertEquals(true, pacer.ticks(20_000_000L, 16_000_000L))
    }
}
