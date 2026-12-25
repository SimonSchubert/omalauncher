package dev.omalauncher.pp.widgets

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ParallelCompilesTest {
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
