package dev.omalauncher.ui

import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventInput
import org.junit.Assert.assertEquals
import org.junit.Test

class PopupBackGestureTest {
    private class SystemBackGesture : NavigationEventInput() {
        fun started() = dispatchOnBackStarted(NavigationEvent())
        fun progressed() = dispatchOnBackProgressed(NavigationEvent(progress = 0.5f))
        fun cancelled() = dispatchOnBackCancelled()
        fun completed() = dispatchOnBackCompleted()
    }

    @Test fun aBackGestureThatReachesAClosedPopupIsDropped() {
        var backs = 0
        val dispatcher = NavigationEventDispatcher()
        dispatcher.addHandler(object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = true) {
            override fun onBackCompleted() { backs++ }
        })
        val gesture = SystemBackGesture()
        dispatcher.addInput(gesture)
        dispatcher.dispose()

        gesture.started()
        gesture.progressed()
        gesture.cancelled()
        gesture.completed()
        assertEquals(0, backs)
    }
}
