package dev.omalauncher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeGesturesTest {
    @Test fun leftEdgeSwipeRightTriggersBackOnce() {
        val r = EdgeGestureRecognizer(Edge.Left, thresholdPx = 40f)
        r.down(0f, 500f)
        assertNull(r.move(20f, 500f))
        assertEquals(EdgeAction.Back, r.move(45f, 510f))
        assertNull(r.move(90f, 510f))
        assertNull(r.up(90f, 510f))
    }

    @Test fun rightEdgeSwipeLeftTriggersBackOnce() {
        val r = EdgeGestureRecognizer(Edge.Right, thresholdPx = 40f)
        r.down(1000f, 500f)
        assertNull(r.move(980f, 500f))
        assertEquals(EdgeAction.Back, r.move(950f, 495f))
        assertNull(r.move(900f, 495f))
    }

    @Test fun mostlyVerticalSideSwipeDoesNotTriggerBack() {
        val r = EdgeGestureRecognizer(Edge.Left, thresholdPx = 40f)
        r.down(0f, 500f)
        assertNull(r.move(45f, 650f))
        assertNull(r.up(45f, 650f))
    }

    @Test fun bottomQuickSwipeUpTriggersHome() {
        val r = EdgeGestureRecognizer(Edge.Bottom, thresholdPx = 40f)
        r.down(500f, 1000f)
        assertFalse(r.bottomReady(500f, 980f))
        assertTrue(r.bottomReady(505f, 950f))
        assertEquals(EdgeAction.Home, r.up(505f, 940f))
    }

    @Test fun bottomSwipeUpAndHoldTriggersRecentsWithoutHomeOnRelease() {
        val r = EdgeGestureRecognizer(Edge.Bottom, thresholdPx = 40f)
        r.down(500f, 1000f)
        assertTrue(r.bottomReady(500f, 940f))
        assertEquals(EdgeAction.Recents, r.hold())
        assertNull(r.hold())
        assertNull(r.up(500f, 940f))
    }

    @Test fun sideEdgeLongSwipeUpTriggersSplitScreen() {
        val left = EdgeGestureRecognizer(Edge.Left, thresholdPx = 40f)
        left.down(10f, 600f)
        assertNull(left.move(10f, 550f))
        assertEquals(EdgeAction.SplitScreen, left.move(12f, 510f))
        assertNull(left.move(12f, 450f))

        val right = EdgeGestureRecognizer(Edge.Right, thresholdPx = 40f)
        right.down(1000f, 600f)
        assertEquals(EdgeAction.SplitScreen, right.move(995f, 500f))
    }
}
