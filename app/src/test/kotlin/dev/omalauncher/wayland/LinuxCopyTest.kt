package dev.omalauncher.wayland

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxCopyTest {
    @Test fun aLinuxCopyStandsUntilAndroidCopiesSomething() {
        assertTrue(linuxCopyStands(copied = 5, visible = 5, fromLinux = true))
        assertFalse(linuxCopyStands(copied = 5, visible = 9, fromLinux = false))
    }

    @Test fun aClipboardAndroidHidesSaysNothing() {
        assertTrue(linuxCopyStands(copied = 5, visible = null, fromLinux = false))
        assertTrue(linuxCopyStands(copied = null, visible = null, fromLinux = false))
    }

    @Test fun aCopyMadeWhileHiddenIsKnownByItsLabel() {
        assertTrue(linuxCopyStands(copied = null, visible = 9, fromLinux = true))
        assertFalse(linuxCopyStands(copied = null, visible = 9, fromLinux = false))
    }
}
