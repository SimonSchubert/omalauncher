package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.createTempDirectory

class SystemUpdatesTest {
    /** A check killed mid-sync leaves its lock; the next one clears it rather than failing on it until Linux restarts (#322). */
    @Test fun checkClearsALockNoPacmanHolds() {
        val dir = createTempDirectory("updates").toFile()
        val db = createTempDirectory("fake-db").toFile()
        val fakeLocal =
            File(db, "local").apply {
                mkdirs()
                File(this, "bash-5.3-1").apply {
                    mkdirs()
                    File(this, "desc").writeText("%NAME%\nbash\n%VERSION%\n5.3-1\n")
                }
                File(this, "SENTINEL").writeText("keep")
            }
        val t = File(dir, "omalauncher-updates")
        val bin = File(dir, "bin").apply { mkdirs() }
        // pacman as it behaves: -Sy fails on a lock, otherwise takes and drops it.
        File(bin, "pacman").apply {
            writeText(
                """
                #!/bin/sh
                case "${'$'}1" in
                  -Sy) [ -e "$t/db.lck" ] && exit 1; exit 0 ;;
                  -Qu) echo 'bash 5.3-1 -> 5.3-2' ;;
                esac
                """.trimIndent(),
            )
            setExecutable(true)
        }
        val pgrep = File(bin, "pgrep").apply { writeText(""); setExecutable(true) }
        fun check(): String {
            val script =
                SystemUpdates.CHECK_SCRIPT
                    .replace("/tmp/omalauncher-updates", t.path)
                    .replace("/var/lib/pacman/local", fakeLocal.path)
            val process = ProcessBuilder("sh", "-c", script).redirectErrorStream(true)
            process.environment()["PATH"] = "${bin.path}:${System.getenv("PATH")}"
            return process.start().inputStream.bufferedReader().use { it.readText() }
        }
        fun fakeLocalIntact() {
            assertTrue("fake database was modified", File(fakeLocal, "SENTINEL").isFile)
            assertTrue("fake database entry was modified", File(fakeLocal, "bash-5.3-1/desc").isFile)
        }

        t.mkdirs()
        File(t, "db.lck").writeText("")
        pgrep.writeText("#!/bin/sh\nexit 1\n")
        assertTrue(check().startsWith("#pacman\nbash 5.3-1 -> 5.3-2\n"))
        fakeLocalIntact()
        assertTrue("check did not copy the fake database", File(t, "local/bash-5.3-1/desc").isFile)
        assertFalse("copy is a link", Files.isSymbolicLink(File(t, "local").toPath()))
        assertTrue("stale lock left", !File(t, "db.lck").exists())

        // A pacman that's running may hold it: that lock stays.
        File(t, "db.lck").writeText("")
        pgrep.writeText("#!/bin/sh\nexit 0\n")
        assertEquals("#pacman-error\n#mise\n", check().substringBefore("{"))
        fakeLocalIntact()
        assertTrue("a held lock went", File(t, "db.lck").exists())

        deleteTreeNoFollow(dir)
        assertFalse(dir.exists())
        fakeLocalIntact()
        deleteTreeNoFollow(db)
        assertFalse(db.exists())
    }

    private fun deleteTreeNoFollow(root: File) {
        if (!Files.exists(root.toPath(), LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(
            root.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(
                    file: Path,
                    exc: IOException,
                ): FileVisitResult {
                    if (!Files.isSymbolicLink(file)) throw exc
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(
                    dir: Path,
                    exc: IOException?,
                ): FileVisitResult {
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }
}
