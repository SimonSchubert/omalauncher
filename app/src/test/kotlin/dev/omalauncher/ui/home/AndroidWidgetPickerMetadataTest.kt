package dev.omalauncher.ui.home

import android.appwidget.AppWidgetProviderInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidWidgetPickerMetadataTest {
    @Test
    fun labelsProviderSizesInGridCells() {
        assertEquals("3×2", pickerSizeLabel(3 to 2))
    }

    @Test
    fun entriesGroupByPackageAndSortByDisplayName() {
        val first = entry("z.pkg", "Zeta")
        val second = entry("a.pkg", "Alpha")
        val third = entry("z.pkg", "Z widget")
        val sameNameOtherPackage = entry("b.pkg", "Alpha")
        val grouped = groupWidgetPickerEntries(listOf(first, second, third, sameNameOtherPackage))
        assertEquals("grouped packages: ${grouped.map { it.first }}", listOf("a.pkg", "b.pkg", "z.pkg"), grouped.map { it.first })
        assertEquals(listOf(first, third), grouped.single { it.first == "z.pkg" }.second)
        assertTrue(grouped.flatMap { it.second }.contains(second))
        assertTrue(grouped.flatMap { it.second }.contains(sameNameOtherPackage))
    }

    @Test
    fun samePackageInTwoProfilesIsGroupedSeparately() {
        val personal = entry("app.pkg", "App").copy(profileKey = "0")
        val work = entry("app.pkg", "App (work)").copy(profileKey = "10")
        assertEquals(listOf("app.pkg@0" to listOf(personal), "app.pkg@10" to listOf(work)), groupWidgetPickerEntries(listOf(work, personal)))
    }

    private fun entry(packageName: String, appName: String) = WidgetPickerEntry(
        packageName,
        AppWidgetProviderInfo(),
        "Widget", appName, null, 2 to 1,
    )
}
