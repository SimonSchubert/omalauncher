package dev.omalauncher.ui.home

import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.lang.OwlKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppActionsTest {
    private val spec = WidgetSpec(File("/data/widgets/notes.owl"), "notes", 0, 0, null, kind = OwlKind.App)
    private val hit = AppHit.Owl(spec)

    private fun handlers(
        edited: MutableList<String>,
    ) = AppHandlers(
        launch = {},
        pin = {},
        info = {},
        uninstall = {},
        remove = {},
        shortcuts = { error("no shortcuts") },
        edit = { edited += it.name },
        share = {},
        removeOwl = {},
    )

    @Test fun widgetEditRemainsAvailable() {
        val edited = mutableListOf<String>()
        assertEquals(listOf("pin", "edit", "share", "remove"), hit.actionWords())
        hit.act("edit", handlers(edited))
        assertEquals(listOf("notes"), edited)
    }
}
