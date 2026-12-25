package dev.omalauncher.pp.theme

import androidx.annotation.WorkerThread
import dev.omalauncher.pp.system.CountingInputStream
import dev.omalauncher.pp.net.openHttp
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** GitHub wraps a tarball's files in a top directory. */
@WorkerThread
internal fun unpackTarball(
    url: String,
    into: File,
    onProgress: (Int) -> Unit,
    maxMegabytes: Int,
    maxKeptMegabytes: Int,
    keep: (String) -> Boolean,
) {
    val conn = openHttp(url)
    try {
        if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} for $url")
        var megabytes = 0L
        val counting =
            CountingInputStream(conn.inputStream) { read ->
                if (read shr 20 != megabytes) {
                    megabytes = read shr 20
                    check(megabytes <= maxMegabytes) { "bigger than $maxMegabytes MB" }
                    onProgress(megabytes.toInt())
                }
            }
        unpack(counting, into, maxKeptMegabytes, keep)
    } finally {
        conn.disconnect()
    }
}

/** The file at [path] under this directory, which must be canonical, or null when the path leads out of it. */
internal fun File.inside(path: String): File? = File(this, path).takeIf { it.canonicalPath.startsWith(this.path + File.separator) }

internal fun unpack(
    input: InputStream,
    into: File,
    maxKeptMegabytes: Int,
    keep: (String) -> Boolean,
) {
    var kept = 0L
    val root = into.canonicalFile
    TarArchiveInputStream(GZIPInputStream(input.buffered(1 shl 16))).use { tar ->
        while (true) {
            val entry = tar.nextEntry ?: break
            // Entries look like <repo>-<ref>/path...
            val path = entry.name.substringAfter('/')
            if (!entry.isFile || path.isEmpty() || !keep(path)) continue
            val out = root.inside(path) ?: continue
            kept += entry.size
            check(kept shr 20 <= maxKeptMegabytes) { "bigger than $maxKeptMegabytes MB" }
            out.parentFile?.mkdirs()
            out.outputStream().use { tar.copyTo(it) }
        }
    }
}
