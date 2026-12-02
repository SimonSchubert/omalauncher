package dev.omalauncher.ui.home

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderGeometryTest {
    private fun geometry(titled: Boolean) = FolderGeometry(1000, 2000, 200f, 200f, 0, 4, Density(1f), titled)

    @Test fun anUntitledFolderHasNoHeaderBand() {
        val titled = geometry(true)
        val untitled = geometry(false)
        assertEquals(40, titled.panel.height - untitled.panel.height)
        assertEquals(untitled.panel.top + 16, untitled.app(0).top)
        assertEquals(untitled.panel.top + 16, untitled.header.bottom)
    }
}
