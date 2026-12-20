package dev.omalauncher.pp.apps

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryingTest {
    @Test fun aListThatFailsTwiceIsReadTheThirdTime() =
        runBlocking {
            var tries = 0
            val failures = mutableListOf<String?>()
            val got = retrying(listOf(1L, 1L, 1L), { failures += it.message }) { if (++tries < 3) error("busy $tries") else "apps" }
            assertEquals("apps", got)
            assertEquals(listOf<String?>("busy 1", "busy 2"), failures)
        }

    @Test fun itGivesUpAfterTheLastWait() =
        runBlocking {
            var tries = 0
            assertNull(retrying<String>(listOf(1L, 1L), {}) { error("busy ${++tries}") })
            assertEquals(3, tries)
        }

    @Test fun aNewerReloadStopsIt() =
        runBlocking {
            var tries = 0
            val stopped = runCatching { retrying<String>(listOf(1L, 1L), {}) { tries++; throw CancellationException("reload") } }
            assertTrue(stopped.exceptionOrNull() is CancellationException)
            assertEquals(1, tries)
        }
}
