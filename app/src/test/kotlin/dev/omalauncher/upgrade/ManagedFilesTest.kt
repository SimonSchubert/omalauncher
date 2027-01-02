package dev.omalauncher.upgrade

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ManagedFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base get() = tmp.root
    private val files get() = ManagedFiles(base, File(base, "managed.json"))

    private fun seeded(
        name: String,
        text: String,
    ) = Managed.text(File(base, name), Policy.Seeded) { text }

    private fun owned(
        name: String,
        text: String,
    ) = Managed.text(File(base, name), Policy.Owned) { text }

    private fun read(name: String) = File(base, name).readText()

    @Test fun writesNewFiles() {
        files.sync(listOf(seeded("a.conf", "v1"), owned("bin/shim", "#!/bin/sh")))
        assertEquals("v1", read("a.conf"))
        assertEquals("#!/bin/sh", read("bin/shim"))
    }

    @Test fun updatesUneditedDefaults() {
        files.sync(listOf(seeded("a.conf", "v1")))
        files.sync(listOf(seeded("a.conf", "v2")))
        assertEquals("v2", read("a.conf"))
    }

    @Test fun keepsEditedDefaults() {
        files.sync(listOf(seeded("a.conf", "v1")))
        File(base, "a.conf").writeText("mine")
        files.sync(listOf(seeded("a.conf", "v2")))
        assertEquals("mine", read("a.conf"))
        files.sync(listOf(seeded("a.conf", "v3")))
        assertEquals("mine", read("a.conf"))
    }

    @Test fun neverAdoptsFilesThatWereThereFirst() {
        File(base, "a.conf").writeText("theirs")
        files.sync(listOf(seeded("a.conf", "v1")))
        files.sync(listOf(seeded("a.conf", "v2")))
        assertEquals("theirs", read("a.conf"))
    }

    @Test fun doesNotBringBackDeletedDefaults() {
        files.sync(listOf(seeded("a.conf", "v1")))
        File(base, "a.conf").delete()
        files.sync(listOf(seeded("a.conf", "v2")))
        assertFalse(File(base, "a.conf").exists())
    }

    @Test fun alwaysRewritesOwnedFiles() {
        files.sync(listOf(owned("shim", "v1")))
        File(base, "shim").writeText("broken")
        files.sync(listOf(owned("shim", "v2")))
        assertEquals("v2", read("shim"))
    }

    @Test fun removesDroppedFilesUnlessEdited() {
        files.sync(listOf(seeded("old.desktop", "x"), seeded("edited.desktop", "y"), seeded("kept.desktop", "z")))
        File(base, "edited.desktop").writeText("mine")
        files.sync(listOf(seeded("kept.desktop", "z")))
        assertFalse(File(base, "old.desktop").exists())
        assertEquals("mine", read("edited.desktop"))
        assertEquals("z", read("kept.desktop"))
    }

    @Test fun forgetAllStartsOver() {
        files.sync(listOf(seeded("a.conf", "v1")))
        files.forgetAll()
        File(base, "a.conf").delete()
        files.sync(listOf(seeded("a.conf", "v2")))
        assertEquals("v2", read("a.conf"))
    }

    @Test fun executableFlag() {
        files.sync(listOf(Managed.text(File(base, "run"), Policy.Owned, executable = true) { "#!/bin/sh" }))
        assertTrue(File(base, "run").canExecute())
    }

    @Test fun aFailedWriteRemovesNothingAndRetries() {
        files.sync(listOf(seeded("a.conf", "v1"), seeded("b.conf", "x")))
        val broken = Managed(File(base, "a.conf"), Policy.Seeded) { error("asset missing") }
        files.sync(listOf(broken))
        assertEquals("x", read("b.conf"))
        files.sync(listOf(seeded("a.conf", "v2")))
        assertEquals("v2", read("a.conf"))
        assertFalse(File(base, "b.conf").exists())
    }

    @Test fun sameStampSkipsUnchangedFilesAndRestoresEditedOwned() {
        val cached = ManagedFiles(base, File(base, "managed.json"), File(base, "managed.cache"))
        var reads = 0
        fun tracked(
            name: String,
            policy: Policy,
            text: String,
        ) = Managed(File(base, name), policy) {
            reads++
            text.toByteArray()
        }

        cached.sync(listOf(tracked("a.conf", Policy.Seeded, "v1"), tracked("shim", Policy.Owned, "o1")), stamp = "1-100")
        assertEquals(2, reads)

        reads = 0
        cached.sync(listOf(tracked("a.conf", Policy.Seeded, "v1"), tracked("shim", Policy.Owned, "o1")), stamp = "1-100")
        assertEquals(0, reads)

        File(base, "a.conf").writeText("mine")
        File(base, "shim").writeText("broken")
        cached.sync(listOf(tracked("a.conf", Policy.Seeded, "v1"), tracked("shim", Policy.Owned, "o1")), stamp = "1-100")
        assertEquals(1, reads)
        assertEquals("mine", read("a.conf"))
        assertEquals("o1", read("shim"))

        reads = 0
        File(base, "shim").delete()
        cached.sync(listOf(tracked("a.conf", Policy.Seeded, "v1"), tracked("shim", Policy.Owned, "o1")), stamp = "1-100")
        assertEquals(1, reads)
        assertEquals("o1", read("shim"))

        reads = 0
        cached.sync(listOf(tracked("a.conf", Policy.Seeded, "v2"), tracked("shim", Policy.Owned, "o2")), stamp = "2-200")
        assertEquals(1, reads)
        assertEquals("mine", read("a.conf"))
        assertEquals("o2", read("shim"))
    }

    @Test fun manifestChangeInvalidatesCache() {
        val manifest = File(base, "managed.json")
        val cached = ManagedFiles(base, manifest, File(base, "managed.cache"))
        cached.sync(listOf(seeded("a.conf", "v1"), owned("shim", "o1")), stamp = "1-100")
        manifest.writeText("{}")
        var reads = 0
        cached.sync(
            listOf(
                Managed(File(base, "a.conf"), Policy.Seeded) {
                    reads++
                    "v2".toByteArray()
                },
                Managed(File(base, "shim"), Policy.Owned) {
                    reads++
                    "o2".toByteArray()
                },
            ),
            stamp = "1-100",
        )
        assertEquals(1, reads)
        assertEquals("v1", read("a.conf"))
        assertEquals("o2", read("shim"))
    }

    @Test fun cacheRestoresOwnedSpoofedMtimeAndSymlink() {
        val cached = ManagedFiles(base, File(base, "managed.json"), File(base, "managed.cache"))
        val shim = File(base, "shim")
        var reads = 0
        fun desired() =
            listOf(
                Managed(shim, Policy.Owned, executable = true) {
                    reads++
                    "safe".toByteArray()
                },
            )

        cached.sync(desired(), stamp = "1-100")
        assertEquals(1, reads)

        reads = 0
        val mtime = shim.lastModified()
        shim.writeText("evil")
        shim.setLastModified(mtime)
        cached.sync(desired(), stamp = "1-100")
        assertEquals(1, reads)
        assertEquals("safe", read("shim"))

        reads = 0
        val target = File(base, "outside").apply { writeText("safe") }
        shim.delete()
        Files.createSymbolicLink(shim.toPath(), target.toPath())
        cached.sync(desired(), stamp = "1-100")
        assertEquals(1, reads)
        assertFalse(Files.isSymbolicLink(shim.toPath()))
        assertEquals("safe", read("shim"))

        reads = 0
        shim.setExecutable(false)
        cached.sync(desired(), stamp = "1-100")
        assertEquals(1, reads)
        assertTrue(shim.canExecute())
    }
}
