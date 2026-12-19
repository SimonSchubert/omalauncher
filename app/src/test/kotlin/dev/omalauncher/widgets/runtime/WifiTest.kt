package dev.omalauncher.widgets.runtime

import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import org.junit.Assert.assertEquals
import org.junit.Test

class WifiTest {
    private val bars = { rssi: Int -> if (rssi >= -66) 3 else 1 }

    private fun field(
        source: Value,
        name: String,
    ): Value = (source as Obj).fields.getValue(name)

    @Test fun aRadioThatIsOffReadsNoNetworkAndNoSignal() {
        val w = wifiValue(enabled = false, connected = false, rssi = null, bars = bars)
        assertEquals(false, (field(w, "enabled") as Bool).v)
        assertEquals(false, (field(w, "connected") as Bool).v)
        assertEquals(Null, field(w, "signal"))
        assertEquals(Null, field(w, "rssi"))
    }

    @Test fun aConnectedNetworkReadsItsSignalInBarsAndInDbm() {
        val w = wifiValue(enabled = true, connected = true, rssi = -60, bars = bars)
        assertEquals(true, (field(w, "enabled") as Bool).v)
        assertEquals(true, (field(w, "connected") as Bool).v)
        assertEquals(3.0, (field(w, "signal") as Num).v, 0.0)
        assertEquals(-60.0, (field(w, "rssi") as Num).v, 0.0)
        val weak = wifiValue(enabled = true, connected = true, rssi = -80, bars = bars)
        assertEquals(1.0, (field(weak, "signal") as Num).v, 0.0)
        assertEquals(-80.0, (field(weak, "rssi") as Num).v, 0.0)
    }

    @Test fun aSignalThePhoneCannotReadIsNull() {
        for (none in listOf(NO_RSSI, Int.MIN_VALUE)) {
            val w = wifiValue(enabled = true, connected = true, rssi = none, bars = bars)
            assertEquals(none.toString(), true, (field(w, "connected") as Bool).v)
            assertEquals(none.toString(), Null, field(w, "signal"))
            assertEquals(none.toString(), Null, field(w, "rssi"))
        }
    }
}
