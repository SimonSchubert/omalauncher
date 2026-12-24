package dev.omalauncher.voice

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowsAllTest {
    @Test fun theLauncherAsksUntilToldNotTo() {
        assertFalse(allowsAll(null, unlessTold = false))
        assertFalse(allowsAll(JSONObject("""{"approveAll":false}"""), unlessTold = false))
        assertTrue(allowsAll(JSONObject("""{"approveAll":true}"""), unlessTold = false))
    }

    @Test fun omaracleAllowsUntilToldToAsk() {
        assertTrue(allowsAll(null, unlessTold = true))
        assertTrue("what 1.0.0 saved for everyone", allowsAll(JSONObject("""{"approveAll":false}"""), unlessTold = true))
        assertFalse(allowsAll(JSONObject("""{"approveAll":false,"asksFirst":true}"""), unlessTold = true))
    }

    @Test fun whatTheUserPickedIsKept() {
        for (unlessTold in listOf(true, false)) {
            assertFalse(allowsAll(JSONObject("""{"approveAll":false,"asksFirst":true}"""), unlessTold))
            assertTrue(allowsAll(JSONObject("""{"approveAll":true,"asksFirst":false}"""), unlessTold))
        }
    }
}
