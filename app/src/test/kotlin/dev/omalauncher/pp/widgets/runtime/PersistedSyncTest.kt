package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.Str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy

/** ComputerLink syncs persisted values by the newest save winning. */
class PersistedSyncTest {
    @get:Rule val dir = TemporaryFolder()

    private val program = Compiler.compile("widget \"notes\" {\n meta { owl: 18 }\n state note = \"\" persist\n Text { text: note } }")

    private val services =
        Proxy.newProxyInstance(Services::class.java.classLoader, arrayOf(Services::class.java)) { _, _, _ -> null } as Services

    private val saved get() = File(dir.root, "notes.owl.json")

    private fun instance() = WidgetInstance(program, services, { }, saved, File(dir.root, "notes.owl.secret"))

    private fun WidgetInstance.note() = read(program.globals.indexOfFirst { it.name == "note" })

    @Test fun startingValuesArentSaved() {
        instance().stop().invoke()
        assertFalse(saved.exists())
    }

    @Test fun changedValuesAre() {
        val a = instance()
        a.setState("note", Str("milk"))
        a.stop().invoke()
        assertTrue(saved.readText().contains("milk"))
    }

    @Test fun aRunningWidgetTakesInValuesWrittenElsewhere() {
        val a = instance()
        a.setState("note", Str("milk"))
        a.stop().invoke()
        val running = instance()
        saved.writeText("{\"v\":1,\"savedAt\":2000000000,\"values\":{\"note\":\"eggs\"}}")
        running.reloadPersisted()
        assertEquals(Str("eggs"), running.note())
        running.stop().invoke()
        assertTrue(saved.readText().contains("2000000000"))
    }
}
