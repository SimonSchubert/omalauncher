package dev.omalauncher.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestDocIdsTest {
    @Test fun pathsRoundTrip() {
        for (path in listOf("/", "/root", "/root/My Project", "/root/.git/HEAD", "/tmp/ü file.txt")) {
            assertEquals(path, GuestDocIds.decode(GuestDocIds.encode(path)))
        }
    }

    @Test fun idsAreUriSafeAndUnique() {
        val ids = listOf("/root/a", "/root/a/b", "/root/ä").map(GuestDocIds::encode)
        assertEquals(ids.toSet().size, ids.size)
        for (id in ids) {
            assert(id.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        }
    }

    @Test fun invalidOrRelativeIdsAreRejected() {
        assertNull(GuestDocIds.decode("not base64??"))
        assertNull(GuestDocIds.decode(GuestDocIds.encode("relative")))
        assertNull(GuestDocIds.decode(GuestDocIds.encode("/a\u0000b")))
    }
}
