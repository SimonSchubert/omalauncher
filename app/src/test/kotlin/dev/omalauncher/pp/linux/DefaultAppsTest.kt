package dev.omalauncher.pp.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DefaultAppsTest {
    private fun entry(omaterminal: Boolean) = defaultApps(File("applications"), omaterminal).firstOrNull { it.file.name == "omaterminal.desktop" }

    @Test
    fun omaterminalIsListedBesideTerminal() {
        val lines = String(entry(omaterminal = true)!!.content()).lines()
        assertTrue("Exec=$OMATERMINAL_COMMAND" in lines)
        assertTrue("Terminal=false" in lines)
        assertTrue(File("src/main/assets/icons/omaterminal.png").isFile)
        assertTrue(defaultApps(File("applications"), omaterminal = true).any { it.file.name == "foot.desktop" })
    }

    @Test
    fun aBuildWithoutTheTerminalLibraryHasNoOmaterminalEntry() {
        assertEquals(null, entry(omaterminal = false))
    }
}
