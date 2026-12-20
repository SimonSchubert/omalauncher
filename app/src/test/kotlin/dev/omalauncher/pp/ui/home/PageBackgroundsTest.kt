package dev.omalauncher.pp.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PageBackgroundsTest {
    private val a = File("a")
    private val b = File("b")
    private val all = { _: File -> true }

    @Test fun restingShowsItsPage() = assertEquals(listOf(BackdropLayer(a, 1f, 0f)), backdropLayers(listOf(a, b), 0f, false, all))

    @Test fun fadeHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(b, 0.5f, 0f)), backdropLayers(listOf(a, b), 0.5f, false, all))

    @Test fun slideHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, -0.5f), BackdropLayer(b, 1f, 0.5f)), backdropLayers(listOf(a, b), 0.5f, true, all))

    @Test fun sameImageIsOneSurface() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(null, null), 0.3f, true, all))

    @Test fun undecodedFallsBackToCommon() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(a, null), 0f, false) { false })

    @Test fun pastTheEndsClamps() = assertEquals(listOf(BackdropLayer(b, 1f, 0f)), backdropLayers(listOf(a, b), 1.4f, true, all))

    @Test fun spreadTakesFirstOwnImage() = assertEquals(b, slotImage(listOf(3, 4)) { if (it == 4) b else null })

    @Test fun noSlotsNoLayers() = assertEquals(emptyList<BackdropLayer>(), backdropLayers(emptyList(), 0f, false, all))

    @Test fun negativePositionClamps() = assertEquals(listOf(BackdropLayer(a, 1f, 0f)), backdropLayers(listOf(a, b), -0.7f, true, all))

    @Test fun withoutCommonFadesOwnImageOut() =
        assertEquals(listOf(BackdropLayer(a, 0.75f, 0f)), withoutCommon(backdropLayers(listOf(a, null), 0.25f, false, all)))

    @Test fun withoutCommonFadesOwnImageIn() =
        assertEquals(listOf(BackdropLayer(b, 0.5f, 0f)), withoutCommon(backdropLayers(listOf(null, b), 0.5f, false, all)))

    @Test fun withoutCommonSlideKeepsOwnHalf() =
        assertEquals(listOf(BackdropLayer(a, 1f, -0.5f)), withoutCommon(backdropLayers(listOf(a, null), 0.5f, true, all)))

    @Test fun withoutCommonKeepsTwoImages() =
        assertEquals(backdropLayers(listOf(a, b), 0.5f, false, all), withoutCommon(backdropLayers(listOf(a, b), 0.5f, false, all)))
}
