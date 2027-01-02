package dev.omalauncher.widgets

import android.appwidget.AppWidgetProviderInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidWidgetConfigurationTest {
    @Test
    fun optionalConfigurationIsSkippableWithoutReconfigureSupport() {
        assertTrue(
            hasOptionalInitialWidgetConfiguration(
                AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL,
            ),
        )
    }

    @Test
    fun reconfigureSupportAloneDoesNotMakeConfigurationOptional() {
        assertFalse(
            hasOptionalInitialWidgetConfiguration(
                AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE,
            ),
        )
    }
}
