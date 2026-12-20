package dev.omalauncher.pp.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.Executors

class MainThreadTest {
    @Test
    fun aCallerAlreadyThereRunsInPlace() {
        assertSame(Thread.currentThread(), runAndWait(true, { error("posted") }) { Thread.currentThread() })
    }

    @Test
    fun anotherThreadWaitsForTheResult() {
        val there = Executors.newSingleThreadExecutor { Thread(it, "there") }
        try {
            var done = false
            val ranOn =
                runAndWait(false, there::execute) {
                    Thread.sleep(50)
                    done = true
                    Thread.currentThread().name
                }
            assertEquals("there", ranOn)
            assertEquals(true, done)
        } finally {
            there.shutdown()
        }
    }

    @Test
    fun aFailureReachesTheCallerAsItWas() {
        val failure = IllegalStateException("broken")
        assertSame(failure, assertThrows(IllegalStateException::class.java) { runAndWait(false, Runnable::run) { throw failure } })
    }
}
