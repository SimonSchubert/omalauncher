package dev.omalauncher.widgets.lang

object ShellWords {
    /**
     * bash: inside quotes a value's own quotes close them and `$(...)` still runs; a line break ends a comment; a
     * heredoc's body expands whatever it holds.
     */
    fun quotable(shape: String): Boolean {
        if (Compiler.VALUE !in shape) return true
        if ("<<" in shape) return false
        var quote: Char? = null
        var comment = false
        var i = 0
        while (i < shape.length) {
            if (shape.startsWith(Compiler.VALUE, i)) {
                if (quote != null || comment) return false
                i += Compiler.VALUE.length
                continue
            }
            val c = shape[i]
            when {
                comment -> if (c == '\n') comment = false
                quote == '\'' -> if (c == '\'') quote = null
                // bash: in " and `, and $'...', a backslash escapes the next character.
                quote != null -> if (c == '\\') i++ else if (c == quote || quote == '$' && c == '\'') quote = null
                c == '\\' -> i++
                c == '$' && shape.getOrNull(i + 1) == '\'' -> {
                    quote = '$'
                    i++
                }
                c == '\'' || c == '"' || c == '`' -> quote = c
                c == '#' && (i == 0 || shape[i - 1].isWhitespace() || shape[i - 1] in ";&|(") -> comment = true
            }
            i++
        }
        return true
    }

    private val KEYWORDS =
        setOf(
            "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac", "in",
            "function", "select", "time", "!", "[[", "]]", "{", "}",
        )

    private val BUILTINS =
        setOf(
            "cd", "echo", "printf", "read", "local", "export", "return", "exit", "set", "unset", "shift", "trap",
            "test", "[", "true", "false", "source", ".", "eval", "wait", "type", "declare", "typeset", "let", ":",
            "mapfile", "readarray", "pwd", "kill", "alias", "unalias", "break", "continue", "hash", "shopt", "umask",
            "ulimit", "getopts", "jobs", "fg", "bg", "disown", "builtin", "command", "exec", "caller", "compgen", "complete",
        )

    private val WRAPPERS = setOf("exec", "command", "builtin", "time", "nice", "nohup", "sudo", "env", "timeout", "xargs", "stdbuf")

    private val NAME = Regex("[A-Za-z_][A-Za-z0-9_.+-]*")
    private val FUNCTION = Regex("""(?m)^\s*(?:function\s+)?([A-Za-z_][A-Za-z0-9_-]*)\s*\(\s*\)""")
    private val HEREDOC = Regex("""<<-?\s*['"]?([A-Za-z_][A-Za-z0-9_]*)['"]?""")

    fun programs(script: String): Set<String> {
        val functions = FUNCTION.findAll(script).map { it.groupValues[1] }.toSet()
        val out = LinkedHashSet<String>()
        for (segment in segments(withoutHeredocs(script))) {
            val word = firstProgram(segment) ?: continue
            val name = word.substringAfterLast('/')
            if (name !in functions && name !in BUILTINS && name !in KEYWORDS && NAME.matches(name)) out += name
        }
        return out
    }

    private fun withoutHeredocs(script: String): String {
        val out = StringBuilder()
        var end: String? = null
        for (line in script.lines()) {
            if (end != null) {
                if (line.trim() == end) end = null
                continue
            }
            out.appendLine(line)
            HEREDOC.find(line)?.let { end = it.groupValues[1] }
        }
        return out.toString()
    }

    private fun segments(s: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun cut() {
            if (cur.isNotBlank()) out += cur.toString()
            cur.clear()
        }
        var i = 0
        var inDouble = false
        // bash: "a $(b "c") d" has quotes of its own inside the $( ... ).
        val outer = ArrayDeque<Boolean>()
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' -> {
                    cur.append(' ')
                    i += 2
                    continue
                }
                !inDouble && c == '\'' -> {
                    val close = s.indexOf('\'', i + 1).let { if (it < 0) s.length else it }
                    cur.append(" _ ")
                    i = close + 1
                    continue
                }
                c == '"' -> {
                    inDouble = !inDouble
                    cur.append(" _ ")
                }
                !inDouble && c == '#' && (i == 0 || s[i - 1].isWhitespace()) -> {
                    while (i < s.length && s[i] != '\n') i++
                    cut()
                    continue
                }
                // bash: $(( arithmetic )) is a value, not a command.
                c == '$' && s.startsWith("((", i + 1) -> {
                    var depth = 0
                    i++
                    while (i < s.length) {
                        if (s[i] == '(') depth++ else if (s[i] == ')' && --depth == 0) break
                        i++
                    }
                    cur.append(" _ ")
                    i++
                    continue
                }
                c == '$' && s.getOrNull(i + 1) == '(' -> {
                    cut()
                    outer.addLast(inDouble)
                    inDouble = false
                    i += 2
                    continue
                }
                !inDouble && c == ')' && outer.isNotEmpty() -> {
                    cut()
                    inDouble = outer.removeLast()
                }
                c == '`' -> cut()
                inDouble -> {}
                c in ";&|\n(){}" -> cut()
                else -> cur.append(c)
            }
            i++
        }
        cut()
        return out
    }

    private fun firstProgram(segment: String): String? {
        val words = segment.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        var i = 0
        var afterWrapper = false
        while (i < words.size) {
            val w = words[i].let { if (it.startsWith("/")) it.substringAfterLast('/') else it }
            when {
                w.isEmpty() -> return null
                w == "_" -> return null
                w.contains('=') && !w.startsWith("=") -> {}
                w.startsWith(">") || w.startsWith("<") || w.first().isDigit() && (w.contains('>') || w.contains('<')) -> {}
                w == "for" || w == "select" || w == "case" -> return null
                w in KEYWORDS -> {}
                afterWrapper && (w.startsWith("-") || w.first().isDigit()) -> {}
                w in WRAPPERS -> afterWrapper = true
                w.startsWith("$") -> return null
                else -> return w
            }
            i++
        }
        return null
    }
}
