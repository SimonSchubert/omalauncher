package dev.omalauncher.pp.widgets.runtime

import android.view.Surface
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.TRUE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccelerationTest {
    @Test fun pushedTowardTheScreensBottomIsPositiveY() {
        assertEquals(0.0 to 2.0, Acceleration.onScreen(0.0, -2.0, Surface.ROTATION_0))
        assertEquals(2.0 to -0.0, Acceleration.onScreen(2.0, 0.0, Surface.ROTATION_0))
    }

    @Test fun followsTheScreenAsItTurns() {
        assertEquals(-0.0 to -1.0, Acceleration.onScreen(1.0, 0.0, Surface.ROTATION_90))
        assertEquals(-1.0 to 0.0, Acceleration.onScreen(1.0, 0.0, Surface.ROTATION_180))
        assertEquals(1.0 to 0.0, Acceleration.onScreen(0.0, 1.0, Surface.ROTATION_270))
    }

    @Test fun valueRoundsAndGivesTheForce() {
        val v = (Acceleration.value(true, 3.0, 4.0, 0.004, 2) as Obj).fields
        assertEquals(TRUE, v["available"])
        assertEquals(mapOf("x" to 3.0, "y" to 4.0, "z" to 0.0, "force" to 5.0, "shakes" to 2.0), (v - "available").mapValues { (it.value as Num).v })
    }

    @Test fun gravityIsTakenOutOfTheAccelerometer() {
        val g = Acceleration.Gravity()
        var ns = 0L
        repeat(100) { g.add(ns, 0.0, 9.81, 0.0).also { ns += 20_000_000 } }
        val last = g.add(ns, 5.0, 9.81, 0.0)
        assertEquals(0.5, last[0], 0.01)
        assertEquals(9.81, last[1], 0.01)
    }

    @Test fun gravityFollowsATurnAsFastAtAnySensorRate() {
        fun afterTurn(hz: Int): Double {
            val g = Acceleration.Gravity()
            val step = 1_000_000_000L / hz
            var ns = 0L
            repeat(hz) { g.add(ns, 0.0, 9.81, 0.0).also { ns += step } }
            var x = 0.0
            repeat(hz / 5) { x = g.add(ns, 9.81, 0.0, 0.0)[0].also { ns += step } }
            return x
        }
        val slow = afterTurn(25)
        val fast = afterTurn(200)
        assertEquals(slow, fast, 0.6)
        assertTrue(fast > 6.0)
    }

    @Test fun gravityStartsOverAfterAGap() {
        val g = Acceleration.Gravity()
        g.add(0, 0.0, 9.81, 0.0)
        g.add(20_000_000, 0.0, 9.81, 0.0)
        assertEquals(9.81, g.add(2_000_000_000, 9.81, 0.0, 0.0)[0], 0.001)
    }

    @Test fun shakingBackAndForthCountsOnce() {
        val s = Acceleration.Shakes()
        var t = 0L
        fun swing(force: Double) = s.add(t, force).also { t += 20 }
        repeat(4) {
            repeat(5) { swing(20.0) }
            repeat(5) { swing(1.0) }
        }
        assertEquals(1, s.count)
        t += Acceleration.SHAKE_QUIET_MS
        repeat(3) {
            repeat(5) { swing(20.0) }
            repeat(5) { swing(1.0) }
        }
        assertEquals(2, s.count)
    }

    @Test fun theCountKeepsGrowingWhenReadingStartsAgain() {
        val s = Acceleration.Shakes()
        var t = 0L
        fun shake() =
            repeat(3) {
                s.add(t, 20.0)
                s.add(t + 20, 1.0)
                t += 40
            }
        shake()
        s.add(t, 20.0)
        s.restart()
        t += 10_000
        shake()
        assertEquals(2, s.count)
    }

    @Test fun oneBumpOrSlowJoltsAreNoShake() {
        val s = Acceleration.Shakes()
        s.add(0, 30.0)
        s.add(20, 0.0)
        assertEquals(0, s.count)
        s.add(800, 30.0)
        s.add(820, 0.0)
        s.add(2000, 30.0)
        assertEquals(0, s.count)
    }
}
