package dev.omalauncher.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidWidgetRemovalTest {
    @Test
    fun onlyConfirmedNonReplacementPackageRemovalRemovesItsPlacedWidgets() {
        val placed = mapOf(1 to "example.provider", 2 to "example.other")

        assertEquals(setOf(1), confirmedUninstalledWidgetIds(placed, "example.provider", false))
        assertEquals(emptySet<Int>(), confirmedUninstalledWidgetIds(placed, "example.provider", true))
        assertEquals(emptySet<Int>(), confirmedUninstalledWidgetIds(placed, "missing", false))
    }

    @Test
    fun liveProviderBindingAlwaysPreservesId() {
        assertEquals(false, confirmedUninstalled("example.provider", false))
        assertEquals(false, confirmedUninstalled("example.other", false))
    }

    @Test
    fun absentBindingOnlyRemovesWhenStoredPackageIsAbsent() {
        assertEquals(true, confirmedUninstalled(null, false))
        assertEquals(false, confirmedUninstalled(null, true))
    }
}
