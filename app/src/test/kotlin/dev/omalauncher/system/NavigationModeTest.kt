package dev.omalauncher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationModeTest {
    @Test fun interactionModeWinsOverTheSecureSetting() {
        assertEquals(NavigationMode.Gestures, NavigationMode.of(2, 0))
        assertEquals(NavigationMode.Buttons, NavigationMode.of(0, 2))
        assertEquals(NavigationMode.TwoButton, NavigationMode.of(1, 2))
    }

    @Test fun missingInteractionModeFallsBackToTheSecureSetting() {
        assertEquals(NavigationMode.Buttons, NavigationMode.of(null, 0))
        assertEquals(NavigationMode.Gestures, NavigationMode.of(null, 2))
        assertEquals(NavigationMode.Unknown, NavigationMode.of(null, null))
        assertEquals(NavigationMode.Unknown, NavigationMode.of(9, 9))
    }

    @Test fun honorCodesMapToButtonsAndGestures() {
        assertEquals(NavigationMode.Buttons, NavigationMode.of(null, 101))
        assertEquals(NavigationMode.Gestures, NavigationMode.of(105, 0))
        assertEquals(NavigationMode.Gestures, NavigationMode.of(null, 106))
        assertTrue(NavigationMode.honor("HONOR"))
        assertTrue(NavigationMode.honor("Huawei"))
        assertFalse(NavigationMode.honor("Google"))
    }

    @Test fun keysRoundTripAndUnknownKeysAreRejected() {
        for (mode in NavigationMode.entries) {
            assertEquals(mode, NavigationMode.fromKey(mode.key))
        }
        assertNull(NavigationMode.fromKey("swipe"))
        assertEquals(0, NavigationMode.secureValue(NavigationMode.Buttons))
        assertEquals(1, NavigationMode.secureValue(NavigationMode.TwoButton))
        assertEquals(2, NavigationMode.secureValue(NavigationMode.Gestures))
        assertEquals(101, NavigationMode.secureValue(NavigationMode.Buttons, honor = true))
        assertEquals(105, NavigationMode.secureValue(NavigationMode.Gestures, honor = true))
        assertNull(NavigationMode.secureValue(NavigationMode.Unknown))
    }

    @Test fun aSecureWriteAloneDoesNotCountWhenTheOverlayStaysOnButtons() {
        assertFalse(NavigationMode.switched(0, 2, NavigationMode.Gestures))
        assertTrue(NavigationMode.switched(2, 2, NavigationMode.Gestures))
        assertTrue(NavigationMode.switched(null, 2, NavigationMode.Gestures))
        assertFalse(NavigationMode.switched(null, 0, NavigationMode.Gestures))
    }
}
