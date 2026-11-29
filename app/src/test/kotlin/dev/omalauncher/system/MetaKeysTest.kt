package dev.omalauncher.system

import org.junit.Assert.assertEquals
import org.junit.Test

class MetaKeysTest {
    @Test fun acquiresOnceAndReleasesWhenLastWindowStops() {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val tracker = MetaKeyTracker<String> { c, enabled -> calls += c to enabled }

        tracker.acquire("TerminalWindow")
        tracker.acquire("TerminalWindow")
        assertEquals(listOf("TerminalWindow" to true), calls)

        tracker.release("TerminalWindow")
        assertEquals(listOf("TerminalWindow" to true), calls)

        tracker.release("TerminalWindow")
        assertEquals(listOf("TerminalWindow" to true, "TerminalWindow" to false), calls)
    }

    @Test fun tracksComponentsIndependentlyAndIgnoresStrayReleases() {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val tracker = MetaKeyTracker<String> { c, enabled -> calls += c to enabled }

        tracker.release("MainActivity")
        assertEquals(emptyList<Pair<String, Boolean>>(), calls)

        tracker.acquire("MainActivity")
        tracker.acquire("TerminalWindow")
        tracker.release("MainActivity")
        assertEquals(
            listOf(
                "MainActivity" to true,
                "TerminalWindow" to true,
                "MainActivity" to false,
            ),
            calls,
        )

        tracker.release("MainActivity")
        tracker.release("TerminalWindow")
        assertEquals(
            listOf(
                "MainActivity" to true,
                "TerminalWindow" to true,
                "MainActivity" to false,
                "TerminalWindow" to false,
            ),
            calls,
        )
    }
}
