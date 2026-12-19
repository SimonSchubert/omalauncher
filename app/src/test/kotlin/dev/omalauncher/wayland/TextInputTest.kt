package dev.omalauncher.wayland

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TextInputTest {
    /** The message as the ints libwayland reads: object id, size and opcode, then the arguments. */
    private fun ints(event: Event) =
        IntArray(event.size / 4) {
            ByteBuffer.wrap(event.bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(it * 4)
        }

    @Test fun preeditCarriesItsTextWithTheCursorHidden() {
        // 24 bytes: header, the string "hi" with its NUL padded to 4, and the cursor's two -1s.
        assertArrayEquals(
            intArrayOf(7, (24 shl 16) or 2, 3, 'h'.code or ('i'.code shl 8), -1, -1),
            ints(preeditMessage(7, "hi")),
        )
    }

    @Test fun aClearedPreeditIsANullString() {
        assertArrayEquals(intArrayOf(7, (20 shl 16) or 2, 0, -1, -1), ints(preeditMessage(7, null)))
    }

    @Test fun commitCarriesItsText() {
        assertArrayEquals(
            intArrayOf(7, (16 shl 16) or 3, 3, 'h'.code or ('i'.code shl 8)),
            ints(commitMessage(7, "hi")),
        )
    }

    @Test fun aPreeditOverTheLimitKeepsItsEnd() {
        assertEquals("cdef", preeditTail("abcdef", 4))
        assertEquals("ab", preeditTail("ab", 4))
        // Code points, not chars: a surrogate pair is one of them.
        assertEquals("f\uD83D\uDE00", preeditTail("abcdef\uD83D\uDE00", 2))
        assertEquals(256, preeditTail("a".repeat(300)).length)
    }
}
