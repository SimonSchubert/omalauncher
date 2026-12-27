package dev.omalauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeHalfTest {
    @Test fun aSwipeBelongsToTheHalfItStartsOn() {
        assertEquals(HomeHalf.Left, HomeHalf.at(0f, 1080))
        assertEquals(HomeHalf.Left, HomeHalf.at(539f, 1080))
        assertEquals(HomeHalf.Right, HomeHalf.at(540f, 1080))
        assertEquals(HomeHalf.Right, HomeHalf.at(1079f, 1080))
    }
}
