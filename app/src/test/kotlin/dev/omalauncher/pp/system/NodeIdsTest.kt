package dev.omalauncher.pp.system

import dev.omalauncher.pp.linux.ScreenNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NodeIdsTest {
    private fun row(text: String) = ScreenNode("TextView", text, "", "name", listOf(0, 0, 10, 10)).looks("")

    @Test fun aNodeKeepsItsIdAcrossListings() {
        val ids = NodeIds<String>(10)
        val alice = ids.id("row1", row("Alice"))
        assertEquals(alice + 1, ids.id("row2", row("Carol")))
        assertEquals(alice, ids.id("row1", row("Alice")))
    }

    @Test fun aRowThatShowsSomeoneElseGetsAnotherId() {
        val ids = NodeIds<String>(10)
        val alice = ids.id("row1", row("Alice"))
        assertNotEquals(alice, ids.id("row1", row("Bob")))
        assertEquals(row("Alice"), ids.node(alice)?.second)
    }

    @Test fun theOldestAreForgottenAndTheirIdsNeverReused() {
        val ids = NodeIds<String>(2)
        val first = ids.id("a", row("a"))
        val second = ids.id("b", row("b"))
        val third = ids.id("c", row("c"))
        ids.trim()
        assertNull(ids.node(first))
        assertEquals("b", ids.node(second)?.first)
        assertEquals(third + 1, ids.id("a", row("a")))
    }

    @Test fun aFieldIsTheSameWhateverIsTypedIntoIt() {
        val field = ScreenNode("EditText", "", "", "to", listOf(0, 0, 10, 10), edit = true, label = "To")
        assertEquals(field.looks("Trip"), field.copy(text = "Eva", focused = true, label = "").looks("Trip"))
    }

    @Test fun aButtonThatLooksTheSameInEveryRowIsTiedToItsRow() {
        val ids = NodeIds<String>(10)
        val call = ScreenNode("ImageButton", "", "Call", "call", listOf(0, 0, 10, 10), click = true)
        assertNotEquals(ids.id("button", call.looks("Alice")), ids.id("button", call.looks("Bob")))
    }

    @Test fun typingGoesToTheCursor() {
        assertEquals("ab-cd" to 3, insert("abcd", 2, 2, "-"))
        assertEquals("a-d" to 2, insert("abcd", 3, 1, "-"))
        assertEquals("abcd-" to 5, insert("abcd", -1, -1, "-"))
    }
}
