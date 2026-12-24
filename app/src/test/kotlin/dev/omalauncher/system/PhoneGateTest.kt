package dev.omalauncher.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneGateTest {
    private val activities = StartedActivities()
    private var bubbleInUse = false
    private val gate = PhoneGate(activities) { bubbleInUse }

    @Test fun closedWithNothingOnScreen() {
        assertFalse(gate.open())
    }

    @Test fun openWhileAnActivityIsStarted() {
        activities.start()
        assertTrue(gate.open())
        activities.stop()
        assertFalse(gate.open())
    }

    @Test fun openWhileTheBubbleIsInUseOverAnotherApp() {
        bubbleInUse = true
        assertTrue(gate.open())
        bubbleInUse = false
        assertFalse(gate.open())
    }
}
