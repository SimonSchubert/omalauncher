package dev.omalauncher.widgets.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorValuesTest {
    @Test fun aReadingWithNaNOrInfinityIsRefused() {
        assertFalse(floatArrayOf(0f, Float.NaN, 0f).startsFinite(3))
        assertFalse(floatArrayOf(0f, 0f, Float.NEGATIVE_INFINITY).startsFinite(3))
    }

    @Test fun onlyTheValuesThatAreReadCount() {
        assertTrue(floatArrayOf(0f, 0f, 0f, 1f, Float.NaN).startsFinite(4))
    }

    @Test fun aRotationVectorWithoutItsFourthValueIsFine() {
        assertTrue(floatArrayOf(0f, 0f, 1f).startsFinite(4))
    }
}
