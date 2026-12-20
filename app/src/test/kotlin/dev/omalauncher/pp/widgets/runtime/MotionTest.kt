package dev.omalauncher.pp.widgets.runtime

import android.view.Surface
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.TRUE
import org.junit.Assert.assertEquals
import org.junit.Test

class MotionTest {
    private fun tilt(
        x: Double,
        y: Double,
        z: Double,
        rotation: Int = Surface.ROTATION_0,
    ) = (Motion.tilt(x, y, z, rotation) as Obj).fields.mapValues { (k, v) -> if (k == "available") v else (v as Num).v }

    @Test fun flatFaceUpIsLevel() {
        val m = tilt(0.0, 0.0, 9.81)
        assertEquals(TRUE, m["available"])
        assertEquals(mapOf("x" to 0.0, "y" to 0.0, "z" to 1.0, "roll" to 0.0, "pitch" to 0.0, "spin" to 0.0), m - "available")
    }

    @Test fun uprightLeansTheBottomEdgeDown() {
        val m = tilt(0.0, 9.81, 0.0)
        assertEquals(1.0, m["y"])
        assertEquals(90.0, m["pitch"])
        assertEquals(0.0, m["x"])
    }

    @Test fun rightEdgeDownRollsRight() {
        val m = tilt(-Math.sin(Math.toRadians(30.0)), 0.0, Math.cos(Math.toRadians(30.0)))
        assertEquals(0.5, m["x"])
        assertEquals(30.0, m["roll"])
        assertEquals(0.0, m["y"])
    }

    @Test fun followsTheScreenAsItTurns() {
        assertEquals(1.0, tilt(1.0, 0.0, 0.0, Surface.ROTATION_90)["y"])
        assertEquals(1.0, tilt(-1.0, 0.0, 0.0, Surface.ROTATION_270)["y"])
        assertEquals(-1.0, tilt(0.0, 1.0, 0.0, Surface.ROTATION_180)["y"])
    }

    @Test fun spinIsTheTurnBetweenReadingsPerSecond() {
        val spin = Motion.Spin()
        fun around(deg: Double) = Math.toRadians(deg / 2).let { floatArrayOf(0f, 0f, Math.sin(it).toFloat(), Math.cos(it).toFloat()) }
        assertEquals(0.0, spin.add(0, around(0.0)), 0.0)
        var rate = 0.0
        for (i in 1..40) rate = spin.add(i * 20_000_000L, around(i * 2.0))
        assertEquals(100.0, rate, 1.0)
        assertEquals(0.0, spin.add(41 * 20_000_000L + 1_000_000_000L, around(0.0)), 0.0)
    }
}
