package dev.omalauncher.ui.terminal

import dev.omalauncher.theme.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsciiArtTest {
    private val arts = AsciiArt.ALL.map { it.make(44, 22, 0.5f) }

    private fun AsciiArt.drawn() = chars.concatToString()

    private fun AsciiArt.name() = this::class.simpleName

    @Test fun everyArtDrawsWithLightInRange() {
        for (art in arts) {
            art.frame(1f)
            val lit = art.drawn().count { it != ' ' }
            assertTrue("${art.name()} drew $lit cells", lit > 60)
            assertTrue(art.name(), art.light.all { it in 0f..1f })
        }
    }

    @Test fun styleOffersEveryArtByItsName() {
        assertEquals(AsciiArt.ALL.map { it.name }, Style.TERMINAL_SPLASH.options)
    }

    @Test fun everyArtMoves() {
        for (art in arts) {
            art.frame(0.5f)
            val before = art.drawn()
            art.frame(1.5f)
            assertFalse(art.name(), before == art.drawn())
        }
    }

    @Test fun torusDrawsWithTheRampOnly() {
        val torus = AsciiTorus(44, 22, 0.5f)
        torus.frame(1f)
        assertTrue(torus.drawn().filter { it != ' ' }.all { it in AsciiArt.RAMP })
    }

    @Test fun torusFitsWhileItGrows() {
        val torus = AsciiTorus(44, 22, 0.5f)
        torus.frame(2f, 0.55f)
        val small = torus.drawn().count { it != ' ' }
        torus.frame(2f)
        assertTrue(torus.drawn().count { it != ' ' } > small)
    }
}
