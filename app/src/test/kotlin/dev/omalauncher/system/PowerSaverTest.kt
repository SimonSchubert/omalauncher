package dev.omalauncher.system

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerSaverTest {
    @Test
    fun widgetsKeepTheirRateUntilSaverCapsItAt20() {
        assertEquals(60.0, PowerSaver.frameRate(60.0, saver = false), 0.0)
        assertEquals(20.0, PowerSaver.frameRate(60.0, saver = true), 0.0)
        assertEquals(10.0, PowerSaver.frameRate(10.0, saver = true), 0.0)
    }

    @Test
    fun saverRaisesShortPollsToAFloorAndLeavesLongOnes() {
        assertEquals(1_000L, PowerSaver.pollMillis("cmd", 1_000L, saver = false))
        assertEquals(15_000L, PowerSaver.pollMillis("cmd", 1_000L, saver = true))
        assertEquals(120_000L, PowerSaver.pollMillis("http", 5_000L, saver = true))
        assertEquals(10_000L, PowerSaver.pollMillis("android.battery", 1_000L, saver = true))
        assertEquals(1_800_000L, PowerSaver.pollMillis("http", 1_800_000L, saver = true))
    }

    @Test
    fun saverLeavesClocksAlone() {
        assertEquals(1_000L, PowerSaver.pollMillis("clock", 1_000L, saver = true))
    }

    @Test
    fun aFailedFetchStillRetriesSoonUnderSaver() {
        assertEquals(30_000L, PowerSaver.nextPollMillis("http", every = 600_000L, lastWait = 30_000L, saver = true))
        assertEquals(600_000L, PowerSaver.nextPollMillis("http", every = 600_000L, lastWait = 600_000L, saver = true))
        assertEquals(120_000L, PowerSaver.nextPollMillis("http", every = 5_000L, lastWait = 5_000L, saver = true))
        assertEquals(5_000L, PowerSaver.nextPollMillis("http", every = 5_000L, lastWait = 5_000L, saver = false))
    }
}
