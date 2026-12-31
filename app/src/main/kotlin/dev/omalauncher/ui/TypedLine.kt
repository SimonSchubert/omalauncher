package dev.omalauncher.ui

class TypedLine {
    private val text = StringBuilder()
    private var start = 0
    private var at = 0
    private var composed = 0

    fun before(length: Int): String = text.substring((at - length).coerceAtLeast(0), at)

    fun after(length: Int): String = text.substring(at, at + length.coerceAtMost(text.length - at))

    fun compose(word: CharSequence) {
        text.replace(at - composed, at, word.toString())
        at += word.length - composed
        composed = word.length
    }

    fun finishComposing() {
        composed = 0
    }

    fun type(typed: CharSequence) {
        compose(typed)
        finishComposing()
        val line = text.lastIndexOf("\n", at - 1) + 1
        text.delete(0, line)
        start += line
        at -= line
    }

    fun delete(length: Int) {
        val deleted = length.coerceAtMost(at)
        text.delete(at - deleted, at)
        at -= deleted
        start = (start - (length - deleted)).coerceAtLeast(0)
        finishComposing()
    }

    fun enter() {
        start += at
        text.clear()
        at = 0
        finishComposing()
    }

    fun moveTo(position: Int): Int {
        finishComposing()
        val to = (position - start).coerceIn(0, text.length)
        val characters = text.codePointCount(minOf(at, to), maxOf(at, to))
        return (if (to < at) -characters else characters).also { at = to }
    }
}
