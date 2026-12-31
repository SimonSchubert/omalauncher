package dev.omalauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CutToFitTest {
    @Test fun ordinaryCodeIsShownAsItIs() {
        val text = "a\n".repeat(500)
        assertSame(text, text.cutToFit())
    }

    @Test fun tooManyLinesAreCut() {
        val cut = "\n".repeat(1_500_000).cutToFit()
        assertEquals(20_001, cut.lines().size)
        assertTrue(cut.endsWith("…"))
    }

    @Test fun aTooLongLineIsCut() {
        assertEquals(10_001, "x".repeat(20_000).cutToFit().length)
    }
}
