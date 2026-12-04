package dev.omalauncher.ui

import android.Manifest
import android.content.pm.PackageInstaller
import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestrictedSettingsTest {
    private val v = Build.VERSION_CODES.VANILLA_ICE_CREAM

    @Test fun smsFromAnythingButAStoreIsBlocked() {
        assertTrue(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v, PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE))
        assertTrue(RestrictedSettings.blocks(Manifest.permission.SEND_SMS, v + 2, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE))
        assertTrue(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v + 2, PackageInstaller.PACKAGE_SOURCE_OTHER))
        assertTrue(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v, PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED))
        assertTrue(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v, null))
    }

    @Test fun storesAskNormally() {
        assertFalse(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v, PackageInstaller.PACKAGE_SOURCE_STORE))
    }

    @Test fun beforeAndroid15AndOtherPermissionsAskNormally() {
        assertFalse(RestrictedSettings.blocks(Manifest.permission.READ_SMS, v - 1, PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE))
        assertFalse(RestrictedSettings.blocks(Manifest.permission.READ_CALL_LOG, v, PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE))
    }

    @Test fun accessibilityFromAFileIsBlockedFromAndroid13() {
        val t = Build.VERSION_CODES.TIRAMISU
        assertTrue(RestrictedSettings.blocksAccessibility(t, PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE))
        assertTrue(RestrictedSettings.blocksAccessibility(t, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE))
        assertFalse(RestrictedSettings.blocksAccessibility(t, PackageInstaller.PACKAGE_SOURCE_STORE))
        assertFalse(RestrictedSettings.blocksAccessibility(t - 1, PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE))
    }
}
