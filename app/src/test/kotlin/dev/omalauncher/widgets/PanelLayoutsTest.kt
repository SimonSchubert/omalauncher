package dev.omalauncher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelLayoutsTest {
    @Test
    fun allEightBuiltInPresetsTileTheGridWithoutOverlapOrGaps() {
        assertEquals(8, PanelLayouts.all.size)
        for (layout in PanelLayouts.all) {
            val panels = PanelLayouts.panels(layout.id, columns = 6, rows = 9)
            assertTrue(layout.id, panels.isNotEmpty())
            val covered = HashSet<Pair<Int, Int>>()
            for (p in panels) {
                assertTrue(p.outline.size >= 3)
                assertTrue(p.area > 0.0)
                assertTrue(p.inner.w > 0.0 && p.inner.h > 0.0)
                for (x in p.cell.x until p.cell.right) {
                    for (y in p.cell.y until p.cell.bottom) {
                        assertTrue("${layout.id} overlap at $x,$y", covered.add(x to y))
                    }
                }
            }
            assertEquals("${layout.id} coverage", 6 * 9, covered.size)
        }
    }

    @Test
    fun onlyFullWidthPanelsBleed() {
        val panels = PanelLayouts.panels("opening", columns = 6, rows = 9)
        assertEquals(5, panels.size)
        assertNotNull(panels[0].bleed)
        assertNull(panels[1].bleed)
        assertNull(panels[2].bleed)
        assertNull(panels[3].bleed)
        assertNull(panels[4].bleed)
    }

    @Test
    fun customPanelCutEncodesAndDecodesRoundTrip() {
        val custom =
            PanelCut.Across(
                35.0,
                42.0,
                PanelCut.Leaf,
                PanelCut.Down(28.0, 32.0, PanelCut.Leaf, PanelCut.Leaf),
            )
        val encoded = PanelLayouts.encodeCut(custom)
        assertEquals(custom, PanelLayouts.decodeCut(encoded))
        val panels = PanelLayouts.panels(encoded, columns = 6, rows = 9)
        assertEquals(3, panels.size)
    }

    @Test
    fun decodeCutRejectsMalformedOrOutOfRangeTrees() {
        assertNull(PanelLayouts.decodeCut(""))
        assertNull(PanelLayouts.decodeCut("x(10,10,L,L)"))
        assertNull(PanelLayouts.decodeCut("h(0,50,L,L)"))
        assertNull(PanelLayouts.decodeCut("v(60,30,L,L)"))
        assertNull(PanelLayouts.decodeCut("h(30,30,L)"))
        assertNull(PanelLayouts.decodeCut("L trailing"))
    }

    @Test
    fun panelAtAndPanelAimSupportFixedSlotSwapAndRejectFolderSwap() {
        val panels = PanelLayouts.panels("opening", columns = 6, rows = 9)
        val topIdx = panelAt(panels, 6, 9, 0.5, 0.15)
        assertEquals(0, topIdx)
        val items = listOf("a" to panels[0].cell, "b" to panels[1].cell)
        assertNull(panelAim(panels, items, "a", 6, 9, 0.5, 0.15))
        val aimSwap = panelAim(panels, items, "b", 6, 9, 0.5, 0.15)
        assertNotNull(aimSwap)
        assertEquals(0, aimSwap!!.panel)
        assertEquals("a", aimSwap.occupant)
        assertNull(panelAim(panels, items, "c", 6, 9, 0.5, 0.15, inFolder = true))
        val aimEmpty = panelAim(panels, items, "c", 6, 9, 0.8, 0.85, inFolder = true)
        assertNotNull(aimEmpty)
        assertNull(aimEmpty!!.occupant)
    }

    @Test
    fun settleIntoPanelsKeepsExactOccupantsAndOverflowsExtraItems() {
        val panels = PanelLayouts.panels("beats", columns = 6, rows = 9)
        assertEquals(3, panels.size)
        val result =
            settleIntoPanels(
                panels,
                listOf(
                    "p0" to panels[0].cell,
                    "loose" to Cell(0, 4, 1, 1),
                    "unplaced" to null,
                    "extra" to null,
                ),
            )
        assertFalse("p0" in result.cells)
        assertEquals(panels[1].cell, result.cells["loose"])
        assertEquals(panels[2].cell, result.cells["unplaced"])
        assertEquals(listOf("extra"), result.noRoom)
    }
}
