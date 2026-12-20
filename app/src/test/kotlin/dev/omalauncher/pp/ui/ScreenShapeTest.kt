package dev.omalauncher.pp.ui

import android.view.Surface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ScreenShapeTest {
    @Test fun cornersTurnWithTheScreen() {
        assertEquals(listOf(10f, 10f, 20f, 20f), turnedCorners(10f, 20f, Surface.ROTATION_0))
        assertEquals(listOf(10f, 20f, 20f, 10f), turnedCorners(10f, 20f, Surface.ROTATION_90))
        assertEquals(listOf(20f, 20f, 10f, 10f), turnedCorners(10f, 20f, Surface.ROTATION_180))
        assertEquals(listOf(20f, 10f, 10f, 20f), turnedCorners(10f, 20f, Surface.ROTATION_270))
    }

    @Test fun aDisplayWithoutAShapeSpecFallsBackToTheCorners() {
        val emptyPathString = { throw IllegalArgumentException("Path string cannot be empty.") }
        assertNull(unlessSpecEmpty(0, emptyPathString))
        assertNull(unlessSpecEmpty(-1, emptyPathString))
        assertEquals("M0,0", unlessSpecEmpty(4) { "M0,0" })
    }

    @Test fun aSpecAndroidCantReadFallsBackToTheCorners() {
        assertNull(unlessSpecEmpty(4) { throw IllegalArgumentException("Path string cannot be empty.") })
    }

    @Test fun aShapeThatIsntTheWindowsSizeIsIgnored() {
        assertTrue(spansWindow(Rect(0f, 0f, 1440f, 3120f), 1440, 3120))
        assertTrue(spansWindow(Rect(0f, 0f, 1439.5f, 3119.5f), 1440, 3120))
        assertTrue(!spansWindow(Rect(0f, 0f, 1000f, 1000f), 1440, 3120))
        assertTrue(!spansWindow(Rect(0f, 0f, 1080f, 2400f), 1440, 3168))
    }

    @Test fun anyNodeGetsTheScreensCornerRadii() {
        val shape = ScreenShape(1080, 2400, Surface.ROTATION_0, listOf(100f, 100f, 120f, 120f), null)
        val outline = shape.createOutline(Size(500f, 300f), LayoutDirection.Rtl, Density(1f)) as Outline.Rounded
        assertEquals(CornerRadius(100f), outline.roundRect.topLeftCornerRadius)
        assertEquals(CornerRadius(120f), outline.roundRect.bottomLeftCornerRadius)
        assertEquals(120f, shape.radius)
    }

    @Test fun theBorderIsEvenOnTheSidesAndThickerHalfwayRoundTheCorner() {
        val center = Offset(540f, 1212f)
        val side = insetOutline(listOf(OutlinePoint(Offset(0f, 1000f), Offset(0f, -1f))), center, 5f, 2f).single()
        assertEquals(Offset(5f, 1000f), side)
        val r = 138f
        val onCurve = Offset(r - r / sqrt(2f), r - r / sqrt(2f))
        val halfway = insetOutline(listOf(OutlinePoint(onCurve, Offset(1f, -1f))), center, 5f, 2f).single()
        assertEquals(7f, (halfway - onCurve).getDistance(), 0.001f)
        assertEquals(halfway.x - onCurve.x, halfway.y - onCurve.y, 0.001f)
    }

    @Test fun theInsetPointsInwardWhicheverWayTheOutlineRuns() {
        val center = Offset(540f, 1212f)
        val clockwise = insetOutline(listOf(OutlinePoint(Offset(1080f, 500f), Offset(0f, 1f))), center, 5f, 2f).single()
        val anticlockwise = insetOutline(listOf(OutlinePoint(Offset(1080f, 500f), Offset(0f, -1f))), center, 5f, 2f).single()
        assertEquals(Offset(1075f, 500f), clockwise)
        assertEquals(Offset(1075f, 500f), anticlockwise)
    }

    @Test fun straightSidesKeepOnlyTheirEnds() {
        val side = List(1000) { OutlinePoint(Offset(it.toFloat(), 0f), Offset(1f, 0f)) }
        val down = List(1000) { OutlinePoint(Offset(1000f, it.toFloat()), Offset(0f, 1f)) }
        val back = List(1000) { OutlinePoint(Offset(1000f - it, 1000f), Offset(-1f, 0f)) }
        val up = List(1000) { OutlinePoint(Offset(0f, 1000f - it), Offset(0f, -1f)) }
        val kept = withoutStraightRuns(side + down + back + up)
        assertEquals(8, kept.size)
        assertEquals(listOf(0f, 999f), kept.take(2).map { it.position.x })
    }

    @Test fun roundCornersKeepTheirPoints() {
        val r = 138f
        val corner = List(217) { (it / r).let { a -> OutlinePoint(Offset(r * cos(a), r * sin(a)), Offset(-sin(a), cos(a))) } }
        assertEquals(corner.size, withoutStraightRuns(corner).size)
    }

    @Test fun noBorderHasNoRing() {
        val shape = ScreenShape(1080, 2424, Surface.ROTATION_0, listOf(138f, 138f, 138f, 138f), null)
        assertEquals(null, screenRing(Size(1080f, 2424f), 0f, 4f, shape, Density(1f)))
        assertEquals(null, screenRing(Size.Zero, 5f, 4f, shape, Density(1f)))
    }

    @Test fun onlyANodeTheSizeOfTheWindowRunsAlongTheGlass() {
        val shape = ScreenShape(1080, 2424, Surface.ROTATION_0, listOf(138f, 138f, 138f, 138f), null)
        assertTrue(shape.fillsWindow(Size(1080.4f, 2424f)))
        assertTrue(!shape.fillsWindow(Size(1080f, 2300f)))
        assertTrue(!ScreenShape.None.fillsWindow(Size.Zero))
    }

    @Test fun aSmallerNodesBorderIsEvenAllRound() {
        val inner = concentricInnerEdge(Size(400f, 300f), 5f, listOf(138f, 138f, 138f, 3f))
        assertEquals(5f, inner.left)
        assertEquals(295f, inner.bottom)
        assertEquals(CornerRadius(133f), inner.topLeftCornerRadius)
        assertEquals(CornerRadius(0f), inner.bottomLeftCornerRadius)
    }

    @Test fun aSquareScreenIsARectangle() {
        assertTrue(ScreenShape.None.createOutline(Size(10f, 10f), LayoutDirection.Ltr, Density(1f)) is Outline.Rectangle)
    }
}
