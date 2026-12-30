package dev.omalauncher.widgets.render

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LayoutLimitsTest {
    @Test fun aGapStaysWithinWhatALayoutHolds() {
        assertEquals(6.dp, spacing(6.0))
        assertEquals((-6).dp, spacing(-6.0))
        assertEquals(4000.dp, spacing(1e9))
        assertEquals((-4000).dp, spacing(Double.NEGATIVE_INFINITY))
        assertEquals(0.dp, spacing(Double.NaN))
    }

    @Test fun aHugeTextIsCutBeforeItIsLaidOut() {
        val ordinary = AnnotatedString("a\n".repeat(9_000))
        assertSame(ordinary, fitting(ordinary))
        assertEquals(10_000, fitting(AnnotatedString("a\n".repeat(500_000))).text.lines().size)
        assertEquals(200_000, fitting(AnnotatedString("a".repeat(300_000))).length)
    }
}
