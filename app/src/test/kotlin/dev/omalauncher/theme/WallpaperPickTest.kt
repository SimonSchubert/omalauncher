package dev.omalauncher.theme

import dev.omalauncher.theme.WallpaperPlace.Home
import dev.omalauncher.theme.WallpaperPlace.Lock
import dev.omalauncher.widgets.lang.OwlKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperPickTest {
    private val eye = WallpaperPick.Animated("eye.owl")
    private val image = WallpaperPick.Image()

    @Test fun systemWallpaperIsShownThrough() {
        val style = Style().with(Style.BACKGROUND, SYSTEM_BACKGROUND)
        assertEquals(WallpaperPick.System, style.wallpaperOn(Home))
        assertEquals(WallpaperPick.System, style.wallpaperOn(Lock))
        val image = style.withWallpaper(Home, WallpaperPick.Image())
        assertEquals(WallpaperPick.Image(), image.wallpaperOn(Home))
        assertEquals(null, image[Style.BACKGROUND])
    }

    @Test fun systemLockCanDifferFromHome() {
        val style = Style().with(Style.BACKGROUND, "2-dusk.jpg").withWallpaper(Lock, WallpaperPick.System)
        assertEquals(WallpaperPick.Image(), style.wallpaperOn(Home))
        assertEquals(WallpaperPick.System, style.wallpaperOn(Lock))
    }

    @Test fun changingThemeKeepsSystemBackground() {
        val style = Style().with(Style.BACKGROUND, SYSTEM_BACKGROUND).withTheme("nord")
        assertEquals(SYSTEM_BACKGROUND, style[Style.BACKGROUND])
        assertEquals(WallpaperPick.System, style.wallpaperOn(Home))
    }

    @Test fun withoutAChoiceBothShowTheBackground() {
        val style = Style().with(Style.BACKGROUND, "2-dusk.jpg")
        assertEquals(image, style.wallpaperOn(Home))
        assertEquals(image, style.wallpaperOn(Lock))
    }

    @Test fun theLockScreenFollowsHomeUntilItHasItsOwn() {
        val style = Style().withWallpaper(Home, eye)
        assertTrue(style.lockFollowsHome)
        assertEquals(eye, style.wallpaperOn(Lock))
        val own = style.withWallpaper(Lock, image)
        assertFalse(own.lockFollowsHome)
        assertEquals(eye, own.wallpaperOn(Home))
        assertEquals(image, own.wallpaperOn(Lock))
    }

    @Test fun anImageOnHomeAndAnAnimationOnTheLockScreen() {
        val style = Style().withWallpaper(Lock, eye).withWallpaper(Home, WallpaperPick.Image("2-dusk.jpg"))
        assertEquals("2-dusk.jpg", style[Style.BACKGROUND])
        assertEquals(image, style.wallpaperOn(Home))
        assertEquals(eye, style.wallpaperOn(Lock))
    }

    @Test fun backToAnImageHomeKeepsTheOneItHad() {
        val style = Style().with(Style.BACKGROUND, "2-dusk.jpg").withWallpaper(Home, eye).withWallpaper(Home, image)
        assertEquals(image, style.wallpaperOn(Home))
        assertEquals("2-dusk.jpg", style[Style.BACKGROUND])
    }

    @Test fun theLockScreenCanHaveAnImageOfItsOwn() {
        val style = Style().with(Style.BACKGROUND, "2-dusk.jpg").withWallpaper(Lock, WallpaperPick.Image("1-ash.png"))
        assertEquals(WallpaperPick.Image("1-ash.png"), style.wallpaperOn(Lock))
        assertEquals("2-dusk.jpg", style[Style.BACKGROUND])
    }

    @Test fun aRemovedWallpaperLeavesTheOtherScreenAlone() {
        val koi = WallpaperPick.Animated("koi.owl")
        val both = Style().withWallpaper(Home, koi).withWallpaper(Lock, eye)
        assertEquals(koi, both.withoutWallpaper("eye.owl").wallpaperOn(Home))
        assertTrue(both.withoutWallpaper("eye.owl").lockFollowsHome)
        assertEquals(image, both.withoutWallpaper("koi.owl").wallpaperOn(Home))
        assertEquals(eye, both.withoutWallpaper("koi.owl").wallpaperOn(Lock))
        assertEquals(both, both.withoutWallpaper("fern.owl"))
    }

    @Test fun owlCheckIsToldWhereItIsPickedAndNotOnShow() {
        assertEquals("nowhere nowhere", wallpaperState(Style(), "eye.owl", setOf(Home)))
        val home = Style().withWallpaper(Home, eye)
        assertEquals("home home", wallpaperState(home, "eye.owl", emptySet()))
        assertEquals("home nowhere", wallpaperState(home, "eye.owl", setOf(Home)))
        assertEquals("both nowhere", wallpaperState(home, "eye.owl", setOf(Home, Lock)))
        assertEquals("lock lock", wallpaperState(Style().withWallpaper(Lock, eye), "eye.owl", setOf(Home)))
    }

    private fun problems(style: Style) =
        wallpaperProblems(
            style,
            "aetheria",
            mapOf("eye.owl" to WallpaperFile(OwlKind.Wallpaper, true), "broken.owl" to WallpaperFile(OwlKind.Wallpaper, false), "koi.owl" to WallpaperFile(OwlKind.Widget, true)),
        ) { it == "1-ash.png" }

    @Test fun namesThatCanBeShownAreNoProblem() {
        assertEquals(emptyList<String>(), problems(Style()))
        assertEquals(emptyList<String>(), problems(Style().with(Style.WALLPAPER, "eye.owl").with(Style.LOCK_WALLPAPER, "background")))
        assertEquals(emptyList<String>(), problems(Style().with(Style.LOCK_WALLPAPER, "1-ash.png")))
    }

    @Test fun aNameThatCantBeShownSaysWhy() {
        fun home(name: String) = problems(Style().with(Style.WALLPAPER, name)).single()

        fun lock(name: String) = problems(Style().with(Style.LOCK_WALLPAPER, name)).single()
        assertTrue(home("gone.owl"), home("gone.owl").startsWith("wallpaper: there's no gone.owl in ~/.config/omalauncher/widgets"))
        assertTrue(home("broken.owl"), "owl-check broken.owl" in home("broken.owl"))
        assertTrue(home("koi.owl"), "isn't a wallpaper" in home("koi.owl"))
        assertTrue(home("1-ash.png"), "for an image, set background" in home("1-ash.png"))
        assertTrue(lock("gone.owl"), lock("gone.owl").startsWith("lock-wallpaper: there's no gone.owl"))
        assertTrue(lock("2-dusk.jpg"), "nor one of aetheria's backgrounds" in lock("2-dusk.jpg"))
    }

    @Test fun aNewThemeLeavesAnimationsAndDropsTheOldOnesImages() {
        val animated = Style().with(Style.BACKGROUND, "1-ash.png").withWallpaper(Lock, eye).withTheme("nord")
        assertEquals(null, animated[Style.BACKGROUND])
        assertEquals(eye, animated.wallpaperOn(Lock))
        assertEquals(image, Style().withWallpaper(Lock, WallpaperPick.Image("1-ash.png")).withTheme("nord").wallpaperOn(Lock))
        assertTrue(Style().withTheme("nord").lockFollowsHome)
    }

    private val both = setOf(Home, Lock)

    private fun onLock(
        lockId: Int,
        drawnOn: Set<WallpaperPlace>,
        home: Boolean = true,
        lockIsOwn: Boolean = false,
    ) = WallpaperPlace.onLock(home, lockIsOwn, lockId, drawnOn)

    @Test fun withoutALockScreenWallpaperAndroidShowsHomesThere() {
        assertTrue(onLock(lockId = -1, drawnOn = both))
        assertFalse(onLock(lockId = -1, drawnOn = emptySet(), home = false))
    }

    @Test fun aLockScreenWallpaperOfItsOwnCountsOnlyWhenItIsOurs() {
        assertTrue(onLock(lockId = 5, drawnOn = setOf(Lock), home = false, lockIsOwn = true))
        assertFalse(onLock(lockId = 5, drawnOn = setOf(Home)))
    }

    @Test fun samsungSaysZeroWhetherOrNotTheLockScreenSharesHomes() {
        assertTrue(onLock(lockId = 0, drawnOn = both))
        assertFalse(onLock(lockId = 0, drawnOn = setOf(Home)))
        assertTrue(onLock(lockId = 0, drawnOn = emptySet()))
        assertFalse(onLock(lockId = 0, drawnOn = emptySet(), home = false))
    }
}
