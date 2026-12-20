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

    private val common = File("common")

    @Test fun frostBlursItsPagesImage() = assertEquals(b, pageBackdropFile(listOf(a, b), 1, common, true))

    @Test fun frostBlursCommonOnCommonPage() = assertEquals(common, pageBackdropFile(listOf(a, null), 1, common, true))

    @Test fun frostBlursCommonWhenPageImagesHidden() = assertEquals(common, pageBackdropFile(listOf(a, b), 0, common, false))

    @Test fun barsFrostLeavingPageBeforeHalfway() = assertEquals(a, nearestBackdropFile(listOf(a, b), 0.4f, common, true))

    @Test fun barsFrostNextPageFromHalfway() = assertEquals(b, nearestBackdropFile(listOf(a, b), 0.6f, common, true))

    @Test fun barsFrostCommonOverCommonPage() = assertEquals(common, nearestBackdropFile(listOf(a, null), 0.8f, common, true))

    @Test fun barsFrostCommonWhenPageImagesHidden() = assertEquals(common, nearestBackdropFile(listOf(a, b), 0f, common, false))

    @Test fun frostShiftFollowsSlidingPage() = assertEquals(0.75f, pageBackdropShift(listOf(a, b), 1, 0.25f, true, true, true))

    @Test fun frostShiftLeavingPage() = assertEquals(-0.25f, pageBackdropShift(listOf(a, b), 0, 0.25f, true, true, true))

    @Test fun frostShiftNoneWhenFading() = assertEquals(0f, pageBackdropShift(listOf(a, b), 1, 0.25f, false, true, true))

    @Test fun frostShiftNoneBetweenSameImages() = assertEquals(0f, pageBackdropShift(listOf(null, null), 1, 0.25f, true, true, true))

    @Test fun frostShiftNoneWithoutSlots() = assertEquals(0f, pageBackdropShift(emptyList(), 0, 0f, true, true, true))

    @Test fun frostShiftCommonStaysUnderLiveWallpaper() = assertEquals(0f, pageBackdropShift(listOf(a, null), 1, 0.5f, true, false, true))

    @Test fun frostShiftCommonSlidesWhenDrawn() = assertEquals(0.5f, pageBackdropShift(listOf(a, null), 1, 0.5f, true, true, true))

    @Test fun frostShiftNoneWhenPageImagesHidden() = assertEquals(0f, pageBackdropShift(listOf(a, b), 1, 0.25f, true, true, false))
}
