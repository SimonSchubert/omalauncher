package dev.omalauncher.ui.home

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardClosedTest {
    private fun closedAt(vararg states: Pair<Long, KeyboardState>): List<Long> =
        runBlocking {
            var now = 0L
            val closed = ArrayList<Long>()
            flow {
                for ((at, state) in states) {
                    now = at
                    emit(state)
                }
            }.collectClosedByUser(now = { now }) { closed += now }
            closed
        }

    private fun shown(keyboard: Int) = KeyboardState(shown = true, keyboard)

    private fun hidden(keyboard: Int) = KeyboardState(shown = false, keyboard)

    @Test fun backClosesIt() = assertEquals(listOf(50L), closedAt(0L to shown(NONE), 50L to hidden(NONE)))

    @Test fun connectingAKeyboardDoesNot() =
        assertEquals(
            emptyList<Long>(),
            closedAt(0L to shown(NONE), 5_000L to hidden(QWERTY), 5_130L to shown(QWERTY), 5_190L to hidden(QWERTY)),
        )

    @Test fun takingItAwayDoesNot() =
        assertEquals(emptyList<Long>(), closedAt(0L to shown(QWERTY), 5_000L to hidden(NONE), 5_400L to shown(NONE)))

    @Test fun backClosesItWithAKeyboardConnected() =
        assertEquals(listOf(9_000L), closedAt(0L to shown(NONE), 5_000L to shown(QWERTY), 9_000L to hidden(QWERTY)))

    private companion object {
        const val NONE = 1
        const val QWERTY = 2
    }
}
