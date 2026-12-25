package dev.omalauncher.pp.ui

import dev.omalauncher.pp.Sources
import org.junit.Assert.assertTrue
import org.junit.Test

class HardcodedTextTest {
    private val call =
        Regex(
            """\b(BasicText|BracketAction|PrimaryButton|OverlayPanel|PanelTitle|Heading|TextDialog|ConfirmDialog)\(\s*"[A-Za-z]|""" +
                """\bmakeText\([^,]+,\s*"[A-Za-z]|""" +
                """\b(contentDescription|hint|placeholder|subtitle|confirmLabel)\s*=\s*"[A-Za-z]|""" +
                """\b(say|speak)\("[A-Za-z]|\bEntry\("note",\s*"[A-Za-z]|\bnotice\s*=\s*"[A-Za-z]""",
        )

    @Test
    fun noHardcodedText() {
        val hits =
            Sources.kotlin().flatMap { file ->
                file.readLines().withIndex().filter { (_, line) -> call.containsMatchIn(line) }.map { (i, line) -> "${file.path}:${i + 1}: ${line.trim()}" }
            }.toList()
        assertTrue("move these into res/values/strings_*.xml:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
