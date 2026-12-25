package dev.omalauncher.pp.voice

import dev.omalauncher.pp.voice.VoiceSession.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VoiceStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private val dir by lazy { File(temp.root, "voice") }
    private val store by lazy { VoiceStore(dir) }

    private fun settingsFrom(text: String): VoiceStore.Settings {
        dir.mkdirs()
        File(dir, "settings.json").writeText(text)
        return store.settings()
    }

    @Test fun settingsComeBackAsSaved() {
        assertEquals(VoiceStore.Settings(), store.settings())
        val changed = VoiceStore.Settings("codex", approveAll = true, typing = true, "de", "anna", 1.5f, 2_000L, homeBubble = false)
        store.save(changed)
        store.awaitWrites()
        assertEquals(changed, store.settings())
    }

    @Test fun settingsOfOlderVersionsAndBrokenOnes() {
        assertEquals("de", settingsFrom("""{"language":"deu"}""").language)
        assertEquals(VoiceStore.Settings(agent = "claude"), settingsFrom("""{"agent":"claude","rate":9,"sendAfter":1234}"""))
        assertEquals(VoiceStore.Settings(), settingsFrom("{\"agent\":"))
    }

    @Test fun eachAgentHasItsOwnConversation() {
        val talk = listOf(Entry("you", "hi"), Entry("agent", "hello"))
        store.saveTranscript("claude", talk)
        store.saveSession("claude", "s1", busy = true)
        store.awaitWrites()
        assertEquals(talk, store.transcript("claude"))
        assertEquals("s1", store.session("claude")?.id)
        assertTrue(store.session("claude")!!.busy)
        assertEquals(emptyList<Entry>(), store.transcript("codex"))
        assertNull(store.session("codex"))
        store.dropSession("claude")
        store.awaitWrites()
        assertNull(store.session("claude"))
    }

    @Test fun onlyTheLastLinesAreKept() {
        val lines = List(VoiceStore.MAX_LINES + 5) { Entry("you", "$it") }
        store.saveTranscript("claude", lines)
        store.awaitWrites()
        assertEquals(lines.drop(5), store.transcript("claude"))
    }

    @Test fun thePreviousConversationIsReadAfterItsWritten() {
        assertNull(store.previous("claude"))
        store.savePrevious("claude", VoiceStore.Previous("s0", listOf(Entry("you", "before"))))
        val previous = store.previous("claude")!!
        assertEquals("s0", previous.id)
        assertEquals(listOf(Entry("you", "before")), previous.transcript)
        assertTrue(store.hasPrevious("claude"))
        store.dropPrevious("claude")
        store.awaitWrites()
        assertFalse(store.hasPrevious("claude"))
    }

    @Test fun oldImagesMakeRoom() {
        val source = temp.newFile("shot.PNG").apply { writeText("png") }
        val kept = List(VoiceStore.MAX_IMAGES + 3) { store.keepImage(source)!! }
        assertEquals("png", kept.last().extension)
        assertEquals(kept.takeLast(VoiceStore.MAX_IMAGES), kept.filter { it.isFile })
        assertNull(store.keepImage(File(temp.root, "gone.png")))
    }
}
