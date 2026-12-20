package dev.omalauncher.pp.ui.terminal

import dev.omalauncher.pp.theme.Style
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
            art.frame(3f)
            val lit = art.drawn().count { it != ' ' }
            assertTrue("${art.name()} drew $lit cells", lit > 60)
            assertTrue(art.name(), art.light.all { it in 0f..1f })
        }
    }

    @Test fun everyArtIsWholeFromItsFirstFrame() {
        for (kind in AsciiArt.ALL) {
            val art = if (kind.fillsScreen) kind.make(88, 60, 0.5f) else kind.make(44, 22, 0.5f)
            art.frame(0f)
            val first = art.drawn().count { it != ' ' }
            art.frame(5f)
            val later = art.drawn().count { it != ' ' }
            assertTrue("${kind.name}: $first cells at first, $later later", first * 3 > later)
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

    @Test fun everyArtDrawsAtAnySizeAndTime() {
        for (kind in AsciiArt.ALL) {
            for ((cols, rows) in listOf(0 to 0, 1 to 1, 3 to 200, 240 to 120)) {
                val art = kind.make(cols, rows, 0.5f)
                for (t in listOf(0f, 0.01f, 1.2f, 37f, 600f, 1e5f)) {
                    art.frame(t)
                    assertTrue("${kind.name} $cols×$rows at $t", art.light.all { it in 0f..1f })
                }
            }
        }
    }

    @Test fun torusDrawsWithTheRampOnly() {
        val torus = AsciiTorus(44, 22, 0.5f)
        torus.frame(1f)
        assertTrue(torus.drawn().filter { it != ' ' }.all { it in AsciiArt.RAMP })
    }
}
