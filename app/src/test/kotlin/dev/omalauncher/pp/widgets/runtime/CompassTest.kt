package dev.omalauncher.pp.widgets.runtime

import android.view.Surface
import dev.omalauncher.pp.widgets.lang.FALSE
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class CompassTest {
    private fun flatTurned(deg: Double): DoubleArray {
        val a = Math.toRadians(deg)
        return doubleArrayOf(cos(a), sin(a), 0.0, -sin(a), cos(a), 0.0, 0.0, 0.0, 1.0)
    }

    private fun uprightFacing(deg: Double): DoubleArray {
        val a = Math.toRadians(deg)
        return doubleArrayOf(cos(a), 0.0, -sin(a), -sin(a), 0.0, -cos(a), 0.0, 1.0, 0.0)
    }

    @Test fun flatTopToNorthIsZero() {
        assertEquals(0.0, Compass.heading(flatTurned(0.0), Surface.ROTATION_0)!!, 1e-9)
    }

    @Test fun flatTurnedClockwiseFromAboveHeadsEast() {
        assertEquals(90.0, Compass.heading(flatTurned(90.0), Surface.ROTATION_0)!!, 1e-9)
        assertEquals(270.0, Compass.heading(flatTurned(-90.0), Surface.ROTATION_0)!!, 1e-9)
    }

    @Test fun uprightGoesByWhereTheBackFaces() {
        assertEquals(0.0, Compass.heading(uprightFacing(0.0), Surface.ROTATION_0)!!, 1e-9)
        assertEquals(90.0, Compass.heading(uprightFacing(90.0), Surface.ROTATION_0)!!, 1e-9)
    }

    @Test fun followsTheScreenAsItTurns() {
        assertEquals(90.0, Compass.heading(flatTurned(0.0), Surface.ROTATION_90)!!, 1e-9)
        assertEquals(180.0, Compass.heading(flatTurned(0.0), Surface.ROTATION_180)!!, 1e-9)
        assertEquals(270.0, Compass.heading(flatTurned(0.0), Surface.ROTATION_270)!!, 1e-9)
    }

    @Test fun noHeadingWithoutAHorizontalDirection() {
        assertNull(Compass.heading(DoubleArray(9), Surface.ROTATION_0))
    }

    @Test fun valueRoundsAndNamesTheAccuracy() {
        val v = (Compass.value(359.97, 3, 48.04) as Obj).fields
        assertEquals(Num(0.0), v["heading"])
        assertEquals(Str("high"), v["accuracy"])
        assertEquals(Num(48.0), v["field"])
        val none = (Compass.value(null, 0, null) as Obj).fields
        assertEquals(FALSE, none["available"])
        assertEquals(Null, none["heading"])
        assertEquals(Str("unreliable"), none["accuracy"])
    }
}
