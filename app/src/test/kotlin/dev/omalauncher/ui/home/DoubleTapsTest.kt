package dev.omalauncher.ui.home

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapsTest {
    private fun taps() = DoubleTaps(timeoutMillis = 300, slop = 100f)

    @Test fun twoQuickTapsInPlaceAreADoubleTap() {
        val t = taps()
        assertFalse(t.tap(0, 80, Offset(10f, 10f)))
        assertTrue(t.tap(250, 330, Offset(60f, 40f)))
    }

    @Test fun aSlowSecondTapStartsOver() {
        val t = taps()
        assertFalse(t.tap(0, 80, Offset.Zero))
        assertFalse(t.tap(400, 480, Offset.Zero))
        assertTrue(t.tap(600, 680, Offset.Zero))
    }

    @Test fun aSecondTapFarAwayStartsOver() {
        val t = taps()
        assertFalse(t.tap(0, 80, Offset.Zero))
        assertFalse(t.tap(150, 230, Offset(300f, 0f)))
        assertTrue(t.tap(300, 380, Offset(320f, 10f)))
    }

    @Test fun aThirdTapIsNotASecondDoubleTap() {
        val t = taps()
        t.tap(0, 80, Offset.Zero)
        assertTrue(t.tap(150, 230, Offset.Zero))
        assertFalse(t.tap(300, 380, Offset.Zero))
    }

    @Test fun anotherTouchInBetweenStartsOver() {
        val t = taps()
        t.tap(0, 80, Offset.Zero)
        t.reset()
        assertFalse(t.tap(150, 230, Offset.Zero))
    }
}
