package dev.omalauncher.apps

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchFlagsTest {
    @Test fun noAnimationUnlessAnimated() {
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION, launchFlags(false))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, launchFlags(true))
    }

    @Test fun extraFlagsStayEitherWay() {
        val extra = Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or extra or Intent.FLAG_ACTIVITY_NO_ANIMATION, launchFlags(false, extra))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or extra, launchFlags(true, extra))
    }
}
