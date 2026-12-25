package dev.omalauncher.pp.ui.home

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
        assertFalse(showsLabel(row, row))
        assertFalse(showsLabel(row + 0.33.dp, row))
    }

    @Test fun twoRowsOnEitherSideOfTheLineAgreeOnTheName() {
        val hides = tileRow(cellH = 222f, gap = 6, density = density)
        assertFalse(showsLabel(hides, hides))
        assertFalse(showsLabel(hides - 0.33.dp, hides))
        val names = tileRow(cellH = 225f, gap = 6, density = density)
        assertTrue(showsLabel(names, names))
        assertTrue(showsLabel(names - 0.33.dp, names))
    }

    @Test fun aTileTallerThanOneRowKeepsItsNameWhateverTheRowSays() {
        val row = 40.dp
        assertFalse(showsLabel(row, row))
        assertTrue(showsLabel(88.dp, row))
        assertTrue(showsLabel(128.dp, row))
    }

    @Test fun withoutAPageRowTheTilesOwnHeightDecides() {
        assertFalse(showsLabel(64.dp, null))
        assertTrue(showsLabel(65.dp, null))
    }
}
