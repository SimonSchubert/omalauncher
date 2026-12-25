package dev.omalauncher.pp.ui.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditorDraftTest {
    @get:Rule val tmp = TemporaryFolder()

    private val draftFile get() = tmp.root.resolve("drafts/one")

    private fun read(file: File) = readEditorFile(file) as EditorFile.Text

    @Test fun unsavedTextComesBackWithTheVersionItStartedFrom() {
        val file = tmp.newFile("a.conf").apply { writeText("one\ntwo\n") }
        val unsaved = Unsaved("one\n\nchanged\n", read(file).version)
        EditorDraft(draftFile).keep(unsaved)
        assertEquals(unsaved, EditorDraft(draftFile).restore("/root/a.conf", read(file)))
        file.writeText("an agent's\n")
        val restored = EditorDraft(draftFile).restore("/root/a.conf", read(file))!!
        assertEquals(unsaved, restored)
        assertTrue(changedSince(file, restored.version))
    }

    @Test fun textThatIsAlreadyInTheFileIsNotUnsaved() {
        val file = tmp.newFile("a.conf").apply { writeText("same") }
        EditorDraft(draftFile).keep(Unsaved("same", "older"))
        assertNull(EditorDraft(draftFile).restore("/root/a.conf", read(file)))
        assertFalse(draftFile.exists())
    }

    @Test fun nothingIsKeptAfterClosing() {
        val draft = EditorDraft(draftFile)
        draft.keep(Unsaved("text", "v"))
        draft.close()
        draft.keep(Unsaved("late", "v"))
        assertFalse(draftFile.exists())
    }

    @Test fun anOldCommitMessageStaysOutOfTheNextCommit() {
        val message = tmp.newFile("COMMIT_EDITMSG").apply { writeText("# first") }
        EditorDraft(draftFile).keep(Unsaved("first message", read(message).version))
        message.writeText("# second")
        assertNull(EditorDraft(draftFile).restore("/root/repo/.git/COMMIT_EDITMSG", read(message)))
        assertFalse(draftFile.exists())
    }

    @Test fun onlyAnotherVersionOnDiskCountsAsChanged() {
        val file = tmp.root.resolve("a.conf")
        val missing = read(file).version
        assertFalse(changedSince(file, missing))
        file.writeText("one")
        assertTrue(changedSince(file, missing))
        val one = read(file).version
        assertFalse(changedSince(file, one))
        file.delete()
        assertFalse(changedSince(file, one))
        file.writeBytes(ByteArray(EDITOR_MAX_BYTES.toInt() + 1) { 65 })
        assertTrue(changedSince(file, one))
    }
}
