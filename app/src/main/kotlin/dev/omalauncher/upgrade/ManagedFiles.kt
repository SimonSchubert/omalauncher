package dev.omalauncher.upgrade

import android.content.Context
import android.util.Log
import dev.omalauncher.widgets.lang.sha256Hex
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files

enum class Policy {
    /** Launcher plumbing (shims, scripts): always rewritten to the current version. */
    Owned,

    /**
     * A default the user may edit or delete: updated only while it's unchanged
     * since we wrote it, never brought back once deleted. A file that was
     * already there before we first wrote it is the user's.
     */
    Seeded,
}

class Managed(
    val file: File,
    val policy: Policy,
    val executable: Boolean = false,
    val content: () -> ByteArray,
) {
    companion object {
        fun text(
            file: File,
            policy: Policy,
            executable: Boolean = false,
            content: () -> String,
        ) = Managed(file, policy, executable) { content().toByteArray() }

        fun asset(
            context: Context,
            path: String,
            file: File,
            policy: Policy,
            executable: Boolean = false,
        ) = Managed(file, policy, executable) { context.assets.open(path).use { it.readBytes() } }
    }
}

/**
 * Keeps launcher-provided files in step with the installed APK. Every file
 * we write is recorded with its hash in a manifest, which tells an untouched
 * default (safe to update or remove) from one the user edited (left alone).
 * Files that drop out of the desired set are deleted if still untouched, so
 * nothing lingers from older versions.
 */
class ManagedFiles(
    /** Paths in the manifest are relative to this, so they survive a moved data dir. */
    private val base: File,
    private val manifest: File,
    private val cache: File? = null,
) {
    fun sync(
        desired: List<Managed>,
        stamp: String? = null,
    ) {
        val manifestText = manifest.takeIf { it.exists() }?.readText()
        val recorded = load(manifestText)
        val manifestHash = if (stamp != null && cache != null) manifestText?.let { sha256Hex(it.toByteArray()) } else null
        val cacheValid = stamp != null && manifestHash != null && isCacheValid(stamp, manifestHash)
        val next = HashMap<String, String>()
        var failed = false
        for (m in desired) {
            val key = m.file.relativeTo(base).path
            val before = recorded[key]
            if (cacheValid && before != null) {
                if (m.policy == Policy.Seeded) {
                    next[key] = before
                    continue
                }
                if (!Files.isSymbolicLink(m.file.toPath()) && (!m.executable || m.file.canExecute()) && hash(m.file) == before) {
                    next[key] = before
                    continue
                }
            }
            val isSymlink = Files.isSymbolicLink(m.file.toPath())
            val current = if (isSymlink && m.policy == Policy.Owned) null else hash(m.file)
            val write =
                when (m.policy) {
                    Policy.Owned -> true
                    // Missing but recorded: the user deleted it.
                    Policy.Seeded -> if (current == null) before == null else current == before
                }
            if (!write) {
                // Edited or deleted defaults keep what we last wrote on record, so they stay the user's, removal included.
                before?.let { next[key] = it }
                continue
            }
            try {
                val bytes = m.content()
                val sha = sha256Hex(bytes)
                if (current != sha || (m.executable && !m.file.canExecute())) writeAtomically(m.file, bytes, m.executable)
                next[key] = sha
            } catch (e: Exception) {
                // Keeps the old record: the next sync tries again, and nothing counts as removed.
                Log.w("managed", "can't write ${m.file}", e)
                failed = true
                before?.let { next[key] = it }
            }
        }
        if (failed) {
            cache?.delete()
            return save(recorded + next)
        }
        for ((key, sha) in recorded - next.keys) {
            val file = File(base, key)
            if (hash(file) == sha) file.delete()
        }
        if (next != recorded) save(next)
        if (stamp != null && cache != null) {
            val savedHash = if (next != recorded) manifest.takeIf { it.exists() }?.readText()?.let { sha256Hex(it.toByteArray()) } else manifestHash
            if (savedHash != null && (!cacheValid || next != recorded)) {
                saveCache(stamp, savedHash)
            }
        }
    }

    fun forgetAll() {
        manifest.delete()
        cache?.delete()
    }

    fun records(file: File) = file.relativeTo(base).path in load()

    fun isUntouched(file: File) = load()[file.relativeTo(base).path]?.let { it == hash(file) } == true

    private fun load(text: String? = manifest.takeIf { it.exists() }?.readText()): Map<String, String> {
        val json = Versioned.read(text, VERSION) as? JSONObject ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.getString(it) }
    }

    private fun isCacheValid(
        stamp: String,
        manifestHash: String,
    ): Boolean {
        val target = cache ?: return false
        if (!target.isFile || target.length() > MAX_CACHE_BYTES) return false
        val json = runCatching { Versioned.readFile(target, VERSION) }.getOrNull() ?: return false
        return json.optString("stamp") == stamp && json.optString("manifest") == manifestHash
    }

    private fun saveCache(
        stamp: String,
        manifestHash: String,
    ) {
        val target = cache ?: return
        runCatching {
            Versioned.writeFile(
                target,
                VERSION,
                JSONObject().put("stamp", stamp).put("manifest", manifestHash),
            )
        }
    }

    private fun save(files: Map<String, String>) =
        Versioned.writeFile(manifest, VERSION, JSONObject(files as Map<*, *>))

    private companion object {
        const val VERSION = 1
        const val MAX_CACHE_BYTES = 4096L

        fun hash(file: File): String? = if (file.isFile) sha256Hex(file.readBytes()) else null
    }
}

/**
 * Replaces [file] in one rename, so a process reading or exec'ing it (a
 * running guest) never sees it half written.
 */
fun writeAtomically(
    file: File,
    bytes: ByteArray,
    executable: Boolean = false,
) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, ".${file.name}.tmp")
    // Synced before the rename: after a power cut the file is the old one or the new one, never empty.
    tmp.outputStream().use {
        it.write(bytes)
        it.fd.sync()
    }
    if (executable) tmp.setExecutable(true, false)
    if (!tmp.renameTo(file)) {
        tmp.delete()
        throw IOException("can't replace $file")
    }
}
