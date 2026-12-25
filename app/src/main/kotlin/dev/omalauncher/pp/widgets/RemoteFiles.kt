package dev.omalauncher.pp.widgets

import android.os.SystemClock
import dev.omalauncher.pp.net.openHttp
import dev.omalauncher.pp.system.readUpTo
import dev.omalauncher.pp.upgrade.writeAtomically
import dev.omalauncher.pp.widgets.lang.sha256Hex
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_FILE_BYTES = 8 shl 20
private const val FILE_FRESH_MS = 24 * 3600_000L
private const val FILE_RETRY_MS = 60_000L
private const val FILE_CACHE_BYTES = 64L shl 20

internal class RemoteFiles(
    private val dir: File,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    private val failedAt = ConcurrentHashMap<String, Long>()

    suspend fun get(url: String): File? {
        if (!url.startsWith("https://")) return null
        return locks.getOrPut(url) { Mutex() }.withLock {
            withContext(Dispatchers.IO) {
                val file = File(dir, sha256Hex(url.toByteArray()))
                val kept = file.takeIf { it.isFile }
                if (kept != null && System.currentTimeMillis() - kept.lastModified() < FILE_FRESH_MS) return@withContext kept
                val failed = failedAt[url]
                if (failed != null && SystemClock.elapsedRealtime() - failed < FILE_RETRY_MS) return@withContext kept
                val bytes = runCatching { download(url) }.getOrNull()
                if (bytes == null) {
                    failedAt[url] = SystemClock.elapsedRealtime()
                    return@withContext kept
                }
                failedAt.remove(url)
                runCatching {
                    writeAtomically(file, bytes)
                    prune()
                    file
                }.getOrNull()
            }
        }
    }

    private fun download(url: String): ByteArray? {
        val connection = openHttp(url, readTimeout = 20_000)
        try {
            connection.setRequestProperty("User-Agent", "omalauncher-widgets")
            if (connection.responseCode !in 200..299) return null
            return connection.inputStream.use { it.readUpTo(MAX_FILE_BYTES + 1) }.takeIf { it.size <= MAX_FILE_BYTES }
        } finally {
            connection.disconnect()
        }
    }

    private fun prune() {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= FILE_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }
}
