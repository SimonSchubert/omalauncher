package dev.omalauncher.pp.widgets.render

import androidx.compose.ui.unit.Constraints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridSizeTest {
    @Test fun aBoundedGridSplitsItsWidth() {
        assertEquals(30, gridCell(100, 500, 3, 5))
        assertEquals(100, gridWidth(0, 100, 3, 5, 30))
    }

    @Test fun aGridInASidewaysScrollSplitsTheWindowsWidth() {
        val cell = gridCell(Constraints.Infinity, 500, 3, 10)
        assertEquals(160, cell)
        assertEquals(500, gridWidth(0, Constraints.Infinity, 3, 10, cell))
        assertEquals(600, gridWidth(600, Constraints.Infinity, 3, 10, cell))
    }

    @Test fun aGridWithNoWidthAnywhereStaysMeasurable() {
        val cell = gridCell(Constraints.Infinity, 0, 12, 1000)
        val c = Constraints.fitPrioritizingWidth(0, cell, 0, Constraints.Infinity)
        assertEquals(cell, c.maxWidth)
        assertTrue(gridWidth(0, Constraints.Infinity, 12, 1000, cell) in 0 until (1 shl 24))
    }

    @Test fun gapsWiderThanTheRoomLeaveEmptyCells() {
        assertEquals(0, gridCell(100, 500, 3, 100))
    }
}
