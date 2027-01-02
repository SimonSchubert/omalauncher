package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.OwlKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class ParallelCompilesTest {
    @Test
    fun `home doesn't wait for the drawer, the panels or the terminal's keys`() {
        val stock = File("src/main/assets/widgets").listFiles { f -> f.extension == "owl" }.orEmpty()
        val later = stock.filter { OwlKind.of(it.readText()).loadsAfterHome }.map { it.name }.sorted()
        assertEquals(listOf("controls.owl", "drawer.owl", "keybar.owl"), later)
    }

    @Test
    fun `a home full of widgets holds only a few compiles in memory at once`() {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val files = List(22) { "widget$it.owl" }
        val compiled =
            runBlocking {
                files.mapCompiling { name ->
                    most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    Thread.sleep(20)
                    running.decrementAndGet()
                    name
                }
            }
        assertEquals(files, compiled)
        assertEquals(PARALLEL_COMPILES, most.get())
    }
}
