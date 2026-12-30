package dev.omalauncher.linux

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPOutputStream

class PacmanRepairTest {
    @get:Rule val dir = TemporaryFolder()

    private val rootfs get() = dir.root

    private fun file(
        path: String,
        text: String = "x",
    ) = File(rootfs, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    private var dependsApart = false

    private fun repo(
        name: String,
        vararg descs: String,
    ) {
        val db = File(rootfs, "var/lib/pacman/sync/$name.db").apply { parentFile!!.mkdirs() }
        TarArchiveOutputStream(GZIPOutputStream(db.outputStream())).use { tar ->
            for ((i, desc) in descs.withIndex()) {
                val parts = if (dependsApart) desc.split("%DEPENDS%").let { mapOf("depends" to it.drop(1).joinToString("") { d -> "%DEPENDS%$d" }, "desc" to it.first()) } else mapOf("desc" to desc)
                for ((file, text) in parts) {
                    val bytes = text.toByteArray()
                    tar.putArchiveEntry(TarArchiveEntry("p$i/$file").apply { size = bytes.size.toLong() })
                    tar.write(bytes)
                    tar.closeArchiveEntry()
                }
            }
        }
    }

    private fun desc(
        name: String,
        version: String,
        depends: List<String> = emptyList(),
        provides: List<String> = emptyList(),
    ) = buildString {
        append("%FILENAME%\n$name-$version-aarch64.pkg.tar.xz\n\n%NAME%\n$name\n\n%VERSION%\n$version\n\n")
        if (depends.isNotEmpty()) append("%DEPENDS%\n${depends.joinToString("\n")}\n\n")
        if (provides.isNotEmpty()) append("%PROVIDES%\n${provides.joinToString("\n")}\n\n")
    }

    private fun cached(name: String) = file("var/cache/pacman/pkg/$name-aarch64.pkg.tar.xz")

    @Test fun unpacksWhatPacmanNeedsAndIsDownloadedButNotInstalled() = findsWhatPacmanNeeds()

    @Test fun readsArchLinuxArmsDatabasesWithDependsInAFileOfItsOwn() {
        dependsApart = true
        findsWhatPacmanNeeds()
    }

    private fun findsWhatPacmanNeeds() {
        repo(
            "core",
            desc("pacman", "7.1-4", listOf("libarchive>=3", "libcrypto.so=4-64", "bash")),
            desc("libarchive", "3.9-1", listOf("openssl", "pacman")),
            desc("openssl", "4.1-1", provides = listOf("libcrypto.so=4-64")),
            desc("bash", "5.3-2"),
            desc("vim", "9.2-1"),
        )
        listOf("pacman-7.1-4", "libarchive-3.9-1", "openssl-4.1-1", "vim-9.2-1").forEach(::cached)
        file("var/lib/pacman/local/openssl-4.1-1/desc")
        file("var/lib/pacman/local/pacman-7.1-2/desc")

        val found = PacmanRepair.downloadedForPacman(rootfs, PacmanRepair.packages(rootfs))
        assertEquals(listOf("pacman", "libarchive"), found.map { it.name })
        assertEquals("pacman-7.1-4-aarch64.pkg.tar.xz", found.first().file)
    }

    @Test fun findsPackagesAKilledUpgradeLost() {
        file("var/lib/pacman/local/ALPM_DB_VERSION")
        file("var/lib/pacman/local/tzdata-2026c-1/desc")
        file("var/lib/pacman/local/bash-5.3-1/desc")
        assertEquals(emptyList<String>(), PacmanRepair.missing(rootfs))
        PacmanRepair.expectInstalled(rootfs)
        assertEquals(emptyList<String>(), PacmanRepair.missing(rootfs))

        File(rootfs, "var/lib/pacman/local/tzdata-2026c-1").deleteRecursively()
        File(rootfs, "var/lib/pacman/local/bash-5.3-1").deleteRecursively()
        file("var/lib/pacman/local/bash-5.3-2/desc")
        file("var/lib/pacman/local/vim-runtime-9.2-1/mtree")
        PacmanRepair.expectInstalled(rootfs)
        Pacman.dropUnfinished(File(rootfs, "var/lib/pacman/local"))
        assertEquals(listOf("tzdata", "vim-runtime"), PacmanRepair.missing(rootfs).sorted())

        PacmanRepair.expect(rootfs, listOf("tzdata"))
        assertEquals(listOf("tzdata"), PacmanRepair.missing(rootfs))
        PacmanRepair.expect(rootfs, emptyList())
        assertEquals(emptyList<String>(), PacmanRepair.missing(rootfs))
    }

    @Test fun unpackingReplacesFilesButNotSettingsOrPacmansOwnMetadata() {
        val pkg = dir.newFolder("pkg")
        File(pkg, "usr/lib").mkdirs()
        File(pkg, "etc").mkdirs()
        File(pkg, "usr/lib/libalpm.so").writeText("new")
        File(pkg, "usr/lib/.Hidden").writeText("new")
        File(pkg, "etc/pacman.conf").writeText("new")
        File(pkg, ".PKGINFO").writeText("new")
        val archive = File(rootfs, "var/cache/pacman/pkg/it's.pkg.tar").apply { parentFile!!.mkdirs() }
        assertEquals(0, ProcessBuilder("tar", "-cf", archive.path, "-C", pkg.path, ".PKGINFO", "etc", "usr").start().waitFor())
        file("usr/lib/libalpm.so", "old")
        file("etc/pacman.conf", "mine")

        val unpack = ProcessBuilder("sh", "-c", PacmanRepair.unpackScript(listOf(archive.name), rootfs.path)).redirectErrorStream(true).start()
        assertEquals(unpack.inputStream.bufferedReader().readText(), 0, unpack.waitFor())
        assertEquals("new", File(rootfs, "usr/lib/libalpm.so").readText())
        assertTrue(File(rootfs, "usr/lib/.Hidden").isFile)
        assertEquals("mine", File(rootfs, "etc/pacman.conf").readText())
        assertFalse(File(rootfs, ".PKGINFO").exists())
    }
}
