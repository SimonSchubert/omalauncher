package dev.omalauncher.pp.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePacerTest {
    private val second = 1_000_000_000L

    private fun drawnVsyncs(
        hz: Double,
        seconds: Int = 10,
        jitter: (Int) -> Long = { 0L },
    ): List<Long> {
        val pacer = FramePacer()
        val period = (second / hz).toLong()
        val start = 5 * second
        return (0 until (hz * seconds).toInt())
            .map { start + (it * second / hz).toLong() + jitter(it) }
            .filter { pacer.draws(it, period) }
    }

    private fun assertPaced(
        hz: Double,
        drawn: List<Long>,
    ) {
        val seconds = (drawn.last() - drawn.first()).toDouble() / second
        val fps = (drawn.size - 1) / seconds
        assertTrue("$hz Hz drew at $fps fps", fps in 59.0..60.6)
        val period = second / hz
        val gaps = drawn.zipWithNext { a, b -> b - a }
        assertTrue("$hz Hz left a gap of ${gaps.max()} ns", gaps.max() <= second / 60 + period + 1)
        for (i in drawn.indices) {
            val inASecond = drawn.subList(i, drawn.size).takeWhile { it < drawn[i] + second }.size
            assertTrue("$hz Hz drew $inASecond frames in a second", inASecond <= 61)
        }
    }

    @Test fun sixtyHertzDrawsEveryVsync() {
        val drawn = drawnVsyncs(60.0)
        assertEquals(600, drawn.size)
        assertPaced(60.0, drawn)
    }

    @Test fun ninetyHertzAlternatesOneAndTwoVsyncs() {
        val drawn = drawnVsyncs(90.0)
        assertPaced(90.0, drawn)
        val period = second / 90.0
        val steps = drawn.zipWithNext { a, b -> Math.round((b - a) / period).toInt() }
        assertEquals(setOf(1, 2), steps.toSet())
        assertTrue(steps.zipWithNext().none { (a, b) -> a == b })
    }

    @Test fun oneTwentyHertzDrawsEverySecondVsync() {
        val drawn = drawnVsyncs(120.0)
        assertPaced(120.0, drawn)
        val period = second / 120.0
        assertEquals(setOf(2), drawn.zipWithNext { a, b -> Math.round((b - a) / period).toInt() }.toSet())
    }

    @Test fun oneFortyFourHertzStaysAtSixty() = assertPaced(144.0, drawnVsyncs(144.0))

    @Test fun jitteredVsyncsStayPaced() {
        val random = java.util.Random(1)
        for (hz in listOf(60.0, 90.0, 120.0, 144.0)) {
            assertPaced(hz, drawnVsyncs(hz) { random.nextInt(2_000_000).toLong() - 1_000_000 })
        }
    }

    @Test fun displaysSlightlyOffSixtyStillDrawEveryVsync() {
        for (hz in listOf(59.9, 60.1)) {
            val drawn = drawnVsyncs(hz)
            assertEquals(drawn.size, (hz * 10).toInt())
        }
    }

    @Test fun firstFrameAfterIdleDrawsAtOnce() {
        val pacer = FramePacer()
        val period = second / 90
        assertTrue(pacer.draws(10 * second, period))
        assertTrue(pacer.draws(20 * second, period))
        assertTrue(pacer.draws(20 * second + period, period))
        assertTrue(!pacer.draws(20 * second + 2 * period, period))
    }

    @Test fun aSlowClientIsNotCaughtUpWithABurst() {
        val pacer = FramePacer()
        val period = second / 120
        val drawn = (0 until 1200).map { it * period }.filterIndexed { i, v -> (i % 8 == 0 || i > 600) && pacer.draws(v, period) }
        val fast = drawn.filter { it > 600 * period }
        assertTrue(fast.zipWithNext { a, b -> b - a }.drop(1).all { it == 2 * period })
    }
}
