package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import org.junit.Assert.assertEquals
import org.junit.Test

class SurroundingsTest {
    @Test fun standardPressureIsSeaLevel() {
        assertEquals(0.0, Surroundings.altitude(1013.25), 0.01)
        assertEquals(1000.0, Surroundings.altitude(898.75), 5.0)
    }

    @Test fun missingSensorsAreNull() {
        val v = (Surroundings.value(mapOf("pressure" to 1013.2549, "light" to 312.6)) as Obj).fields
        assertEquals(Num(1013.3), v["pressure"])
        assertEquals(Num(0.0), v["altitude"])
        assertEquals(Num(313.0), v["light"])
        assertEquals(Null, v["temp"])
        assertEquals(Null, v["humidity"])
    }
}
