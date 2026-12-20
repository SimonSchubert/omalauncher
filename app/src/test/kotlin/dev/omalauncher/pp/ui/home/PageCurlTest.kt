package dev.omalauncher.pp.ui.home

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp

class PageCurlTest {
    private val tall = 1.58f
    private val stride = MESH_COLUMNS + 1

    private fun pointAt(row: Int, column: Int) = (row * stride + column) * 3

    private fun sheet(p: Float) = CurlSheet(tall).also { it.lay(p) }

    @Test
    fun aSheetNotTurnedLiesFlatToTheRight() {
        val s = sheet(0f).also { it.build() }
        for (row in listOf(0, MESH_ROWS)) {
            val k = pointAt(row, MESH_COLUMNS)
            assertEquals(1f, s.points[k], 1e-3f)
            assertEquals(0f, s.points[k + 2], 1e-3f)
        }
        assertEquals(tall, s.points[pointAt(MESH_ROWS, 0) + 1], 1e-4f)
    }

    @Test
    fun aSheetTurnedLiesFlatToTheLeft() {
        val s = sheet(1f).also { it.build() }
        val k = pointAt(MESH_ROWS / 2, MESH_COLUMNS)
        assertEquals(-1f, s.points[k], 1e-3f)
        assertEquals(0f, s.points[k + 2], 2e-3f)
    }

    @Test
    fun halfWayItStandsOffThePage() {
        val s = sheet(.5f).also { it.build() }
        assertTrue((0 until stride * (MESH_ROWS + 1)).maxOf { s.points[it * 3 + 2] } > .2f)
    }

    private fun outline(p: Float) = CurlOutline().also { it.project(sheet(p), 0f, 1000f, 500f, 500f * tall) }

    @Test
    fun aSheetNotTurnedCoversItsPageAndHasNoFold() {
        val o = outline(0f)
        assertFalse(o.isFolded())
        for (row in 0..MESH_ROWS) assertEquals(1000f, o.foldX(row), .5f)
    }

    @Test
    fun noPartOfATurningSheetReachesPastItsFold() {
        for (p in listOf(.2f, .4f, .6f, .8f)) {
            val o = outline(p)
            for (row in 0..MESH_ROWS) for (column in 0..MESH_COLUMNS) assertTrue(o.x(row, column) <= o.foldX(row))
        }
        assertTrue(outline(.6f).isFolded())
    }

    @Test
    fun thePointTakenStaysUnderTheFinger() {
        val s = sheet(0f)
        s.grab(.8f, .9f)
        var x = .8f
        repeat(120) {
            if (x > .3f) x -= .01f
            s.move(x, .9f)
            s.tick(1f / 120)
        }
        repeat(60) { s.tick(1f / 120) }
        assertTrue(s.held)
        assertEquals(.3f, s.grabbedX(s.progress), .02f)
        assertTrue(s.progress > .1f && s.progress < .9f)
    }

    @Test
    fun letGoItGoesWhereItWasHeading() {
        assertTrue(curlGoesOver(.6f, 0f))
        assertFalse(curlGoesOver(.4f, 0f))
        assertTrue(curlGoesOver(.2f, 2.5f))
        assertFalse(curlGoesOver(.7f, -2f))
        val s = sheet(.3f)
        s.release(true, 1f)
        var frames = 0
        while (!s.tick(1f / 120) && frames < 400) frames++
        assertEquals(1f, s.progress, .01f)
        assertTrue(frames < 180)
    }

    @Test
    fun aSheetLyingLeftComesBackWithTheFinger() {
        val s = sheet(1f)
        s.grab(.1f, .5f)
        var x = .1f
        repeat(200) {
            if (x < .95f) x += .01f
            s.move(x, .5f)
            s.tick(1f / 120)
        }
        assertTrue(s.progress < .15f)
    }

    @Test
    fun curlIsOptInAndRespectsReducedMotion() {
        assertTrue(pagesCurl("curl", reduced = false))
        assertFalse(pagesCurl("flat", reduced = false))
        assertFalse(pagesCurl("", reduced = false))
        assertFalse(pagesCurl("curl", reduced = true))
    }

    @Test
    fun grabbingInFlightSheetOnRightAndSwipingLeftNeverFlipsBackwards() {
        val s = sheet(.75f)
        s.grab(.85f, .8f)
        var x = .85f
        repeat(60) {
            x -= .01f
            s.move(x, .8f)
            s.tick(1f / 120)
        }
        assertTrue(s.progress >= .75f)
        assertTrue(s.speed >= 0f)
    }

    @Test
    fun grabbingMidFlightSheetBelowHalfAndSwipingLeftDoesNotSnapBackwards() {
        val s = sheet(.45f)
        s.grab(.85f, .8f)
        var x = .85f
        repeat(20) {
            x -= .01f
            s.move(x, .8f)
            s.tick(1f / 120)
        }
        assertTrue(s.progress >= .45f)
        assertTrue(s.speed >= 0f)
    }

    @Test
    fun grabbingInFlightSheetOnLeftBookPageAndSwipingRightNeverFlipsBackwards() {
        val s = sheet(.25f)
        s.grab(-.8f, .8f)
        var x = -.8f
        repeat(60) {
            x += .01f
            s.move(x, .8f)
            s.tick(1f / 120)
        }
        assertTrue(s.progress <= .25f)
        assertTrue(s.speed <= 0f)
    }

    @Test
    fun rapidBackToBackLeftSwipesAdvanceEveryPageSingleAndBook() {
        for (per in listOf(1, 2)) {
            val m = CurlTurnMachine()
            val pageCount = 5
            val dt = 1f / 120
            var at = 0f
            val targets = mutableListOf<Int>()
            for (swipe in 0 until 3) {
                val startX = .85f
                var fx = startX
                for (f in 1..10) {
                    at = (at + .045f).coerceAtMost((pageCount - 1).toFloat())
                    fx -= .045f
                    m.step(
                        at = at,
                        pageCount = pageCount,
                        settledPage = 0,
                        moving = true,
                        held = true,
                        fingerX = fx,
                        fingerY = .8f,
                        fingerDownX = startX,
                        fingerDownY = .8f,
                        dragDxPx = (fx - startX) * 1000f,
                        aspect = tall,
                        pagesPerSide = per,
                        dt = dt,
                        heldStill = false,
                    )
                }
                val target = m.letGo(at = at, pageCount = pageCount, pagesPerSide = per, aspect = tall, heldStill = false, flingSpeed = 3.2f).target!!
                targets += target
                repeat(12) {
                    at += (target - at) * (1 - exp(-dt * 24))
                    m.step(
                        at = at,
                        pageCount = pageCount,
                        settledPage = 0,
                        moving = true,
                        held = false,
                        fingerX = 0f,
                        fingerY = 0f,
                        fingerDownX = startX,
                        fingerDownY = .8f,
                        dragDxPx = 0f,
                        aspect = tall,
                        pagesPerSide = per,
                        dt = dt,
                        heldStill = false,
                    )
                }
                assertTrue(abs(at - target) > .01f)
            }
            assertEquals(listOf(1, 2, 3), targets)
        }
    }

    @Test
    fun rapidBackToBackRightSwipesGoBackEveryPageSingleAndBook() {
        for (per in listOf(1, 2)) {
            val m = CurlTurnMachine()
            val pageCount = 5
            val dt = 1f / 120
            var at = 4f
            val targets = mutableListOf<Int>()
            for (swipe in 0 until 3) {
                val startX = if (per == 2) -.8f else .15f
                var fx = startX
                for (f in 1..10) {
                    at = (at - .045f).coerceAtLeast(0f)
                    fx += .045f
                    m.step(
                        at = at,
                        pageCount = pageCount,
                        settledPage = 4,
                        moving = true,
                        held = true,
                        fingerX = fx,
                        fingerY = .8f,
                        fingerDownX = startX,
                        fingerDownY = .8f,
                        dragDxPx = (fx - startX) * 1000f,
                        aspect = tall,
                        pagesPerSide = per,
                        dt = dt,
                        heldStill = false,
                    )
                }
                val target = m.letGo(at = at, pageCount = pageCount, pagesPerSide = per, aspect = tall, heldStill = false, flingSpeed = -3.2f).target!!
                targets += target
                repeat(12) {
                    at += (target - at) * (1 - exp(-dt * 24))
                    m.step(
                        at = at,
                        pageCount = pageCount,
                        settledPage = 4,
                        moving = true,
                        held = false,
                        fingerX = 0f,
                        fingerY = 0f,
                        fingerDownX = startX,
                        fingerDownY = .8f,
                        dragDxPx = 0f,
                        aspect = tall,
                        pagesPerSide = per,
                        dt = dt,
                        heldStill = false,
                    )
                }
            }
            assertEquals(listOf(3, 2, 1), targets)
        }
    }

    @Test
    fun quickFollowUpFlickBeforeNextDragFrameNeverReusesStaleDecided() {
        val m = CurlTurnMachine()
        m.step(at = .2f, pageCount = 4, settledPage = 0, moving = true, held = true, fingerX = .65f, fingerY = .8f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = -200f, aspect = tall, pagesPerSide = 1, dt = 1f / 60, heldStill = false)
        assertEquals(1, m.letGo(at = .3f, pageCount = 4, pagesPerSide = 1, aspect = tall, heldStill = false, flingSpeed = 3f).target)
        val second = m.letGo(at = 1.15f, pageCount = 4, pagesPerSide = 1, aspect = tall, heldStill = false, flingSpeed = 3f)
        assertEquals(null, second.target)
        assertFalse(second.turning)
        assertEquals(null, m.sheet)
    }

    @Test
    fun crossingBoundaryRightBeforeReleaseAdvancesToNextPage() {
        val m = CurlTurnMachine()
        m.step(at = .2f, pageCount = 4, settledPage = 0, moving = true, held = true, fingerX = .65f, fingerY = .8f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = -200f, aspect = tall, pagesPerSide = 2, dt = 1f / 60, heldStill = false)
        assertEquals(1, m.letGo(at = .3f, pageCount = 4, pagesPerSide = 2, aspect = tall, heldStill = false, flingSpeed = 3f).target)
        repeat(6) {
            m.step(at = .88f, pageCount = 4, settledPage = 0, moving = true, held = false, fingerX = 0f, fingerY = 0f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = 0f, aspect = tall, pagesPerSide = 2, dt = 1f / 60, heldStill = false)
        }
        m.step(at = .92f, pageCount = 4, settledPage = 0, moving = true, held = true, fingerX = .80f, fingerY = .8f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = -50f, aspect = tall, pagesPerSide = 2, dt = 1f / 60, heldStill = false)
        val out = m.letGo(at = 1.12f, pageCount = 4, pagesPerSide = 2, aspect = tall, heldStill = false, flingSpeed = 3f)
        assertEquals(1, m.leaf)
        assertEquals(2, out.target)
    }

    @Test
    fun fastInitialSwipePastHalfStillStartsOnRightSide() {
        assertFalse(curlStartsLeft(at = .55f, leaf = 0, dragDx = -220f, settledPage = 0))
        assertTrue(curlStartsLeft(at = .45f, leaf = 0, dragDx = 220f, settledPage = 1))
        assertFalse(curlStartsLeft(at = .55f, leaf = 0, dragDx = 0f, settledPage = 0))
        assertTrue(curlStartsLeft(at = .45f, leaf = 0, dragDx = 0f, settledPage = 1))
    }

    @Test
    fun intentionalCatchMidFlightCanStillPullPageBack() {
        val m = CurlTurnMachine()
        val dt = 1f / 60
        m.step(at = .25f, pageCount = 4, settledPage = 0, moving = true, held = true, fingerX = .6f, fingerY = .8f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = -250f, aspect = tall, pagesPerSide = 1, dt = dt, heldStill = false)
        assertEquals(1, m.letGo(at = .3f, pageCount = 4, pagesPerSide = 1, aspect = tall, heldStill = false, flingSpeed = 3f).target)
        repeat(8) {
            m.step(at = .75f, pageCount = 4, settledPage = 0, moving = true, held = false, fingerX = 0f, fingerY = 0f, fingerDownX = .85f, fingerDownY = .8f, dragDxPx = 0f, aspect = tall, pagesPerSide = 1, dt = dt, heldStill = false)
        }
        var fx = .2f
        var at = .75f
        repeat(12) {
            fx += .055f
            at -= .045f
            m.step(at = at, pageCount = 4, settledPage = 0, moving = true, held = true, fingerX = fx, fingerY = .8f, fingerDownX = .2f, fingerDownY = .8f, dragDxPx = (fx - .2f) * 1000f, aspect = tall, pagesPerSide = 1, dt = dt, heldStill = false)
        }
        assertEquals(0, m.letGo(at = at, pageCount = 4, pagesPerSide = 1, aspect = tall, heldStill = false, flingSpeed = -2.5f).target)
    }

    @Test
    fun aDragTakingOverTheLastScrollLeavesTheCurlRunning() =
        runBlocking {
            val scrolling = MutatorMutex()
            var wentOn = false
            val curl =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    untilInterrupted { scrolling.mutate { awaitCancellation() } }
                    wentOn = true
                }
            scrolling.mutate(MutatePriority.UserInput) {}
            curl.join()
            assertTrue(wentOn)
        }

    @Test
    fun aCurlNoLongerShownStopsDuringItsLastScroll() =
        runBlocking {
            var wentOn = false
            val curl =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    untilInterrupted { awaitCancellation() }
                    wentOn = true
                }
            curl.cancel()
            curl.join()
            assertFalse(wentOn)
        }
}
