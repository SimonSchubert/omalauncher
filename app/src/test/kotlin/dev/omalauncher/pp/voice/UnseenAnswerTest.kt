package dev.omalauncher.pp.voice

import dev.omalauncher.pp.voice.VoiceSession.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class UnseenAnswerTest {
    @Test fun theLastThingTheAgentSaidSinceTheQuestion() {
        val talk = listOf(Entry("you", "hi"), Entry("agent", "hello"), Entry("you", "37 times 18?"), Entry("agent", "One moment."), Entry("agent", "666"), Entry("note", "done"))
        assertEquals("666", answerTo(talk))
        assertEquals("One moment.", answerTo(talk.take(4)))
    }

    @Test fun anOldAnswerIsntShownAgain() {
        assertEquals(null, answerTo(listOf(Entry("agent", "hello"), Entry("you", "37 times 18?"))))
        assertEquals(null, answerTo(listOf(Entry("agent", "hello"), Entry("you-image", "/x/a.png|/root/a.png"))))
        assertEquals(null, answerTo(emptyList()))
    }
}
