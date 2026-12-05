package dev.omalauncher

import dev.omalauncher.ShareInActivity.Companion.readableShare
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareInTest {
    @Test fun onlyContentUrisAreReadNeverPathsTheLauncherCouldOpenItself() {
        assertTrue(readableShare("content"))
        for (scheme in listOf("file", "FILE", "CONTENT", "android.resource", "http", "", null)) assertFalse("$scheme", readableShare(scheme))
    }
}
