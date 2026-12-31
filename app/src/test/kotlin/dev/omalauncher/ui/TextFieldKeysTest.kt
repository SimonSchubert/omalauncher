package dev.omalauncher.ui

import dev.omalauncher.Sources
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFieldKeysTest {
    @Test
    fun fieldsWithAValueLayOutTheirTextBeforeAKey() {
        val calls = Sources.kotlin().flatMap { file -> fields(file.readText()).map { file.path to it } }.filter { (_, call) -> Regex("""\bvalue\s*=""").containsMatchIn(call) }.toList()
        assertTrue("found no BasicTextField(value = ...)", calls.isNotEmpty())
        val without = calls.filter { (_, call) -> ".laysOutTextBeforeKeys()" !in call }.map { it.first }
        assertTrue("an arrow key typed before the new text is laid out crashes Compose; add Modifier.laysOutTextBeforeKeys() in:\n" + without.joinToString("\n"), without.isEmpty())
    }

    private fun fields(source: String) =
        Regex("""\bBasicTextField\(""").findAll(source).map { match ->
            var depth = 0
            source.substring(match.range.last).takeWhile { c ->
                if (c == '(') depth++
                if (c == ')') depth--
                depth > 0
            }
        }
}
