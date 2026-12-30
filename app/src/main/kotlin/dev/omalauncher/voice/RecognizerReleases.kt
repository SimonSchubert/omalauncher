package dev.omalauncher.voice

import androidx.annotation.MainThread

@MainThread
class RecognizerReleases<R : Any>(
    private val cancel: (R) -> Unit,
    private val destroy: (R) -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
) {
    private val unanswered = mutableListOf<R>()
    private val released = mutableListOf<R>()

    fun asked(recognizer: R) {
        unanswered += recognizer
    }

    fun answered(recognizer: R) {
        unanswered.removeAll { it === recognizer }
        if (released.removeAll { it === recognizer }) destroy(recognizer)
    }

    fun release(recognizer: R) {
        if (unanswered.none { it === recognizer }) return destroy(recognizer)
        if (released.any { it === recognizer }) return
        released += recognizer
        cancel(recognizer)
        later(ANSWER_WAIT_MS) { answered(recognizer) }
    }

    companion object {
        const val ANSWER_WAIT_MS = 10_000L
    }
}
