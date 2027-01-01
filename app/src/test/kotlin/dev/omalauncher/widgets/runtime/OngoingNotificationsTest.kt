package dev.omalauncher.widgets.runtime

import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OngoingNotificationsTest {
    private val ongoing = Notification.FLAG_ONGOING_EVENT
    private val low = NotificationManager.IMPORTANCE_LOW
    private val min = NotificationManager.IMPORTANCE_MIN

    @Test fun timersAndForegroundServicesCount() {
        assertTrue(countsAsOngoing(ongoing, null, low, false))
        assertTrue(countsAsOngoing(Notification.FLAG_FOREGROUND_SERVICE, Notification.CATEGORY_NAVIGATION, low, false))
    }

    @Test fun ordinaryNotificationsAndSummariesDoNot() {
        assertFalse(countsAsOngoing(0, null, low, false))
        assertFalse(countsAsOngoing(ongoing or Notification.FLAG_GROUP_SUMMARY, null, low, false))
    }

    @Test fun playersAreLeftToAndroidMedia() {
        assertFalse(countsAsOngoing(ongoing, null, low, true))
        assertFalse(countsAsOngoing(ongoing, Notification.CATEGORY_TRANSPORT, low, false))
    }

    @Test fun minimizedOnesAreLeftOutUnlessTheyAreCalls() {
        assertFalse(countsAsOngoing(ongoing, Notification.CATEGORY_SERVICE, min, false))
        assertTrue(countsAsOngoing(ongoing, Notification.CATEGORY_CALL, min, false))
    }

    @Test fun progressIsAPercentWhenItIsKnown() {
        assertEquals(50, progressPercent(5, 10, false))
        assertEquals(100, progressPercent(12, 10, false))
        assertEquals(99, progressPercent(Int.MAX_VALUE - 1, Int.MAX_VALUE, false))
        assertNull(progressPercent(5, 10, true))
        assertNull(progressPercent(0, 0, false))
    }
}
