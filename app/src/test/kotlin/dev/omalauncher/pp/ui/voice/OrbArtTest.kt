package dev.omalauncher.pp.ui.voice

import org.junit.Assert.assertTrue
import org.junit.Test

class OrbArtTest {
    @Test fun aLoudHollowRingDraws() {
        val art =
            OrbArt(21).apply {
                fill = 1f
                hollow = 1f
                loud = 1f
                listening = true
                scale = 1f
            }
        for (step in 0 until 64) {
            art.drift = step * 0.1f
            art.frame(0f)
            assertTrue(art.light.all { it in 0f..1f })
        }
    }
}
