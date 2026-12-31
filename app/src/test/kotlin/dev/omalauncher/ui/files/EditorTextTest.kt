package dev.omalauncher.ui.files

import dev.omalauncher.widgets.lang.sha256Hex
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorTextTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun editsDuringSavePreventClose() {
        runBlocking {
            val saving = EditorSave()
            var text = "first"
            val file = tmp.newFile()
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val canClose =
                async {
                    saving.save({ text }) { snapshot ->
                        started.complete(Unit)
                        resume.await()
                        file.writeText(snapshot)
                        true
                    }
                }
            started.await()
            text = "second"
            assertFalse(saving.save({ text }) { error("overlapping write") })
            resume.complete(Unit)
            assertFalse(canClose.await())
            assertEquals("first", file.readText())
            assertTrue(saving.save({ text }) { file.writeText(it); true })
            assertEquals("second", file.readText())
        }
    }

    @Test fun failedSaveAllowsRetry() {
        runBlocking {
            val saving = EditorSave()
            assertFalse(saving.save({ "draft" }) { false })
            assertFalse(saving.busy)
            assertTrue(saving.save({ "draft" }) { true })
        }
    }

    @Test fun missingFileIsEmpty() {
        assertEquals(EditorFile.Text("", original = "", version = sha256Hex(ByteArray(0))), readEditorFile(tmp.root.resolve("new.txt")))
    }

    @Test fun crlfComesBackOnSave() {
        val file = tmp.newFile("dos.ini").apply { writeText("a=1\r\nb=2\r\n") }
        val read = readEditorFile(file) as EditorFile.Text
        assertEquals("a=1\nb=2\n", read.text)
        assertArrayEquals("a=1\r\nb=2\r\n".toByteArray(), withLineEndingsOf(read.original, read.text).toByteArray())
    }

    @Test fun binaryAndBigFilesAreLeftToMicro() {
        assertEquals(EditorFile.Binary, readEditorFile(tmp.newFile("nul").apply { writeBytes(byteArrayOf(65, 0, 66)) }))
        assertEquals(EditorFile.Binary, readEditorFile(tmp.newFile("latin1").apply { writeBytes(byteArrayOf(0x63, 0xe9.toByte())) }))
        assertEquals(EditorFile.TooBig, readEditorFile(tmp.newFile("big").apply { writeBytes(ByteArray(EDITOR_MAX_BYTES.toInt() + 1) { 65 }) }))
    }

    @Test fun indentFollowsTheFile() {
        assertEquals("\t", indentUnit("a {\n\tb\n}"))
        assertEquals("    ", indentUnit("a:\n    b:\n        c"))
        assertEquals("  ", indentUnit("no indent here"))
        assertEquals("    ", indentUnit("a\n  \n    b"))
    }

    @Test fun lineStartsIncludeTheLastLine() {
        assertArrayEquals(intArrayOf(0), lineStarts(""))
        assertArrayEquals(intArrayOf(0, 2, 3), lineStarts("a\n\nb"))
        assertArrayEquals(intArrayOf(0, 2), lineStarts("a\n"))
    }

    @Test fun findWrapsAround() {
        val text = "foo bar Foo"
        assertEquals(0, findMatch(text, "foo", 0))
        assertEquals(8, findMatch(text, "foo", 1))
        assertEquals(0, findMatch(text, "foo", 9))
        assertEquals(0, findMatch(text, "foo", 8, backward = true))
        assertEquals(8, findMatch(text, "foo", 0, backward = true))
        assertNull(findMatch(text, "baz", 0))
        assertNull(findMatch(text, "", 0))
    }

    @Test fun gitMessagesAreProse() {
        assertTrue(isProse("COMMIT_EDITMSG"))
        assertTrue(isProse("notes.md"))
        assertFalse(isProse("hyprland.conf"))
    }

    @Test fun aFileOfTooManyLinesIsLeftToMicro() {
        assertEquals(EditorFile.TooBig, readEditorFile(tmp.newFile("lines").apply { writeText("\n".repeat(EDITOR_MAX_LINES)) }))
        assertTrue(readEditorFile(tmp.newFile("fewer").apply { writeText("\n".repeat(EDITOR_MAX_LINES - 1)) }) is EditorFile.Text)
    }

    @Test fun aVeryLongLineStaysWrapped() {
        assertTrue(fitsUnwrapped("a\n" + "b".repeat(EDITOR_MAX_UNWRAPPED)))
        assertFalse(fitsUnwrapped("a\n" + "b".repeat(EDITOR_MAX_UNWRAPPED + 1)))
    }

    @Test fun rowsOfTheSamePathGetKeysOfTheirOwn() {
        val keys = uniqueKeys(listOf("/a", "/b", "/a", "/a"))
        assertEquals(listOf("/a", "/b"), keys.take(2))
        assertEquals(4, keys.toSet().size)
    }

    @Test fun mixedLineEndingsAreKeptAsTheyAre() {
        val file = tmp.newFile()
        val bytes = "#!/bin/bash\necho a\r\necho b\n".toByteArray()
        file.writeBytes(bytes)
        val read = readEditorFile(file) as EditorFile.Text
        assertArrayEquals(bytes, withLineEndingsOf(read.original, read.text).toByteArray())
    }

    @Test fun editedLinesKeepTheirOwnEnding() {
        val mixed = "echo a\r\necho b\necho c\r\n"
        assertEquals("echo a x\r\necho b\necho c\r\n", withLineEndingsOf(mixed, "echo a x\necho b\necho c\n"))
        assertEquals("echo a\r\nnew\r\necho b\necho c\r\n", withLineEndingsOf(mixed, "echo a\nnew\necho b\necho c\n"))
        assertEquals("echo b\necho c\r\n", withLineEndingsOf(mixed, "echo b\necho c\n"))
        assertEquals("", withLineEndingsOf(mixed, ""))
    }

    @Test fun linesAddedToACrlfFileAreCrlf() {
        assertEquals("top\r\na\r\nb\r\nc\r\nd", withLineEndingsOf("a\r\nb", "top\na\nb\nc\nd"))
        assertEquals("a\nb", withLineEndingsOf("", "a\nb"))
    }
}
