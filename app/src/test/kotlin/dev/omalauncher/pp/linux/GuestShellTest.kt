package dev.omalauncher.pp.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class GuestShellTest {
    @get:Rule val folder = TemporaryFolder()

    private fun run(vararg scripts: String): String {
        val shell = ProcessBuilder("bash", "--noprofile", "--norc").redirectError(File("/dev/null")).start()
        val files = "__err=${folder.root}/err __out=${folder.root}/out\n"
        shell.outputStream.use { it.write((files + scripts.joinToString("")).toByteArray()) }
        val out = shell.inputStream.bufferedReader().readText()
        assertTrue(shell.waitFor(1, TimeUnit.SECONDS))
        return out
    }

    @Test
    fun `output, exit code and errors come apart`() {
        assertEquals("hi\n\nM 3\noops\n\nM\n", run(guestScript("echo hi; echo oops >&2; exit 3", 5, "M")))
    }

    @Test
    fun `a command over its time says 124`() {
        assertEquals("\nM 124\n\nM\n", run(guestScript("sleep 5", 1, "M")))
    }

    @Test
    fun `output stops at the limit and the command with it`() {
        val out = run(guestScript("yes", 10, "M"))
        assertEquals(4 shl 20, out.indexOf("\nM "))
    }

    @Test
    fun `many small writes all arrive`() {
        val lines = (1..300).joinToString("\n")
        assertEquals("$lines\n\nM 0\n\nM\n", run(guestScript("for i in {1..300}; do echo \$i; sleep 0.001; done", 10, "M")))
    }

    @Test
    fun `a process left in the background holds nothing up and stays out of the next output`() {
        val started = System.nanoTime()
        val out = run(guestScript("(sleep 1.5; echo late; echo late >&2; sleep 6) & echo first", 30, "A"), guestScript("sleep 1; echo second", 30, "B"))
        assertEquals("first\n\nA 0\n\nA\nsecond\n\nB 0\n\nB\n", out)
        assertTrue(System.nanoTime() - started < 5_000_000_000)
    }
}
