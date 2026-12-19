package dev.omalauncher.widgets

import org.junit.Assert.*
import org.junit.Test

class AndroidWidgetProviderSizeTest {
    private val geometry = WidgetGridGeometry(100f, 80f, 10, 500, 400, 5, 5, Screen.MAIN, false)

    private fun size(g: WidgetGridGeometry? = geometry, screen: Screen = Screen.MAIN, turned: Boolean = false,
                     minW: Int = 0, minH: Int = 0, targetW: Int? = null, targetH: Int? = null,
                      maxW: Int = 0, maxH: Int = 0) =
        providerCellSize(g, screen, turned, minW, minH, targetW, targetH, maxW, maxH)

    @Test fun physicalCeilGapAndUnequalAxes() {
        assertEquals(2 to 3, size(minW = 180, minH = 151).target)
    }

    @Test fun turnedMapsPhysicalAxesToLogicalAxes() {
        assertEquals(3 to 2, size(turned = true, minW = 180, minH = 151).target)
    }

    @Test fun targetsAndMaximaRespectBounds() {
        val actual = size(minW = 100, minH = 80, targetW = 4, targetH = 4, maxW = 210, maxH = 170)
        assertEquals(2 to 2, actual.target)
        assertEquals(2 to 2, actual.maximum)
    }

    @Test fun maximumRoundsDownAtPhysicalCellBoundary() {
        val actual = size(maxW = 209, maxH = 159)
        assertEquals(2 to 2, actual.maximum)
    }

    @Test fun maximumIncludesExactCellBoundary() {
        val actual = size(maxW = 210, maxH = 160)
        assertEquals(2 to 2, actual.maximum)
    }

    @Test fun minimumResizeIsOneByOneAndInitialTargetIsPreserved() {
        val actual = size(targetW = 2, targetH = 2)
        assertEquals(1 to 1, actual.minimum)
        assertEquals(2 to 2, actual.target)
        assertTrue(actual.fits)
    }

    @Test fun denseGridKeepsTwoByOneTarget() {
        val dense = WidgetGridGeometry(30f, 30f, 6, 432, 432, 12, 12, Screen.MAIN, false)
        val actual = size(g = dense, targetW = 2, targetH = 1)
        assertEquals(1 to 1, actual.minimum)
        assertEquals(2 to 1, actual.target)
    }

    @Test fun outOfGridTargetCellsFallBackToProviderDimensions() {
        val actual = size(minW = 110, minH = 80, targetW = 16, targetH = 13)
        assertEquals(2 to 2, actual.target)
        assertTrue(actual.fits)
    }

    @Test fun oversizedProviderDimensionsAreBoundedByGridCapacity() {
        val actual = size(minW = 1800, minH = 1040, targetW = 16, targetH = 13)
        assertEquals(5 to 5, actual.target)
        assertEquals(5 to 5, actual.maximum)
        assertTrue(actual.fits)
    }

    @Test fun missingOrWrongScreenGeometryIsNotReady() {
        assertFalse(size(null).geometryReady)
        assertFalse(size(screen = Screen.COVER).geometryReady)
    }

    @Test fun oversizedMinimumIsBoundedToAvailableColumnsAndRows() {
        val actual = size(minW = 900, minH = 500)
        assertEquals(5 to 5, actual.target)
        assertTrue(actual.fits)
    }

    @Test fun minimumAtPhysicalGridBoundaryFits() {
        val exactGrid = geometry.copy(cellWidthPx = 102f, cellHeightPx = 82f)
        val actual = size(g = exactGrid, minW = 500, minH = 400)
        assertEquals(5 to 5, actual.target)
        assertTrue(actual.fits)
    }

    @Test fun tallProviderMinimumIsBoundedToViewport() {
        val tallGrid = geometry.copy(rows = 20, availableHeightPx = 300)
        val actual = size(g = tallGrid, minH = 350)
        assertTrue(actual.minimum.second <= tallGrid.rows)
        assertTrue(actual.fits)
    }

    @Test fun turnedProviderMinimumIsBoundedToGridAxes() {
        val narrowViewport = geometry.copy(availableWidthPx = 180, columns = 20, rows = 20, turned = true)
        val actual = size(g = narrowViewport, turned = true, minW = 200)
        assertTrue(actual.minimum.second <= narrowViewport.rows)
        assertTrue(actual.fits)
    }

    @Test fun absentMaximumUsesGridCapacity() {
        val actual = size()
        assertEquals(5 to 5, actual.maximum)
    }

    @Test fun turnedAbsentMaximumUsesSwappedLogicalCapacity() {
        val actual = size(g = geometry.copy(columns = 4, rows = 3), turned = true)
        assertEquals(4 to 3, actual.maximum)
    }
}
