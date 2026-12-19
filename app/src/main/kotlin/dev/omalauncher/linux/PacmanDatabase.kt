package dev.omalauncher.linux

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

internal class PacmanDatabase(
    rootfs: File,
    private val backup: File,
) {
    private val db = File(rootfs, "var/lib/pacman")
    private val local = File(db, "local")
    private val log = File(rootfs, "var/log/pacman.log")

    enum class Restore { Restored, Present, NoBackup, Outdated, Busy }

    fun snapshot() {
        if (!db.isDirectory) return
        withLock {
            val files = records(local) ?: return@withLock
            val stamp = transactionStamp() ?: return@withLock
            if (backup.isFile && stamp == runCatching { backupStamp() }.getOrNull()) return@withLock
            val temp = Files.createTempFile(backup.parentFile!!.toPath(), ".pacman-db-", ".zip")
            try {
                temp.toFile().outputStream().use { output ->
                    ZipOutputStream(output.buffered()).use { zip ->
                        zip.putNextEntry(ZipEntry(STAMP))
                        zip.write(stamp.toByteArray())
                        for (file in files) {
                            zip.putNextEntry(ZipEntry(file.relativeTo(local).invariantSeparatorsPath))
                            file.inputStream().use { it.copyTo(zip) }
                        }
                        zip.finish()
                        zip.flush()
                        output.fd.sync()
                    }
                }
                Files.move(temp, backup.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }

    @OptIn(ExperimentalPathApi::class)
    fun restore(): Restore =
        withLock {
            if (records(local) != null) return@withLock Restore.Present
            check(
                !Files.exists(local.toPath(), NOFOLLOW_LINKS) ||
                    Files.isDirectory(local.toPath(), NOFOLLOW_LINKS) &&
                    requireNotNull(local.listFiles()).all { it.name == VERSION && Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) },
            )
            if (!backup.isFile) return@withLock Restore.NoBackup
            if (backupStamp() != transactionStamp()) return@withLock Restore.Outdated
            val temp = Files.createTempDirectory(db.toPath(), ".restore-").toFile()
            try {
                val restored = File(temp, "local").apply { mkdir() }
                unpack(restored)
                check(records(restored) != null)
                val previous = File(temp, "previous")
                if (local.exists()) Files.move(local.toPath(), previous.toPath(), ATOMIC_MOVE)
                try {
                    Files.move(restored.toPath(), local.toPath(), ATOMIC_MOVE)
                } catch (e: Exception) {
                    if (previous.exists()) Files.move(previous.toPath(), local.toPath(), ATOMIC_MOVE)
                    throw e
                }
                Restore.Restored
            } finally {
                temp.toPath().deleteRecursively()
            }
        } ?: Restore.Busy

    fun forget() {
        Files.deleteIfExists(backup.toPath())
    }

    private fun records(directory: File): List<File>? {
        if (!Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS)) return null
        val entries = directory.listFiles() ?: return null
        val version = entries.firstOrNull { it.name == VERSION && Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) && it.length() > 0 } ?: return null
        val packages = entries.filter { it != version }
        if (packages.none { it.name.substringBeforeLast('-').substringBeforeLast('-') == "pacman" }) return null
        val files = mutableListOf(version)
        for (pkg in packages) {
            if (!packageDir.matches(pkg.name) || !Files.isDirectory(pkg.toPath(), NOFOLLOW_LINKS)) return null
            val metadata = pkg.listFiles() ?: return null
            if (metadata.any { it.name !in metadataNames || !Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) }) return null
            if (!metadata.any { it.name == "desc" && it.length() > 0 } || metadata.none { it.name == "files" }) return null
            files += metadata
        }
        return files
    }

    private fun backupStamp(): String =
        ZipFile(backup).use { zip ->
            val stamp = requireNotNull(zip.getEntry(STAMP))
            check(stamp.size == 64L)
            zip.getInputStream(stamp).bufferedReader().use { it.readText() }
        }

    private fun unpack(directory: File) {
        ZipInputStream(backup.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val parts = entry.name.split('/')
                if (entry.name == STAMP) continue
                check(entry.name == VERSION || parts.size == 2 && packageDir.matches(parts[0]) && parts[1] in metadataNames)
                val file = File(directory, entry.name)
                file.parentFile?.mkdirs()
                Files.newOutputStream(file.toPath(), CREATE_NEW, WRITE).use { zip.copyTo(it) }
            }
        }
    }

    private fun transactionStamp(): String? {
        var open = false
        val digest = MessageDigest.getInstance("SHA-256")
        if (log.isFile) {
            log.useLines { lines ->
                lines.filter { transactionEvent.containsMatchIn(it) }.forEach {
                    if (it.endsWith("[ALPM] transaction started")) open = true
                    if (it.endsWith("[ALPM] transaction completed")) open = false
                    digest.update(it.toByteArray())
                    digest.update(0)
                }
            }
        }
        return if (open) null else digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun <T> withLock(block: () -> T): T? {
        val lock = File(db, "db.lck").toPath()
        try {
            Files.createFile(lock)
        } catch (_: FileAlreadyExistsException) {
            return null
        }
        try {
            return block()
        } finally {
            Files.deleteIfExists(lock)
        }
    }

    private companion object {
        const val VERSION = "ALPM_DB_VERSION"
        const val STAMP = "transactions.sha256"
        val packageDir = Regex("[a-zA-Z0-9@_+.:-]+-[a-zA-Z0-9@_+.:-]+-[0-9.]+")
        val metadataNames = setOf("desc", "files", "mtree", "install", "changelog")
        val transactionEvent = Regex("""\[ALPM] (transaction|installed|reinstalled|upgraded|downgraded|removed) """)
    }
}
