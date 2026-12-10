package dev.omalauncher.ui.home

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileLabelTest {
    private val density = Density(3f)

    @Test fun aRowsHeightDecidesTheNameFromItsWholeCellsAndNotFromItsRoundedPixels() {
        val row = tileRow(cellH = 222f, gap = 6, density = density)
        assertEquals(64.dp, row)
        assertFalse(showsLabel(row))
        assertTrue(showsLabel(row + 1.dp))
    }
}
