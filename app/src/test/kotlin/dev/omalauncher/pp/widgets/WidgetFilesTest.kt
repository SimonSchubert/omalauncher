package dev.omalauncher.pp.widgets

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WidgetFilesTest {
    @get:Rule val root = TemporaryFolder()

    private val dir by lazy { File(root.root, "files/widgets") }

    @Test fun addingAWidgetCreatesTheMissingFolder() {
        writeWidget(dir, "terminal-1.owl", "widget".toByteArray())
        assertEquals("widget", File(dir, "terminal-1.owl").readText())
    }

    @Test fun addingAWidgetKeepsTheOthers() {
        dir.mkdirs()
        File(dir, "clock.owl").writeText("clock")
        writeWidget(dir, "terminal-1.owl", "widget".toByteArray())
        assertEquals(setOf("clock.owl", "terminal-1.owl"), dir.list().orEmpty().toSet())
    }
}
