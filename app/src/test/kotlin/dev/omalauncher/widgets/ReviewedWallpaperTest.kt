package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.sha256Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReviewedWallpaperTest {
    private val wallpaper = "wallpaper \"dots\" { meta { owl: 32 } Canvas { } }".toByteArray()

    @Test fun theReviewedFilePlays() = assertEquals("dots", reviewedWallpaper(wallpaper, sha256Hex(wallpaper))?.name)

    @Test fun aFileThatIsntTheReviewedOneDoesntPlay() {
        assertNull(reviewedWallpaper(wallpaper, sha256Hex("other".toByteArray())))
        assertNull(reviewedWallpaper(wallpaper, null))
    }

    @Test fun onlyAWallpaperPlays() {
        val widget = "widget \"dots\" { meta { owl: 32 } Text { text: \"hi\" } }".toByteArray()
        assertNull(reviewedWallpaper(widget, sha256Hex(widget)))
        val broken = "wallpaper {".toByteArray()
        assertNull(reviewedWallpaper(broken, sha256Hex(broken)))
    }
}
