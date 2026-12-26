package dev.omalauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CommentPolicyTest {
    private val root = File("..").canonicalFile
    private val baselineFile = File("src/test/resources/comment-baseline.txt")

    @Test
    fun commentsOnlyShrink() {
        val counts = SourceComments.counts(root)
        if (System.getenv("UPDATE_COMMENT_BASELINE") == "1") {
            baselineFile.writeText(counts.filterValues { it > 0 }.toSortedMap().entries.joinToString("") { "${it.value} ${it.key}\n" })
            return
        }
        val baseline =
            baselineFile.readLines().filter { it.isNotBlank() }.associate { line ->
                val (count, path) = line.split(" ", limit = 2)
                path to count.toInt()
            }
        val grown =
            counts.filter { (path, count) -> count > (baseline[path] ?: 0) }.map { (path, count) ->
                val listed =
                    SourceComments.disallowed(File(root, path)).joinToString("") { "\n    $path:${it.line}: ${it.text.lines().first().take(100)}" }
                "$path: ${baseline[path] ?: 0} -> $count comment lines$listed"
            }
        assertTrue(GROWN + grown.joinToString("\n"), grown.isEmpty())
        val shrunk = baseline.filter { (path, count) -> (counts[path] ?: 0) < count }.keys
        assertTrue(SHRUNK + shrunk.joinToString("\n"), shrunk.isEmpty())
    }

    @Test
    fun kotlinStringsAreNotComments() {
        val found = SourceComments.parse("val u = \"http://x\" // one\nval t = \"a\${ \"//\" }b\" /* two */\nval r = \"\"\"//\n\"\"\"\nval c = '/'", SourceComments.Syntax.C)
        assertEquals(listOf("one", "two"), found.map { it.text })
    }

    @Test
    fun linesInARowAreOneComment() {
        val found = SourceComments.parse("// a\n// b\nx()\n/* c\n d */", SourceComments.Syntax.C)
        assertEquals(listOf(1 to 2, 4 to 5), found.map { it.line to it.lastLine })
    }

    @Test
    fun shellHashesThatAreNotComments() {
        val script = "#!/bin/sh\necho \"\$# '#'\" \${#x} a#b # real\ncat <<EOF\n# kept\nEOF\ncat <<-'X'\n\t# kept\n\tX\n# last"
        val found = SourceComments.parse(script, SourceComments.Syntax.SHELL)
        assertEquals(listOf("real", "last"), found.map { it.text })
    }

    @Test
    fun allowedComments() {
        val allowed = listOf("Fixed upstream in #123.", "See https://issuetracker.google.com/1", "Android 12+ refuses it from the background.", "SPDX-License-Identifier: GPL-2.0", "shellcheck disable=SC2086", "language=sql")
        val rejected = listOf("The color #7aa2f7.", "Safe here because it's cached.", "android stuff")
        assertEquals(allowed, allowed.filter(SourceComments::allowed))
        assertEquals(emptyList<String>(), rejected.filter(SourceComments::allowed))
    }

    private companion object {
        const val GROWN =
            "New code comments. Say it in code instead: a clearer name, a type that makes the wrong state impossible, " +
                "@MainThread/@WorkerThread, or a test. Don't explain why a shortcut is fine: fix it. A comment stays only for " +
                "a fact about something outside this code, starting with what it is (\"Android 12+ refuses...\", " +
                "\"proot...\"), or with an issue link (#123 or a URL). See AGENTS.md \"Comments\".\n"
        const val SHRUNK =
            "Comments went away, good: lower the baseline with " +
                "UPDATE_COMMENT_BASELINE=1 ./gradlew :app:testFossDebugUnitTest --tests '*CommentPolicyTest*' --rerun\n"
    }
}

object SourceComments {
    enum class Syntax { C, SHELL, PYTHON }

    data class Comment(val line: Int, val lastLine: Int, val text: String)

    private val issue = Regex("""(?<![\w#])#\d{1,5}(?!\w)|https?://""")
    private val external =
        Regex(
            """^(Android|AOSP|Compose|Kotlin|JVM|JNI|Gradle|AGP|R8|Linux|proot|Wayland|Mesa|Vulkan|OpenGL|EGL|WebView|""" +
                """Chromium|ICU|glibc|musl|bionic|Arch|pacman|ghostty|libghostty|sherpa|Play|Samsung|Pixel|OEM)\b""",
        )
    private val directive = Regex("""^(SPDX-License-Identifier|Copyright|shellcheck |language=|noinspection|NOLINT|@formatter|-\*-)""")
    private val extensions = mapOf("kt" to Syntax.C, "kts" to Syntax.C, "c" to Syntax.C, "h" to Syntax.C, "sh" to Syntax.SHELL, "py" to Syntax.PYTHON)

    fun allowed(text: String): Boolean = issue.containsMatchIn(text) || external.containsMatchIn(text) || directive.containsMatchIn(text)

    fun counts(root: File): Map<String, Int> =
        trackedFiles(root).associateWith { path -> disallowed(File(root, path)).sumOf { it.lastLine - it.line + 1 } }

    fun disallowed(file: File): List<Comment> {
        val syntax = extensions.getValue(file.extension)
        return parse(file.readText(), syntax).filterNot { allowed(it.text) }
    }

    private fun trackedFiles(root: File): List<String> {
        val git = ProcessBuilder("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard").directory(root).start()
        val paths = git.inputStream.bufferedReader().readText().split('\u0000').filter { it.isNotEmpty() }
        check(git.waitFor() == 0) { "git ls-files failed in $root" }
        return paths.filter { it.substringAfterLast('.', "") in extensions && File(root, it).isFile }
    }

    fun parse(src: String, syntax: Syntax): List<Comment> {
        val lines = src.lines()
        val marker = if (syntax == Syntax.C) "//" else "#"
        fun ownLine(c: Comment) = c.line == c.lastLine && lines[c.line - 1].trim().startsWith(marker)
        val merged = mutableListOf<Comment>()
        for (c in if (syntax == Syntax.C) cComments(src) else hashComments(src, heredocs = syntax == Syntax.SHELL)) {
            val prev = merged.lastOrNull()
            if (prev != null && c.line == prev.lastLine + 1 && ownLine(c) && lines[prev.lastLine - 1].trim().startsWith(marker)) {
                merged[merged.size - 1] = Comment(prev.line, c.lastLine, prev.text + "\n" + c.text)
            } else {
                merged += c
            }
        }
        return merged
    }

    private fun cComments(s: String): List<Comment> = CScanner(s).also { it.code(stopAtBrace = false) }.out

    private class CScanner(private val s: String) {
        val out = mutableListOf<Comment>()
        private var i = 0
        private var line = 1
        private val braces = ArrayDeque<Int>()
        private var depth = 0

        private fun advance(n: Int) {
            repeat(n) {
                if (i < s.length && s[i] == '\n') line++
                i++
            }
        }

        private fun string(raw: Boolean) {
            val close = if (raw) "\"\"\"" else "\""
            advance(close.length)
            while (i < s.length) {
                when {
                    !raw && s[i] == '\\' -> advance(2)
                    s.startsWith(close, i) -> {
                        advance(close.length)
                        while (raw && i < s.length && s[i] == '"') advance(1)
                        return
                    }
                    s.startsWith("\${", i) -> {
                        advance(2)
                        braces.addLast(depth)
                        depth = 0
                        code(stopAtBrace = true)
                    }
                    else -> advance(1)
                }
            }
        }

        fun code(stopAtBrace: Boolean) {
            while (i < s.length) {
                when {
                    s.startsWith("//", i) -> {
                        val start = line
                        val end = s.indexOf('\n', i).let { if (it < 0) s.length else it }
                        out += Comment(start, start, s.substring(i + 2, end).trim())
                        advance(end - i)
                    }
                    s.startsWith("/*", i) -> {
                        val start = line
                        val end = s.indexOf("*/", i + 2).let { if (it < 0) s.length else it + 2 }
                        val body = s.substring(i, end).removePrefix("/**").removePrefix("/*").removeSuffix("*/")
                        out += Comment(start, start + s.substring(i, end).count { it == '\n' }, body.lines().joinToString("\n") { it.trim().removePrefix("*").trim() }.trim())
                        advance(end - i)
                    }
                    s.startsWith("\"\"\"", i) -> string(raw = true)
                    s[i] == '"' -> string(raw = false)
                    s[i] == '\'' -> {
                        advance(1)
                        while (i < s.length && s[i] != '\'' && s[i] != '\n') advance(if (s[i] == '\\') 2 else 1)
                        advance(1)
                    }
                    s[i] == '{' -> {
                        depth++
                        advance(1)
                    }
                    s[i] == '}' -> {
                        if (stopAtBrace && depth == 0) {
                            depth = braces.removeLast()
                            advance(1)
                            return
                        }
                        depth--
                        advance(1)
                    }
                    else -> advance(1)
                }
            }
        }
    }

    private val heredoc = Regex("""(?<!<)<<(?!<)(-?)\s*(['"]?)([A-Za-z_]\w*)\2""")

    private fun hashComments(s: String, heredocs: Boolean): List<Comment> {
        val out = mutableListOf<Comment>()
        val lines = s.lines()
        var n = 0
        var quote: Char? = null
        while (n < lines.size) {
            val text = lines[n]
            if (n == 0 && text.startsWith("#!")) {
                n++
                continue
            }
            var j = 0
            while (j < text.length) {
                val ch = text[j]
                when {
                    quote != null -> {
                        if (ch == '\\' && quote == '"') j++ else if (ch == quote) quote = null
                    }
                    ch == '\\' -> j++
                    ch == '\'' || ch == '"' -> quote = ch
                    ch == '$' && j + 1 < text.length && text[j + 1] in "#{" -> j++
                    ch == '#' && (j == 0 || text[j - 1].isWhitespace() || text[j - 1] == ';') -> {
                        out += Comment(n + 1, n + 1, text.substring(j + 1).trim())
                        j = text.length
                        continue
                    }
                }
                j++
            }
            val doc = if (heredocs && quote == null) heredoc.find(text.substringBefore(" #")) else null
            n++
            if (doc != null) {
                val strip = doc.groupValues[1] == "-"
                while (n < lines.size && (if (strip) lines[n].trimStart('\t') else lines[n]) != doc.groupValues[3]) n++
                n++
            }
        }
        return out
    }
}
