package dev.omalauncher.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartedActivitiesTest {
    private val started = StartedActivities()

    @Test fun noneAtFirst() {
        assertFalse(started.any)
    }

    @Test fun anyStartedActivityCounts() {
        started.start()
        assertTrue(started.any)
        started.stop()
        assertFalse(started.any)
    }

    @Test fun stopAfterTheNextStartStaysStarted() {
        started.start()
        started.start()
        started.stop()
        assertTrue(started.any)
        started.stop()
        assertFalse(started.any)
    }

    @Test fun extraStopDoesNotGoNegative() {
        started.stop()
        started.start()
        assertTrue(started.any)
    }
}
