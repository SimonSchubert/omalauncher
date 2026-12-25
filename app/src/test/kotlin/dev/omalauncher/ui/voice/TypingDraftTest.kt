package dev.omalauncher.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypingDraftTest {
    @Test fun keepsTheWordsOnScreenWhenTypingStarts() {
        assertEquals("next", typingDraft("", true, " next "))
        assertEquals("first next", typingDraft("first", true, "next"))
        assertEquals("first\nnext", typingDraft("first\n", true, "next"))
    }

    @Test fun leavesTheDraftAloneAfterSendingOrInSilence() {
        assertNull(typingDraft("draft", false, "already sent"))
        assertNull(typingDraft("draft", true, " "))
        assertNull(typingDraft("draft", true, ". . . ."))
    }
}
