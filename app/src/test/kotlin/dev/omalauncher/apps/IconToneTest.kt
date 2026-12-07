package dev.omalauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IconToneTest {
    private fun icon(vararg parts: Pair<Int, Int>) = parts.flatMap { (argb, n) -> List(n) { argb } }.toIntArray()

    @Test fun aWhiteTileWithARedLogoIsRed() {
        val t = iconTone(icon(0xffffffff.toInt() to 800, 0xffe02020.toInt() to 224))!!
        assertEquals(0.0, t.hue!!, 1.0)
        assertEquals(0xffe02020.toInt(), t.argb)
    }

    @Test fun theBiggerHueWins() {
        val t = iconTone(icon(0xff2050e0.toInt() to 600, 0xffe0c020.toInt() to 200))!!
        assertEquals(226.0, t.hue!!, 2.0)
    }

    @Test fun aSpeckOfColourIsStillGrey() {
        val t = iconTone(icon(0xff202020.toInt() to 980, 0xff20e020.toInt() to 44))!!
        assertNull(t.hue)
        assertEquals(0.17, t.light, 0.03)
    }

    @Test fun seeThroughPixelsDontCount() {
        assertNull(iconTone(icon(0x00ff0000 to 1024)))
        assertNotNull(iconTone(icon(0x00ffffff to 1000, 0xff00a0ff.toInt() to 24))!!.hue)
    }

    @Test fun huesAcrossRedAverageRound() {
        val t = iconTone(icon(0xffff0010.toInt() to 500, 0xffff1000.toInt() to 500))!!
        val h = t.hue!!
        assert(h < 5 || h > 355) { "hue $h" }
    }
}
