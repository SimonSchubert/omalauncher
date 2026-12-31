package dev.omalauncher.ui.files

import dev.omalauncher.widgets.lang.sha256Hex
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import dev.omalauncher.storage.extension

/** A text field lays out all of its text, and that gets slow: files past this go to micro. */
internal const val EDITOR_MAX_BYTES = 1L shl 20

internal const val EDITOR_MAX_LINES = 50_000

internal const val EDITOR_MAX_UNWRAPPED = 50_000

internal sealed interface EditorFile {
    data class Text(
        val text: String,
        val original: String,
        val version: String,
    ) : EditorFile

    data object TooBig : EditorFile

    data object Binary : EditorFile
}

internal fun readEditorFile(file: File): EditorFile {
    if (!file.exists()) return EditorFile.Text("", original = "", version = sha256Hex(ByteArray(0)))
    if (file.length() > EDITOR_MAX_BYTES) return EditorFile.TooBig
    val bytes = file.readBytes()
    if (bytes.any { it == 0.toByte() }) return EditorFile.Binary
    val text =
        try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            return EditorFile.Binary
        }
    if (text.count { it == '\n' } >= EDITOR_MAX_LINES) return EditorFile.TooBig
    return EditorFile.Text(text.replace("\r\n", "\n"), original = text, version = sha256Hex(bytes))
}

internal fun fitsUnwrapped(text: String) = text.lineSequence().none { it.length > EDITOR_MAX_UNWRAPPED }

internal fun withLineEndingsOf(
    original: String,
    text: String,
): String {
    if ("\r\n" !in original) return text
    val before = original.split('\n')
    val lines = text.split('\n')
    val old = before.map { it.removeSuffix("\r") }
    val shorter = minOf(old.size, lines.size)
    val same = (0 until shorter).firstOrNull { old[it] != lines[it] } ?: shorter
    val sameAtEnd = (0 until shorter - same).firstOrNull { old[old.lastIndex - it] != lines[lines.lastIndex - it] } ?: (shorter - same)
    var crlf = before[0].endsWith('\r')
    return buildString(text.length + lines.size) {
        for ((i, line) in lines.withIndex()) {
            append(line)
            if (i == lines.lastIndex) break
            val from =
                when {
                    i >= lines.size - sameAtEnd -> i - lines.size + old.size
                    i < old.size - sameAtEnd -> i
                    else -> null
                }
            if (from != null && from < before.lastIndex) crlf = before[from].endsWith('\r')
            append(if (crlf) "\r\n" else "\n")
        }
    }
}

internal fun indentUnit(text: String): String {
    var narrowest = Int.MAX_VALUE
    for (line in text.lineSequence()) {
        if (line.startsWith('\t')) return "\t"
        val spaces = line.takeWhile { it == ' ' }.length
        if (spaces in 1 until narrowest && spaces < line.length) narrowest = spaces
    }
    return " ".repeat(if (narrowest in 2..8) narrowest else 2)
}

internal val GIT_MESSAGES = setOf("COMMIT_EDITMSG", "TAG_EDITMSG", "MERGE_MSG", "SQUASH_MSG", "EDIT_DESCRIPTION")

internal fun isTransient(path: String) = path.startsWith("/tmp/") || path.substringAfterLast('/') in GIT_MESSAGES

internal fun isProse(name: String) = name in GIT_MESSAGES || extension(name) in setOf("md", "txt")

internal fun lineStarts(text: CharSequence): IntArray {
    var count = 1
    for (c in text) if (c == '\n') count++
    val starts = IntArray(count)
    var i = 1
    for ((offset, c) in text.withIndex()) if (c == '\n') starts[i++] = offset + 1
    return starts
}

internal fun findMatch(
    text: CharSequence,
    query: String,
    from: Int,
    backward: Boolean = false,
): Int? {
    if (query.isEmpty()) return null
    val s = text.toString()
    val hit =
        if (backward) {
            s.lastIndexOf(query, from - 1, ignoreCase = true).takeIf { from > 0 && it >= 0 } ?: s.lastIndexOf(query, ignoreCase = true)
        } else {
            s.indexOf(query, from, ignoreCase = true).takeIf { it >= 0 } ?: s.indexOf(query, ignoreCase = true)
        }
    return hit.takeIf { it >= 0 }
}

internal class EditorSave {
    var busy = false
        private set

    suspend fun save(
        current: () -> CharSequence,
        write: suspend (String) -> Boolean,
    ): Boolean {
        if (busy) return false
        busy = true
        try {
            val snapshot = current().toString()
            return write(snapshot) && current().contentEquals(snapshot)
        } finally {
            busy = false
        }
    }
}
