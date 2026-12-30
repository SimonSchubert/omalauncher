package dev.omalauncher.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGrantsTest {
    private var now = 0L
    private val grants = AppGrants(setOf("org.always"), { now })

    @Test fun alwaysStays() {
        now = 365L * 24 * 3600_000
        assertTrue(grants.allowed("org.always"))
    }

    @Test fun allowLastsTenMinutes() {
        assertFalse(grants.allowed("org.chat"))
        grants.allow("org.chat", forever = false)
        now += AppGrants.GRANT_MS - 1
        assertTrue(grants.allowed("org.chat"))
        now += 1
        assertFalse(grants.allowed("org.chat"))
    }

    @Test fun grantsOutliveADisconnectWhileTheServiceIsEnabled() {
        grants.allow("org.chat", forever = false)
        assertFalse(grants.forgetUnless(serviceEnabled = true))
        assertTrue(grants.allowed("org.chat"))
        assertTrue(grants.allowed("org.always"))
    }

    @Test fun turningTheServiceOffDropsBoth() {
        grants.allow("org.chat", forever = false)
        grants.allow("org.maps", forever = true)
        assertTrue(grants.forgetUnless(serviceEnabled = false))
        assertFalse(grants.allowed("org.chat"))
        assertFalse(grants.allowed("org.maps"))
        assertFalse(grants.allowed("org.always"))
    }
}
