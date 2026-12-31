package dev.omalauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TypedLineTest {
    private val line = TypedLine()

    @Test
    fun aSlideOnTheSpaceBarMovesThroughWhatWasTyped() {
        "hello".forEach { line.type(it.toString()) }
        assertEquals(listOf(-2, -2, -1, 0), listOf(3, 1, 0, 0).map(line::moveTo))
        assertEquals("" to "hello", line.before(600) to line.after(600))
        assertEquals(5, line.moveTo(5))
    }

    @Test
    fun aLetterTypedInsideAWordCounts() {
        line.type("helo")
        line.moveTo(3)
        line.type("l")
        assertEquals("hell" to "o", line.before(600) to line.after(600))
        assertEquals(1, line.moveTo(5))
    }

    @Test
    fun aMoveStaysOnTheLine() {
        line.type("ls")
        assertEquals(0, line.moveTo(Int.MAX_VALUE))
        assertEquals(-2, line.moveTo(-1))
    }

    @Test
    fun aComposedWordIsReplacedByTheOneTyped() {
        line.type("a ")
        line.compose("te")
        line.compose("teh")
        assertEquals("a teh", line.before(600))
        line.type("the")
        assertEquals("a the", line.before(600))
        assertEquals(-3, line.moveTo(2))
    }

    @Test
    fun aMoveKeepsTheComposedWord() {
        line.compose("hello")
        assertEquals(-2, line.moveTo(3))
        line.type("X")
        assertEquals("helX" to "lo", line.before(600) to line.after(600))
    }

    @Test
    fun deletingStopsAtTheStartOfTheLine() {
        line.type("ab")
        line.delete(1)
        assertEquals("a", line.before(600))
        line.delete(9)
        line.type("cd")
        assertEquals(-2, line.moveTo(0))
    }

    @Test
    fun deletesPastTheStartOfTheLineCountInPositions() {
        line.type("hello")
        line.enter()
        line.type("a")
        line.delete(3)
        line.type("ls")
        assertEquals(-1, line.moveTo(4))
    }

    @Test
    fun enterStartsANewLineAndPositionsGoOn() {
        line.type("hello")
        line.enter()
        line.type("ls")
        assertEquals("ls", line.before(600))
        assertEquals(-1, line.moveTo(6))
        assertEquals(-1, line.moveTo(0))
    }

    @Test
    fun aTypedLineBreakStartsANewLineToo() {
        line.type("pwd\nls")
        assertEquals("ls", line.before(600))
        assertEquals(-1, line.moveTo(5))
    }

    @Test
    fun onlyAsMuchTextAsAsked() {
        line.type("hello")
        line.moveTo(3)
        assertEquals("el" to "l", line.before(2) to line.after(1))
    }

    @Test
    fun anEmojiIsOneStep() {
        line.type("a\uD83D\uDE00b")
        assertEquals(-2, line.moveTo(1))
    }
}
