package dev.omalauncher.ui.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsciiTorusTest {
    private val torus = AsciiTorus(44, 22, 0.5f)

    private fun drawn() = torus.chars.concatToString()

    @Test fun drawsWithTheRampOnly() {
        torus.frame(1f)
        val lit = drawn().filter { it != ' ' }
        assertTrue(lit.length > 100)
        assertTrue(lit.all { it in AsciiTorus.RAMP })
        assertTrue(torus.light.all { it in 0f..1f })
    }

    @Test fun turns() {
        torus.frame(0.5f)
        val before = drawn()
        torus.frame(1.5f)
        assertFalse(before == drawn())
    }

    @Test fun fitsWhileItGrows() {
        torus.frame(2f, 0.55f)
        val small = drawn().count { it != ' ' }
        torus.frame(2f)
        assertTrue(drawn().count { it != ' ' } > small)
    }
}
