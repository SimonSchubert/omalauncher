package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneBridgeTest {
    @Test fun allowsTheFirstCallAndDeniesAnEarlyRepeat() {
        val calls = HashMap<String, Long>()
        assertTrue(allowedCall(calls, "location", 2_000L, 1_000L))
        assertFalse(allowedCall(calls, "location", 2_000L, 2_000L))
        assertFalse(allowedCall(calls, "location", 2_000L, 2_999L))
        assertTrue(allowedCall(calls, "location", 2_000L, 3_000L))
    }

    @Test fun eachKeyIsRateLimitedOnItsOwn() {
        val calls = HashMap<String, Long>()
        assertTrue(allowedCall(calls, "link:alice", 500L, 1_000L))
        assertTrue(allowedCall(calls, "link:bob", 500L, 1_000L))
        assertFalse(allowedCall(calls, "link:alice", 500L, 1_200L))
        assertTrue(allowedCall(calls, "link:bob", 500L, 1_600L))
    }

    @Test fun aDeniedCallDoesNotResetTheClock() {
        val calls = HashMap<String, Long>()
        assertTrue(allowedCall(calls, "calendar", 2_000L, 1_000L))
        assertFalse(allowedCall(calls, "calendar", 2_000L, 1_500L))
        assertFalse(allowedCall(calls, "calendar", 2_000L, 2_900L))
        assertTrue(allowedCall(calls, "calendar", 2_000L, 3_000L))
    }

    @Test fun cappedCallMapDropsTheLeastRecentlyUsedKeyFirst() {
        val calls = cappedCallMap()
        repeat(MAX_LAST_CALL_KEYS) { allowedCall(calls, "link:$it", 0L, it.toLong()) }
        assertEquals(MAX_LAST_CALL_KEYS, calls.size)
        assertTrue(allowedCall(calls, "link:new", 0L, MAX_LAST_CALL_KEYS.toLong()))
        assertEquals(MAX_LAST_CALL_KEYS, calls.size)
        assertFalse(calls.containsKey("link:0"))
        assertTrue(calls.containsKey("link:new"))
    }

    @Test fun cappedCallMapNeverGrowsPastItsCapNoMatterHowManyDistinctKeysFlood() {
        val calls = cappedCallMap()
        repeat(MAX_LAST_CALL_KEYS * 50) { allowedCall(calls, "link:$it", 0L, it.toLong()) }
        assertEquals(MAX_LAST_CALL_KEYS, calls.size)
    }
}
