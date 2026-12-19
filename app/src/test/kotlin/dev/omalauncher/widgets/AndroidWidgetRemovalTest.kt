package dev.omalauncher.widgets

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidWidgetRemovalTest {
    @Test
    fun canceledConfigurationNeverSaves() {
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_CANCELED, "com.sec.android.app.shealth", "com.sec.android.app.shealth"))
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_CANCELED, "com.sec.android.app.shealth", "example.other"))
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_CANCELED, "example.provider", "example.provider"))
        assertEquals(true, shouldSaveConfiguredWidget(Activity.RESULT_OK, "example.provider", "example.provider"))
    }

    @Test
    fun successfulConfigurationRequiresTheSelectedProviderComponent() {
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_OK, "example.provider/.First", "example.provider/.Second"))
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_OK, "example.provider/.First", null))
        assertEquals(false, shouldSaveConfiguredWidget(Activity.RESULT_OK, null, null))
        assertEquals(true, shouldSaveConfiguredWidget(Activity.RESULT_OK, "example.provider/.First", "example.provider/.First"))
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

    @Test
    fun livePackageRemovalRequiresStoredAndActualProviderToMatch() {
        assertEquals(true, packageRemovalMatches("pkg", "pkg", "pkg", false))
        assertEquals(false, packageRemovalMatches("pkg", "other", "pkg", false))
        assertEquals(true, packageRemovalMatches("pkg", null, "pkg", false))
        assertEquals(false, packageRemovalMatches("pkg", "pkg", "pkg", true))
    }

    @Test
    fun invalidLayoutNeverAuthorizesHostIdDeletion() {
        assertEquals(emptySet<Int>(), appWidgetIdsToDelete(setOf(1, 2), emptySet(), emptySet(), false))
    }

    @Test
    fun pendingAndDeclaredIdsSurviveReconciliationCandidateSelection() {
        assertEquals(setOf(3), appWidgetIdsToDelete(setOf(1, 2, 3), setOf(1), setOf(2)))
    }

    @Test
    fun acceptedSavedPlacementCanBeRetainedWithoutLiveHostId() {
        assertEquals(emptySet<Int>(), appWidgetIdsToDelete(emptySet(), setOf(41), emptySet()))
    }
}
