package dev.omalauncher.ui.files

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths

class ArchiveTest {
    @get:Rule val dir = TemporaryFolder()

    private val outsideFile by lazy { dir.newFile("secret.txt").apply { writeText("secret") } }

    private val root by lazy {
        val project = dir.newFolder("project")
        File(project, ".git").mkdirs()
        File(project, ".git/HEAD").writeText("ref: refs/heads/main\n")
        File(project, "src").mkdirs()
        File(project, "src/Main.kt").writeText("fun main() {}\n")
        File(project, ".hidden").writeText("hidden")
        File(project, "empty").mkdir()
        File(project, "run.sh").apply {
            writeText("#!/bin/sh\n")
            setExecutable(true)
        }
        Files.createSymbolicLink(File(project, "link.txt").toPath(), Paths.get("src/Main.kt"))
        Files.createSymbolicLink(File(project, "loop").toPath(), Paths.get("."))
        Files.createSymbolicLink(File(project, "outside").toPath(), outsideFile.toPath())
        project
    }

    private fun bytes(format: ArchiveFormat): ByteArray {
        val out = ByteArrayOutputStream()
        ArchiveWriter.write(format, archiveNode(root)!!, out)
        return out.toByteArray()
    }

    private fun zipEntries(data: ByteArray): Map<String, Pair<ZipArchiveEntry, ByteArray>> {
        val entries = LinkedHashMap<String, Pair<ZipArchiveEntry, ByteArray>>()
        val file = dir.newFile()
        file.writeBytes(data)
        ZipFile(file).use { zip ->
            for (entry in zip.entries) {
                entries[entry.name] = entry to zip.getInputStream(entry).use { it.readBytes() }
            }
        }
        return entries
    }

    private fun tarEntries(data: ByteArray): Map<String, Pair<TarArchiveEntry, ByteArray>> {
        val entries = LinkedHashMap<String, Pair<TarArchiveEntry, ByteArray>>()
        TarArchiveInputStream(ByteArrayInputStream(data)).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                entries[entry.name] = entry to tar.readBytes()
            }
        }
        return entries
    }

    @Test fun zipIncludesHiddenGitAndEmptyFolders() {
        val entries = zipEntries(bytes(ArchiveFormat.Zip))
        assertEquals("ref: refs/heads/main\n", entries.getValue("project/.git/HEAD").second.toString(Charsets.UTF_8))
        assertTrue("project/.git/HEAD" in entries)
        assertTrue("project/.git/" in entries)
        assertTrue("project/.hidden" in entries)
        assertTrue("project/empty/" in entries)
        assertTrue("project/src/Main.kt" in entries)
        assertTrue(entries.keys.all { it == "project/" || it.startsWith("project/") })
        assertEquals("fun main() {}\n", entries.getValue("project/src/Main.kt").second.toString(Charsets.UTF_8))
    }

    @Test fun zipKeepsLinksAndModesWithoutFollowingLoops() {
        val entries = zipEntries(bytes(ArchiveFormat.Zip))
        val link = entries.getValue("project/link.txt")
        assertEquals("src/Main.kt", link.second.toString(Charsets.UTF_8))
        assertEquals(0xA000, (link.first.unixMode and 0xF000))
        val loop = entries.getValue("project/loop")
        assertEquals(".", loop.second.toString(Charsets.UTF_8))
        val outside = entries.getValue("project/outside")
        assertEquals(outsideFile.path, outside.second.toString(Charsets.UTF_8))
        assertTrue((entries.getValue("project/run.sh").first.unixMode and 0x40) != 0)
        assertTrue("project/secret.txt" !in entries)
        assertTrue("project/src/Main.kt/src" !in entries)
    }

    @Test fun tarIncludesHiddenGitAndEmptyFolders() {
        val entries = tarEntries(bytes(ArchiveFormat.Tar))
        assertEquals("ref: refs/heads/main\n", entries.getValue("project/.git/HEAD").second.toString(Charsets.UTF_8))
        assertTrue("project/.git/" in entries)
        assertTrue("project/.hidden" in entries)
        assertTrue("project/empty/" in entries)
        assertEquals("fun main() {}\n", entries.getValue("project/src/Main.kt").second.toString(Charsets.UTF_8))
        assertTrue(entries.getValue("project/.git/").first.isDirectory)
        assertTrue((entries.getValue("project/run.sh").first.mode and 0x40) != 0)
        assertTrue((entries.getValue("project/run.sh").first.mode and 0xF000) == 0)
    }

    @Test fun tarKeepsLinksWithoutFollowingLoops() {
        val entries = tarEntries(bytes(ArchiveFormat.Tar))
        val link = entries.getValue("project/link.txt").first
        assertTrue(link.isSymbolicLink)
        assertEquals("src/Main.kt", link.linkName)
        assertTrue(entries.getValue("project/loop").first.isSymbolicLink)
        assertEquals(".", entries.getValue("project/loop").first.linkName)
        val outside = entries.getValue("project/outside").first
        assertTrue(outside.isSymbolicLink)
        assertTrue(outside.linkName.endsWith("secret.txt"))
        assertTrue("project/secret.txt" !in entries)
    }

    @Test fun binaryFilesAreExact() {
        val data = ByteArray(256) { it.toByte() }
        File(root, "blob.bin").writeBytes(data)
        assertArrayEquals(data, zipEntries(bytes(ArchiveFormat.Zip)).getValue("project/blob.bin").second)
        assertArrayEquals(data, tarEntries(bytes(ArchiveFormat.Tar)).getValue("project/blob.bin").second)
    }

    @Test fun longAndUnicodeNamesSurvive() {
        val name = "ü-${"x".repeat(120)}.txt"
        File(root, name).writeText("yes")
        val zip = zipEntries(bytes(ArchiveFormat.Zip))
        assertEquals("yes", zip.getValue("project/$name").second.toString(Charsets.UTF_8))
        val tar = tarEntries(bytes(ArchiveFormat.Tar))
        assertEquals("yes", tar.getValue("project/$name").second.toString(Charsets.UTF_8))
    }

    @Test fun invalidRootNameIsRefused() {
        val node = ArchiveNode("bad/name", directory = true)
        assertThrows(IOException::class.java) { ArchiveWriter.write(ArchiveFormat.Zip, node, ByteArrayOutputStream()) }
        assertThrows(IOException::class.java) { ArchiveWriter.write(ArchiveFormat.Tar, node, ByteArrayOutputStream()) }
    }

    @Test fun missingRootIsNotAnArchiveNode() {
        val missing = File(dir.root, "missing")
        assertNull(archiveNode(missing))
    }
}
