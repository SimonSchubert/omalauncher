package dev.omalauncher.pp.apps

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchedTest {
    @Test fun iconsThatLandTogetherAreWrittenOnce() =
        runBlocking {
            val writes = mutableListOf<Map<String, Int>>()
            val batched = Batched<String, Int>(this, 20) { writes += it }
            batched.put("a", 1)
            batched.put("b", 2)
            yield()
            assertEquals(emptyList<Map<String, Int>>(), writes)
            delay(100)
            assertEquals(listOf(mapOf("a" to 1, "b" to 2)), writes)
            batched.put("c", 3)
            delay(100)
            assertEquals(listOf(mapOf("a" to 1, "b" to 2), mapOf("c" to 3)), writes)
        }

    @Test fun anUrgentIconTakesTheWaitingOnesWithIt() =
        runBlocking {
            val writes = mutableListOf<Map<String, Int>>()
            val batched = Batched<String, Int>(this, 20) { writes += it }
            batched.put("a", 1)
            batched.put("home", 2, now = true)
            assertEquals(listOf(mapOf("a" to 1, "home" to 2)), writes)
            delay(100)
            assertEquals(1, writes.size)
        }

    @Test fun flushingDeliversWhatWaitsAndNothingTwice() =
        runBlocking {
            val writes = mutableListOf<Map<String, Int>>()
            val batched = Batched<String, Int>(this, 20) { writes += it }
            batched.put("a", 1)
            batched.put("a", 2)
            batched.flush()
            batched.flush()
            delay(100)
            assertEquals(listOf(mapOf("a" to 2)), writes)
        }
}
