package dev.omalauncher.pp.ui.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class FacesByFamilyTest {
    private val asked = ArrayList<String>()

    @Test fun anAnsweredLookupIsKeptForTheSession() =
        runBlocking {
            val faces =
                FacesByFamily(this, Dispatchers.Unconfined) { family ->
                    asked += family
                    FacesByFamily.Loaded("fonts of $family", answered = true)
                }
            assertEquals("fonts of Mono", faces.get("Mono"))
            assertEquals("fonts of Mono", faces.get("Mono"))
            assertEquals(listOf("Mono"), asked)
        }

    @Test fun anAnsweredFallbackIsKeptForTheSessionToo() =
        runBlocking {
            val faces =
                FacesByFamily(this, Dispatchers.Unconfined) { family ->
                    asked += family
                    FacesByFamily.Loaded("fallback", answered = true)
                }
            faces.get("Mono")
            faces.get("Mono")
            assertEquals(listOf("Mono"), asked)
        }

    @Test fun aLookupThatCouldNotRunIsTriedAgainOnTheNextOpen() =
        runBlocking {
            var linuxReady = false
            val faces =
                FacesByFamily(this, Dispatchers.Unconfined) { family ->
                    asked += family
                    if (linuxReady) FacesByFamily.Loaded("fonts of $family", answered = true) else FacesByFamily.Loaded("fallback", answered = false)
                }
            assertEquals("fallback", faces.get("Mono"))
            assertEquals("fallback", faces.get("Mono"))
            linuxReady = true
            assertEquals("fonts of Mono", faces.get("Mono"))
            assertEquals("fonts of Mono", faces.get("Mono"))
            assertEquals(listOf("Mono", "Mono", "Mono"), asked)
        }

    @Test fun anotherFamilyIsLookedUpAgain() =
        runBlocking {
            val faces =
                FacesByFamily(this, Dispatchers.Unconfined) { family ->
                    asked += family
                    FacesByFamily.Loaded(family, answered = true)
                }
            faces.get("Mono")
            faces.get("Hack")
            assertEquals(listOf("Mono", "Hack"), asked)
        }
}
