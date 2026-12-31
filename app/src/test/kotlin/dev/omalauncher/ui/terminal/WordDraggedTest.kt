package dev.omalauncher.ui.terminal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordDraggedTest {
    private val word = intArrayOf(4, 2, 10, 2)

    @Test
    fun `a finger still on the word keeps all of it`() {
        for (col in 4..10) assertArrayEquals(word, wordDragged(word, col, 2))
    }

    @Test
    fun `a finger past the word selects from its start`() {
        assertArrayEquals(intArrayOf(4, 2, 15, 2), wordDragged(word, 15, 2))
        assertArrayEquals(intArrayOf(4, 2, 0, 3), wordDragged(word, 0, 3))
    }

    @Test
    fun `a finger before the word selects from its end`() {
        assertArrayEquals(intArrayOf(10, 2, 1, 2), wordDragged(word, 1, 2))
        assertArrayEquals(intArrayOf(10, 2, 15, 1), wordDragged(word, 15, 1))
    }

    @Test
    fun `a word over two rows stays whole anywhere inside it`() {
        val wrapped = intArrayOf(18, 1, 3, 2)
        assertArrayEquals(wrapped, wordDragged(wrapped, 19, 1))
        assertArrayEquals(wrapped, wordDragged(wrapped, 0, 2))
    }

    @Test fun aHandlePulledPastTheOtherEndTakesItsPlace() {
        val selection = intArrayOf(4, 2, 6, 2)
        assertFalse(crossesOtherEnd(selection, start = true, col = 6, row = 2))
        assertTrue(crossesOtherEnd(selection, start = true, col = 7, row = 2))
        assertTrue(crossesOtherEnd(selection, start = true, col = 0, row = 3))
        assertFalse(crossesOtherEnd(selection, start = false, col = 4, row = 2))
        assertTrue(crossesOtherEnd(selection, start = false, col = 3, row = 2))
        assertFalse(crossesOtherEnd(intArrayOf(4, 2, -1, -1), start = true, col = 7, row = 2))
    }
}
