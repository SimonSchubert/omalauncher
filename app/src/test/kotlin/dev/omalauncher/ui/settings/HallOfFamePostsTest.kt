package dev.omalauncher.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HallOfFamePostsTest {
    private val now = 1_800_000_000_000L

    @Test fun downloadsWhenThereIsNoList() {
        assertTrue(HallOfFamePosts.isStale(0, now))
    }

    @Test fun keepsARecentList() {
        assertFalse(HallOfFamePosts.isStale(now - 5 * 60_000L, now))
    }

    @Test fun downloadsAnHourLater() {
        assertTrue(HallOfFamePosts.isStale(now - HallOfFamePosts.CHECK_EVERY, now))
    }

    @Test fun downloadsWhenTheClockWentBack() {
        assertTrue(HallOfFamePosts.isStale(now + 60_000L, now))
    }

    @Test fun downloadsFromTheBundledListsPathOnMain() {
        assertTrue(HallOfFamePosts.LIST_URL.endsWith("/main/app/src/main/assets/${HallOfFame.LIST_ASSET}"))
        assertTrue(java.io.File("src/main/assets/${HallOfFame.LIST_ASSET}").isFile)
    }
}
