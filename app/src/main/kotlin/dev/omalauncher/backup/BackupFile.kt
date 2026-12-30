package dev.omalauncher.backup

import androidx.annotation.WorkerThread
import dev.omalauncher.linux.LinuxAppList
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.strings
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipException

typealias SavedPrefs = Map<String, Map<String, Any>>

data class BackupInfo(
    val versionCode: Int,
    val versionName: String,
    val created: Long,
    val parts: Set<BackupPart>,
)

class NotABackup(
    cause: Throwable? = null,
) : IOException("not an export", cause)

class NewerBackup(
    val versionName: String,
) : IOException("made by $versionName")

object BackupFile {
    const val MANIFEST = "manifest.json"
    const val PREFS = "prefs.json"
    const val KEYS = "keys.json"
    const val FILES = "files"
    private const val VERSION = 1
    private const val MAX_JSON = 16L shl 20

    @WorkerThread
    fun write(
        out: OutputStream,
        filesDir: File,
        prefs: SavedPrefs,
        info: BackupInfo,
        lockedKeys: String? = null,
        linuxApps: List<String>? = null,
    ) {
        require((BackupPart.Keys in info.parts) == (lockedKeys != null))
        require((BackupPart.LinuxApps in info.parts) == (linuxApps != null))
        TarArchiveOutputStream(GZIPOutputStream(out, 1 shl 16), "UTF-8").use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            tar.setAddPaxHeadersForNonAsciiNames(true)
            val manifest = JSONObject().put("versionCode", info.versionCode).put("versionName", info.versionName).put("created", info.created).put("parts", JSONArray(info.parts.map { it.id }))
            tar.text(MANIFEST, Versioned.write(VERSION, manifest))
            tar.text(PREFS, encodePrefs(prefs))
            lockedKeys?.let { tar.text(KEYS, it) }
            linuxApps?.let { tar.text("$FILES/${LinuxAppList.FILE}", LinuxAppList.encode(it)) }
            for (path in savedFiles(filesDir, info.parts - BackupPart.LinuxApps)) {
                val input = try {
                    FileInputStream(File(filesDir, path))
                } catch (_: FileNotFoundException) {
                    continue
                }
                input.use {
                    val size = it.channel.size()
                    tar.putArchiveEntry(TarArchiveEntry("$FILES/$path").apply { this.size = size })
                    it.copyAtMost(tar, size)
                    tar.closeArchiveEntry()
                }
            }
        }
    }

    @WorkerThread
    fun size(
        filesDir: File,
        part: BackupPart,
    ): Long = savedFiles(filesDir, setOf(part)).sumOf { File(filesDir, it).length() }

    private fun savedFiles(
        filesDir: File,
        parts: Set<BackupPart>,
    ): List<String> =
        parts.flatMap { it.roots }.flatMap { root ->
            File(filesDir, root)
                .walkTopDown()
                .onEnter { !Files.isSymbolicLink(it.toPath()) }
                .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                .map { it.relativeTo(filesDir).invariantSeparatorsPath }
                .filter(BackupContents::savesFile)
                .sorted()
                .toList()
        }

    @WorkerThread
    fun unpack(
        input: InputStream,
        target: File,
        versionCode: Int,
    ): BackupInfo =
        try {
            unpackWhole(input, target, versionCode)
        } catch (e: EOFException) {
            throw NotABackup(e)
        } catch (e: ZipException) {
            throw NotABackup(e)
        }

    private fun unpackWhole(
        input: InputStream,
        target: File,
        versionCode: Int,
    ): BackupInfo {
        val gzip =
            try {
                GZIPInputStream(input, 1 shl 16)
            } catch (e: IOException) {
                throw NotABackup(e)
            }
        return TarArchiveInputStream(gzip, "UTF-8").use { tar ->
            val first = runCatching { tar.nextEntry }.getOrElse { throw NotABackup(it) }
            if (first?.name != MANIFEST) throw NotABackup()
            val manifest = tar.text(first)
            val info = info(manifest)
            if (info.versionCode > versionCode) throw NewerBackup(info.versionName)
            var hasPrefs = false
            File(target, MANIFEST).writeText(manifest)
            for (folder in info.parts.flatMap { it.folders }) File(target, "$FILES/$folder").mkdirs()
            while (true) {
                val entry = tar.nextEntry ?: break
                if (!entry.isFile) continue
                val path = entry.name.removePrefix("$FILES/")
                when {
                    entry.name == PREFS -> {
                        File(target, PREFS).writeText(encodePrefs(decodePrefs(tar.text(entry), info.parts)))
                        hasPrefs = true
                    }
                    entry.name == KEYS && BackupPart.Keys in info.parts -> File(target, KEYS).writeText(tar.text(entry))
                    path != entry.name && BackupContents.savesFile(path) && BackupPart.ofFile(path) in info.parts -> {
                        val file = File(target, entry.name)
                        file.parentFile?.mkdirs()
                        file.outputStream().use { tar.copyTo(it) }
                    }
                }
            }
            if (!hasPrefs || (BackupPart.Keys in info.parts) != File(target, KEYS).isFile) throw NotABackup()
            while (gzip.read() >= 0) Unit
            info
        }
    }

    fun info(text: String): BackupInfo =
        try {
            val data = Versioned.read(text, VERSION) as JSONObject
            val parts = data.getJSONArray("parts").strings()
            BackupInfo(data.getInt("versionCode"), data.getString("versionName"), data.getLong("created"), BackupPart.entries.filter { it.id in parts }.toSet())
        } catch (e: Exception) {
            throw NotABackup(e)
        }

    fun encodePrefs(prefs: SavedPrefs): String {
        val files = JSONObject()
        for ((name, values) in prefs) {
            val file = JSONObject()
            for ((key, value) in values) {
                val (type, json) =
                    when (value) {
                        is String -> "string" to value
                        is Boolean -> "boolean" to value
                        is Int -> "int" to value
                        is Long -> "long" to value
                        is Float -> "float" to value.toDouble()
                        is Set<*> -> "strings" to JSONArray(value.toList())
                        else -> error("$name/$key is a ${value.javaClass.name}")
                    }
                file.put(key, JSONObject().put("type", type).put("value", json))
            }
            files.put(name, file)
        }
        return files.toString()
    }

    fun decodePrefs(
        text: String,
        parts: Set<BackupPart>,
    ): SavedPrefs =
        try {
            val files = JSONObject(text)
            BackupContents.prefs.filterKeys(files::has).mapValues { (name, saved) ->
                val file = files.getJSONObject(name)
                file.keys().asSequence().filter { saved.partOf(it) in parts }.associateWith { key -> decodeValue(file.getJSONObject(key)).also { saved.checkType(key, it) } }
            }
        } catch (e: Exception) {
            throw NotABackup(e)
        } catch (e: StackOverflowError) {
            throw NotABackup(e)
        }

    private fun decodeValue(o: JSONObject): Any =
        when (val type = o.getString("type")) {
            "string" -> o.getString("value")
            "boolean" -> o.getBoolean("value")
            "int" -> o.getInt("value")
            "long" -> o.getLong("value")
            "float" -> o.getDouble("value").toFloat()
            "strings" -> o.getJSONArray("value").strings().toSet()
            else -> error("unknown type $type")
        }

    private fun TarArchiveOutputStream.text(
        name: String,
        text: String,
    ) {
        val bytes = text.toByteArray()
        putArchiveEntry(TarArchiveEntry(name).apply { size = bytes.size.toLong() })
        write(bytes)
        closeArchiveEntry()
    }

    private fun TarArchiveInputStream.text(entry: TarArchiveEntry): String {
        if (entry.size > MAX_JSON) throw NotABackup()
        return readBytes().decodeToString()
    }

    private fun InputStream.copyAtMost(
        out: OutputStream,
        size: Long,
    ) {
        val buffer = ByteArray(1 shl 16)
        var left = size
        while (left > 0) {
            val n = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) throw IOException("a file shrank while it was read")
            out.write(buffer, 0, n)
            left -= n
        }
    }
}
