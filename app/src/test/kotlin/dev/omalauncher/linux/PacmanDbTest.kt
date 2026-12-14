package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class PacmanDbTest {
    @get:Rule val dir = TemporaryFolder()

    private val local by lazy { dir.newFolder("local") }

    private fun entry(
        name: String,
        vararg files: String,
    ) = File(local, name).also { e ->
        e.mkdirs()
        files.forEach { File(e, it).writeText("x") }
    }

    @Test
    fun dropsAnEntryAKilledInstallLeftWithOnlyMtree() {
        val npm = entry("npm-12.2.1-1", "mtree")
        val node = entry("nodejs-26.13.0-1", "desc", "files", "mtree")

        assertEquals(listOf("npm-12.2.1-1"), Pacman.dropUnfinished(local))
        assertFalse(npm.exists())
        assertTrue(File(node, "desc").isFile)
    }

    @Test
    fun dropsAnEmptyEntry() {
        entry("glibc-2.42-1")

        assertEquals(listOf("glibc-2.42-1"), Pacman.dropUnfinished(local))
    }

    @Test
    fun keepsCompleteEntriesAndTheAlpmDbVersionFile() {
        entry("bash-5.3-1", "desc", "files", "mtree")
        // pacman's own marker of the database format sits beside the entries.
        File(local, "ALPM_DB_VERSION").writeText("9")

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(File(local, "bash-5.3-1/desc").isFile)
        assertTrue(File(local, "ALPM_DB_VERSION").isFile)
    }

    @Test
    fun noDatabaseYet() {
        assertEquals(emptyList<String>(), Pacman.dropUnfinished(File(dir.root, "missing")))
    }

    @Test
    fun keepsAnEntryWhoseDescIsAValidLink() {
        val bash = entry("bash-5.3-1", "files", "mtree")
        File(bash, "real-desc").writeText("x")
        Files.createSymbolicLink(File(bash, "desc").toPath(), File("real-desc").toPath())

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(File(bash, "desc").isFile)
    }

    @Test
    fun aDanglingDescAbortsAndDeletesNothing() {
        val npm = entry("npm-12.2.1-1", "mtree")
        val bash = entry("bash-5.3-1", "files", "mtree")
        Files.createSymbolicLink(File(bash, "desc").toPath(), File("absent-desc").toPath())

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(npm.exists())
        assertTrue(Files.isSymbolicLink(File(bash, "desc").toPath()))
    }

    @Test
    fun aDescThatIsNotAFileAbortsAndDeletesNothing() {
        val npm = entry("npm-12.2.1-1", "mtree")
        val bash = entry("bash-5.3-1", "files", "mtree")
        File(bash, "desc").mkdirs()

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(npm.exists())
        assertTrue(File(bash, "desc").isDirectory)
    }

    @Test
    fun moreCandidatesThanTheLimitAbortAndDeleteNothing() {
        val names = (1..Pacman.MAX_DROPPED + 1).map { entry("pkg-$it-1-1", "mtree").name }

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(names.all { File(local, it).exists() })
    }

    @Test
    fun atTheLimitCandidatesAreStillDropped() {
        val names = (1..Pacman.MAX_DROPPED).map { entry("pkg-$it-1-1", "mtree").name }

        assertEquals(names.sorted(), Pacman.dropUnfinished(local))
        assertTrue(names.none { File(local, it).exists() })
    }

    @Test
    fun everyDescVanishingAtOnceAbortsAndDeletesNothing() {
        val pkgs = (1..25).map { entry("pkg-$it-1-1", "desc", "files", "mtree") }
        pkgs.forEach { File(it, "desc").delete() }

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(pkgs.all { it.exists() && File(it, "files").isFile })
    }

    @Test
    fun aFewDescsVanishingWithinTheLimitStillAbort() {
        val partial = (1..3).map { entry("pkg-$it-1-1", "desc", "files", "mtree") }
        val intact = entry("bash-5.3-1", "desc", "files", "mtree")
        partial.forEach { File(it, "desc").delete() }

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(partial.all { it.exists() })
        assertTrue(File(intact, "desc").isFile)
    }

    @Test
    fun anUnreadableDescIsKeptNotDropped() {
        val bash = entry("bash-5.3-1", "desc", "files", "mtree")
        File(bash, "desc").setReadable(false)

        assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
        assertTrue(File(bash, "desc").isFile)
        File(bash, "desc").setReadable(true)
    }

    @Test
    fun aLockedDbLockAbortsAndDeletesNothing() {
        val npm = entry("npm-12.2.1-1", "mtree")
        val lockFile = File(dir.root, "db.lck")
        java.io.RandomAccessFile(lockFile, "rw").use { raf ->
            raf.channel.tryLock().use {
                assertEquals(emptyList<String>(), Pacman.dropUnfinished(local))
                assertTrue(npm.exists())
            }
        }
        assertEquals(listOf("npm-12.2.1-1"), Pacman.dropUnfinished(local))
        assertFalse(npm.exists())
        assertFalse(lockFile.exists())
    }

    private fun desc(
        name: String,
        version: String,
        installed: Long,
        reason: Int? = null,
    ) {
        val fields = listOf("NAME" to name, "VERSION" to version, "DESC" to "about $name", "INSTALLDATE" to "$installed") + listOfNotNull(reason?.let { "REASON" to "$it" })
        File(entry("$name-$version"), "desc").writeText(fields.joinToString("\n") { (k, v) -> "%$k%\n$v\n" })
    }

    @Test
    fun aPackageWithTwoEntriesIsListedOnceInItsNewestVersion() {
        desc("whois", "5.6.6-1", installed = 200)
        desc("whois", "5.6.5-1", installed = 100)
        desc("btop", "1.4.8-1", installed = 100)
        desc("zlib", "1.3-1", installed = 100, reason = 1)

        assertEquals(listOf("btop 1.4.8-1", "whois 5.6.6-1"), Pacman.installedIn(local).map { "${it.name} ${it.version}" })
    }
}
