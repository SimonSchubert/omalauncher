package dev.omalauncher.pp.ui.home

import dev.omalauncher.pp.ui.home.PageBackground.Animated
import dev.omalauncher.pp.ui.home.PageBackground.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PageBackgroundsTest {
    private val a = Image(File("a"))
    private val b = Image(File("b"))
    private val w = Animated("wallpaper-w.owl")
    private val all = { _: PageBackground -> true }

    @Test fun restingShowsItsPage() = assertEquals(listOf(BackdropLayer(a, 1f, 0f)), backdropLayers(listOf(a, b), 0f, false, all))

    @Test fun fadeHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(b, 0.5f, 0f)), backdropLayers(listOf(a, b), 0.5f, false, all))

    @Test fun slideHalfway() = assertEquals(listOf(BackdropLayer(a, 1f, -0.5f), BackdropLayer(b, 1f, 0.5f)), backdropLayers(listOf(a, b), 0.5f, true, all))

    @Test fun sameImageIsOneSurface() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(null, null), 0.3f, true, all))

    @Test fun undecodedFallsBackToCommon() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(a, null), 0f, false) { false })

    @Test fun pastTheEndsClamps() = assertEquals(listOf(BackdropLayer(b, 1f, 0f)), backdropLayers(listOf(a, b), 1.4f, true, all))

    @Test fun spreadTakesFirstOwnImage() = assertEquals(b, slotBackground(listOf(3, 4)) { if (it == 4) b else null })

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

    @Test fun frostBlursItsPagesImage() = assertEquals(b.file, pageBackdropFile(listOf(a, b), 1, common, true))

    @Test fun frostBlursCommonOnCommonPage() = assertEquals(common, pageBackdropFile(listOf(a, null), 1, common, true))

    @Test fun frostBlursCommonWhenPageImagesHidden() = assertEquals(common, pageBackdropFile(listOf(a, b), 0, common, false))

    @Test fun barsFrostLeavingPageBeforeHalfway() = assertEquals(a.file, nearestBackdropFile(listOf(a, b), 0.4f, common, true))

    @Test fun barsFrostNextPageFromHalfway() = assertEquals(b.file, nearestBackdropFile(listOf(a, b), 0.6f, common, true))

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

    @Test fun fadeImageToAnimated() = assertEquals(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(w, 0.5f, 0f)), backdropLayers(listOf(a, w), 0.5f, false) { true })

    @Test fun sameAnimatedIsOneSurface() = assertEquals(listOf(BackdropLayer(w, 1f, 0f)), backdropLayers(listOf(w, w), 0.4f, true) { true })

    @Test fun animatedNotReadyIsCommon() = assertEquals(listOf(BackdropLayer(null, 1f, 0f)), backdropLayers(listOf(w), 0f, false) { false })

    @Test fun frostOnAnimatedSlotHasNoFile() = assertNull(pageBackdropFile(listOf(w), 0, File("common"), true))

    @Test fun frostOnCommonSlotTakesCommon() = assertEquals(File("common"), pageBackdropFile(listOf(null), 0, File("common"), true))

    @Test fun withoutCommonFadesAnimatedIn() =
        assertEquals(listOf(BackdropLayer(w, 0.5f, 0f)), withoutCommon(backdropLayers(listOf(null, w), 0.5f, false) { true }))

    @Test fun missingImageIsCommon() = assertNull(resolvePageBackground("gone.jpg", emptySet(), { null }, null, false))

    @Test fun resolvesAnimated() = assertEquals(w, resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, null, false))

    @Test fun resolvesImage() = assertEquals(a, resolvePageBackground("a", emptySet(), { File(it) }, null, false))

    @Test fun unknownOwlIsCommon() = assertNull(resolvePageBackground("gone.owl", setOf("wallpaper-w.owl"), { File(it) }, null, false))

    @Test fun animatedLikeLiveCommonIsCommon() {
        assertNull(resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, "wallpaper-w.owl", true))
        assertEquals(w, resolvePageBackground("wallpaper-w.owl", setOf("wallpaper-w.owl"), { null }, "wallpaper-w.owl", false))
    }

    @Test fun coveredOnlyWhenEveryLayerHasItsOwn() {
        assertTrue(commonCovered(listOf(BackdropLayer(a, 1f, 0f), BackdropLayer(w, 0.3f, 0f))))
        assertFalse(commonCovered(listOf(BackdropLayer(a, 1f, -0.5f), BackdropLayer(null, 1f, 0.5f))))
        assertFalse(commonCovered(emptyList()))
    }
}
