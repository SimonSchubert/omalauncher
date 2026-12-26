package dev.omalauncher.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.omalauncher.widgets.Cell
import dev.omalauncher.widgets.clampResize
import dev.omalauncher.widgets.clampCellSize

class HomeGridResizeTest {
    @Test
    fun turnedUnequalCellsPublishPhysicalAxesBeforeProviderDimensionsSwapLogicalAxes() {
        val (physicalWidth, physicalHeight) = physicalGridCellAxes(120f, 80f, turned = true)
        assertEquals(80f, physicalWidth)
        assertEquals(120f, physicalHeight)
        val physicalProviderCells = 3 to 2
        val logicalProviderCells = physicalProviderCells.second to physicalProviderCells.first
        assertEquals(2 to 3, logicalProviderCells)
    }

    @Test
    fun resizeHonorsMinimumAndMaximumOnBothAxes() {
        assertEquals(Cell(1, 2, 2, 2), clampResize(Cell(1, 2, 3, 4), Cell(1, 2, 1, 1), 2 to 2, 3 to 4, 6, 8))
        assertEquals(Cell(1, 2, 3, 4), clampResize(Cell(1, 2, 3, 4), Cell(1, 2, 8, 9), 2 to 2, 3 to 4, 6, 8))
    }

    @Test
    fun infeasibleMinimumLeavesCellUnchangedOnEitherAxis() {
        val cell = Cell(1, 2, 3, 4)
        assertEquals(cell, clampResize(cell, Cell(0, 0, 2, 2), 7 to 1, null, 6, 8))
        assertEquals(cell, clampResize(cell, Cell(0, 0, 2, 2), 1 to 9, null, 6, 8))
        assertEquals(cell, clampCellSize(cell, 7 to 1, null, 6, 8))
        assertEquals(cell, clampCellSize(cell, 1 to 9, null, 6, 8))
    }

    @Test
    fun rightResizeHandleIncludesTheOuterGrabBoundary() {
        val edges = edgesAt(IntRect(0, 0, 100, 100), Offset(120f, 50f), grab = 20, sideGrab = 30)

        assertTrue(edges.right)
    }

    @Test
    fun providerResizeModeFiltersPhysicalEdgesBeforeTurnedGridMapping() {
        val horizontal = android.appwidget.AppWidgetProviderInfo.RESIZE_HORIZONTAL
        val vertical = android.appwidget.AppWidgetProviderInfo.RESIZE_VERTICAL
        val both = android.appwidget.AppWidgetProviderInfo.RESIZE_BOTH
        val right = Edges(false, false, true, false)

        assertEquals(right, mapGridEdges(filterResizeEdges(right, horizontal), turned = false))
        assertFalse(mapGridEdges(filterResizeEdges(right, vertical), turned = true).any)
        assertEquals(right, mapGridEdges(filterResizeEdges(right, both), turned = false))
        assertEquals(Edges(false, false, false, true), mapGridEdges(filterResizeEdges(right, horizontal), turned = true))
    }
}
