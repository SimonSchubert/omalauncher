package dev.omalauncher.pp.ui.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KnownDocsTest {
    private fun listed(
        known: KnownDocs<String>,
        dir: String,
        vararg names: String,
        changes: Int = 0,
    ) {
        val version = known.version(changes)
        known.keepListing(version, dir, names.associate { n -> (if (dir.isEmpty()) n else "$dir/$n").let { it to "doc:$it" } })
    }

    @Test fun aListedEntryIsFoundWithoutWalking() {
        val known = KnownDocs<String>()
        listed(known, "", "Camera", "Music")
        listed(known, "Camera", "2026", "a.jpg")
        assertEquals("doc:Camera", known.get("Camera", 0))
        assertEquals("doc:Camera/2026", known.get("Camera/2026", 0))
        assertNull(known.get("Camera/2025", 0))
    }

    @Test fun aNewGrantForgetsEverything() {
        val known = KnownDocs<String>()
        listed(known, "", "Camera")
        assertNull(known.get("Camera", 1))
    }

    @Test fun clearingForgetsAndDropsAListingThatStartedBefore() {
        val known = KnownDocs<String>()
        listed(known, "", "Camera")
        val before = known.version(0)
        known.clear()
        assertNull(known.get("Camera", 0))
        known.keepListing(before, "", mapOf("Camera" to "stale"))
        known.keep(before, "Camera", "stale")
        assertNull(known.get("Camera", 0))
    }

    @Test fun listingAFolderAgainDropsWhatLeftIt() {
        val known = KnownDocs<String>()
        listed(known, "Camera", "old", "kept")
        listed(known, "Camera/old", "x")
        listed(known, "Camera", "kept", "new")
        assertNull(known.get("Camera/old", 0))
        assertNull(known.get("Camera/old/x", 0))
        assertEquals("doc:Camera/kept", known.get("Camera/kept", 0))
        assertEquals("doc:Camera/new", known.get("Camera/new", 0))
    }

    @Test fun aSiblingWithTheSamePrefixStays() {
        val known = KnownDocs<String>()
        listed(known, "", "Camera", "Camera 2")
        listed(known, "Camera 2", "x")
        listed(known, "Camera", "y")
        assertEquals("doc:Camera 2/x", known.get("Camera 2/x", 0))
    }
}
