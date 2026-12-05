package dev.omalauncher.apps

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutKeyTest {
    @Test fun idsCantPassForAnotherProfile() {
        assertNotEquals(androidShortcutKey(ShortcutRef("com.brave.browser", "10#site"), null), androidShortcutKey(ShortcutRef("com.brave.browser", "site"), 10))
        assertNotEquals(androidShortcutKey(ShortcutRef("com.brave.browser", "#site"), null), androidShortcutKey(ShortcutRef("com.brave.browser", "site"), null))
    }

    @Test fun startsWithItsPackage() {
        assertTrue(androidShortcutKey(ShortcutRef("com.brave.browser", "site"), 10).startsWith("com.brave.browser/"))
    }
}
