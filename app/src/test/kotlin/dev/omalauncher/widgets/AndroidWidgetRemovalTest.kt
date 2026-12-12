package dev.omalauncher.widgets

import android.content.ComponentName
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidWidgetRemovalTest {
    @Test
    fun onlyConfirmedNonReplacementPackageRemovalRemovesItsPlacedWidgets() {
        val provider = ComponentName("example.provider", "example.provider.Widget")
        val other = ComponentName("example.other", "example.other.Widget")
        val placed = mapOf(1 to provider, 2 to other)

        assertEquals(setOf(1), confirmedUninstalledWidgetIds(placed, "example.provider", false))
        assertEquals(emptySet<Int>(), confirmedUninstalledWidgetIds(placed, "example.provider", true))
        assertEquals(emptySet<Int>(), confirmedUninstalledWidgetIds(placed, "missing", false))
    }
}
