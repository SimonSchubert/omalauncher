package dev.omalauncher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemShadeTest {
    @Test fun splitUsesTheHalfWhereTheSwipeStarted() {
        assertEquals(SystemShade.Notifications, SystemShade.forSwipe("split-shade", SystemShade.startsOnRight(635f, 1272)))
        assertEquals(SystemShade.QuickSettings, SystemShade.forSwipe("split-shade", SystemShade.startsOnRight(636f, 1272)))
        assertFalse(SystemShade.startsOnRight(200f, 401))
        assertTrue(SystemShade.startsOnRight(200.5f, 401))
    }

    @Test fun directActionsIgnoreTheSideAndPanelsStayPanels() {
        for (right in listOf(false, true)) {
            assertEquals(SystemShade.Notifications, SystemShade.forSwipe("notifications", right))
            assertEquals(SystemShade.QuickSettings, SystemShade.forSwipe("quick-settings", right))
            assertNull(SystemShade.forSwipe("controls.owl", right))
            assertNull(SystemShade.forSwipe("none", right))
        }
        assertNull(SystemShade.forAction("split-shade"))
    }
}
