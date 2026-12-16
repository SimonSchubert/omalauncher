package dev.omalauncher.widgets.runtime

import android.view.Surface
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.TRUE
import org.junit.Assert.assertEquals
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
        repeat(100) { g.add(0.0, 9.81, 0.0) }
        val last = g.add(5.0, 9.81, 0.0)
        assertEquals(0.5, last[0], 0.01)
        assertEquals(9.81, last[1], 0.01)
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
