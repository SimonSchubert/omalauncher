package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PacmanDatabaseTest {
    @get:Rule val temp = TemporaryFolder()

    private val fs get() = File(temp.root, "arch")
    private val db get() = File(fs, "var/lib/pacman")
    private val local get() = File(db, "local")
    private val backup get() = File(temp.root, "pacman-db-v1.zip")
    private val log get() = File(fs, "var/log/pacman.log")
    private val recovery get() = PacmanDatabase(fs, backup)

    private fun seed(): File {
        local.mkdirs()
        File(local, "ALPM_DB_VERSION").writeText("9\n")
        log.parentFile?.mkdirs()
        log.writeText("[2026-01-01] [ALPM] installed pacman (7.1.0-1)\n")
        val pkg = File(local, "pacman-7.1.0-1").apply { mkdir() }
        File(pkg, "desc").writeText("%NAME%\npacman\n\n%VERSION%\n7.1.0-1\n")
        File(pkg, "files").writeText("%FILES%\nusr/bin/pacman\n")
        File(pkg, "mtree").writeBytes(byteArrayOf(1, 2, 3))
        return pkg
    }

    @Test fun restoresWipedDatabaseWithoutRequiringGuestCommands() {
        val pkg = seed()
        val group = File(local, "base-3-3").apply { mkdir() }
        File(group, "desc").writeText("%NAME%\nbase\n")
        File(group, "files").writeText("")
        val database = recovery
        database.snapshot()
        assertTrue(pkg.deleteRecursively())
        assertTrue(group.deleteRecursively())
        log.appendText("[2026-01-01] [PACMAN] Running 'pacman -Q'\n")
        database.snapshot()
        assertEquals(PacmanDatabase.Restore.Restored, recovery.restore())
        assertEquals("%FILES%\nusr/bin/pacman\n", File(pkg, "files").readText())
        assertTrue(File(pkg, "mtree").readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(PacmanDatabase.Restore.Present, recovery.restore())
    }

    @Test fun restoresMissingDirectory() {
        seed()
        recovery.snapshot()
        assertTrue(local.deleteRecursively())
        assertEquals(PacmanDatabase.Restore.Restored, recovery.restore())
    }

    @Test fun rejectsAnOutdatedSnapshot() {
        val pkg = seed()
        recovery.snapshot()
        log.appendText("[2026-01-02] [ALPM] upgraded pacman (7.1.0-1 -> 7.1.1-1)\n")
        assertTrue(pkg.deleteRecursively())
        assertEquals(PacmanDatabase.Restore.Outdated, recovery.restore())
        assertEquals(listOf("ALPM_DB_VERSION"), local.list()?.toList())
    }

    @Test fun rejectsSnapshotAfterAnInterruptedTransaction() {
        val pkg = seed()
        recovery.snapshot()
        val previous = backup.readBytes()
        log.appendText("[2026-01-02] [ALPM] transaction started\n")
        recovery.snapshot()
        assertTrue(backup.readBytes().contentEquals(previous))
        assertTrue(pkg.deleteRecursively())
        assertEquals(PacmanDatabase.Restore.Outdated, recovery.restore())
    }

    @Test fun refreshesSnapshotAfterTransaction() {
        val pkg = seed()
        val database = recovery
        database.snapshot()
        val newer = File(local, "pacman-7.1.1-1")
        assertTrue(pkg.renameTo(newer))
        val desc = File(newer, "desc")
        desc.writeText(desc.readText().replace("7.1.0-1", "7.1.1-1"))
        log.appendText("[2026-01-02] [ALPM] upgraded pacman (7.1.0-1 -> 7.1.1-1)\n")
        database.snapshot()
        assertTrue(newer.deleteRecursively())
        assertEquals(PacmanDatabase.Restore.Restored, recovery.restore())
        assertTrue(desc.isFile)
        assertFalse(pkg.exists())
    }

    @Test fun leavesPartialRecordsInPlace() {
        val pkg = seed()
        recovery.snapshot()
        assertTrue(File(pkg, "desc").delete())
        assertThrows(IllegalStateException::class.java) { recovery.restore() }
        assertTrue(File(pkg, "files").isFile)
    }

    @Test fun respectsPacmanLockAndHandlesMissingBackup() {
        val pkg = seed()
        val lock = File(db, "db.lck").apply { writeText("held") }
        recovery.snapshot()
        assertFalse(backup.exists())
        assertTrue(pkg.deleteRecursively())
        assertEquals(PacmanDatabase.Restore.Busy, recovery.restore())
        assertEquals("held", lock.readText())
        assertTrue(lock.delete())
        assertEquals(PacmanDatabase.Restore.NoBackup, recovery.restore())
        assertFalse(lock.exists())
    }
}
