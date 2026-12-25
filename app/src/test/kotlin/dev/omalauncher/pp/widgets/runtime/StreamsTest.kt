package dev.omalauncher.pp.widgets.runtime

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamsTest {
    private fun lines(
        script: String,
        readerMs: Long,
    ) = runBlocking { withTimeout(10_000) { processLines { ProcessBuilder("bash", "-c", script).start() }.onEach { delay(readerMs) }.toList() } }

    @Test
    fun `a slow reader still gets the newest line of a burst and its end`() {
        assertEquals(listOf("5000", null), lines("seq 1 5000", readerMs = 2).takeLast(2))
    }

    @Test
    fun `a few lines all arrive in order`() {
        assertEquals(listOf("1", "2", "3", null), lines("seq 1 3", readerMs = 0))
    }
}
