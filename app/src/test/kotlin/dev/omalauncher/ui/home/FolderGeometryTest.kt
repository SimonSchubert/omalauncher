package dev.omalauncher.ui.home

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderGeometryTest {
    private val clear = GridPad(left = 24, top = 120, right = 24, bottom = 480)

    private fun folder(count: Int) = FolderGeometry(1080, 2520, clear, 172f, 190f, 24, count, Density(2.625f))

    private fun assertClear(r: IntRect) = assertTrue("$r", r.left >= 0 && r.right <= 1080 && r.top >= clear.top && r.bottom <= 2520 - clear.bottom)

    @Test
    fun `a small folder opens in the middle of the screen at full size`() {
        val g = folder(9)
        assertEquals(3, g.cols)
        assertEquals((2520 - g.panel.height) / 2, g.panel.top)
        assertEquals(148, g.app(0).width)
    }

    @Test
    fun `every app stays above the bottom bar and inside the panel`() {
        for (count in 1..120) {
            val g = folder(count)
            assertClear(g.panel)
            for (i in 0 until count) {
                val r = g.app(i)
                assertTrue("$count apps, $i: $r", r.width > 0 && r.height > 0 && r.top >= g.header.bottom && r.bottom <= g.panel.bottom && r.left >= g.panel.left && r.right <= g.panel.right)
            }
        }
    }

    @Test
    fun `forty apps get more columns before they get smaller`() {
        val g = folder(40)
        assertTrue(g.cols > 4)
        assertTrue("${g.app(0)}", g.app(0).width > 120)
    }

    @Test
    fun `an app's actions stay clear of the bottom bar`() {
        val size = IntSize(400, 140)
        for (count in 1..60) {
            val at = folder(count).actionsAt(count - 1, size, 21)
            assertTrue("$count: $at", at.y >= 0 && at.y + size.height <= 2520 - clear.bottom)
        }
    }

    @Test
    fun `a screen too low for its bars still opens a folder`() {
        FolderGeometry(600, 500, clear, 100f, 100f, 24, 12, Density(2f)).panel
    }
}
