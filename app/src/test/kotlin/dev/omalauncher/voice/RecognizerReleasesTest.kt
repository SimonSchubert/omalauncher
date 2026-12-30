package dev.omalauncher.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognizerReleasesTest {
    private class Android13Recognizer(
        private val mainQueue: ArrayDeque<() -> Unit>,
    ) {
        private var service: String? = "connected"
        val destroyed get() = service == null
        var cancels = 0

        fun checkSupport(answer: () -> Unit) {
            mainQueue += {
                service!!.length
                mainQueue += answer
            }
        }

        fun cancel() {
            cancels++
        }

        fun destroy() {
            service = null
        }
    }

    private val mainQueue = ArrayDeque<() -> Unit>()
    private val delayed = mutableListOf<() -> Unit>()
    private val releases =
        RecognizerReleases<Android13Recognizer>(
            cancel = { it.cancel() },
            destroy = { it.destroy() },
            later = { _, run -> delayed += run },
        )

    private fun runMain() {
        while (mainQueue.isNotEmpty()) mainQueue.removeFirst()()
    }

    @Test
    fun android13CrashesWhenDestroyedBeforeItsQueuedSupportCheck() {
        val r = Android13Recognizer(mainQueue)
        r.checkSupport {}
        r.destroy()
        assertThrows(NullPointerException::class.java) { runMain() }
    }

    @Test
    fun aReleaseWaitsForTheSupportCheck() {
        val r = Android13Recognizer(mainQueue)
        r.checkSupport { releases.answered(r) }
        releases.asked(r)
        releases.release(r)
        assertFalse(r.destroyed)
        assertEquals(1, r.cancels)
        runMain()
        assertTrue(r.destroyed)
    }

    @Test
    fun aCheckNobodyAnswersIsDestroyedAfterTheWait() {
        val r = Android13Recognizer(mainQueue)
        releases.asked(r)
        releases.release(r)
        delayed.single()()
        assertTrue(r.destroyed)
    }

    @Test
    fun withoutACheckOrOnceAnsweredItIsDestroyedAtOnce() {
        val unasked = Android13Recognizer(mainQueue)
        releases.release(unasked)
        assertTrue(unasked.destroyed)

        val answered = Android13Recognizer(mainQueue)
        releases.asked(answered)
        releases.answered(answered)
        assertFalse(answered.destroyed)
        releases.release(answered)
        assertTrue(answered.destroyed)
        assertTrue(delayed.isEmpty())
    }
}
