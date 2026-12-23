package dev.omalauncher.pp.apps

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateSpaceTest {
    @Test fun onAndroid15TheDrawersSwitchHidesIt() {
        assertTrue(hidesWhileLocked(sdk = 35, own = true, android = null))
        assertFalse(hidesWhileLocked(sdk = 35, own = false, android = null))
    }

    @Test fun fromAndroid16OnAndroidsSettingHidesIt() {
        assertTrue(hidesWhileLocked(sdk = 36, own = false, android = true))
        assertFalse(hidesWhileLocked(sdk = 36, own = false, android = false))
    }

    @Test fun aSwitchLeftOnUnderAndroid15HidesNothingAfterTheUpdate() {
        assertFalse(hidesWhileLocked(sdk = 36, own = true, android = false))
        assertFalse(hidesWhileLocked(sdk = 37, own = true, android = null))
    }
}
