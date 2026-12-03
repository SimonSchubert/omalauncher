package dev.omalauncher.linux

import android.util.Log
import androidx.annotation.WorkerThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Arch Linux ARM's pacman-mirrorlist package lists these hosts. eu.mirror.archlinuxarm.org no longer resolves (#400). */
internal object Mirrors {
    const val GEO = "mirror.archlinuxarm.org"

    val HOSTS =
        listOf(
            "dk.mirror.archlinuxarm.org",
            "fr.mirror.archlinuxarm.org",
            "de.mirror.archlinuxarm.org",
            "de3.mirror.archlinuxarm.org",
            "de4.mirror.archlinuxarm.org",
            "gr.mirror.archlinuxarm.org",
            "hu.mirror.archlinuxarm.org",
            "tw.mirror.archlinuxarm.org",
            "tw2.mirror.archlinuxarm.org",
            "ca.us.mirror.archlinuxarm.org",
            "fl.us.mirror.archlinuxarm.org",
            "mi.us.mirror.archlinuxarm.org",
            "va.us.mirror.archlinuxarm.org",
        )

    /** Arch Linux ARM's own mirrorlist starts with GEO, a geo-IP redirector. */
    val UNRANKED = listOf(GEO) + HOSTS

    private val RETIRED = setOf("eu.mirror.archlinuxarm.org")

    const val PATH = "etc/pacman.d/mirrorlist"

    private const val TAG = "mirrors"
    private const val PROBE_MS = 4_000

    data class Probe(
        val host: String,
        val millis: Long?,
        val lastModified: Long?,
    )

    fun rank(probes: List<Probe>): List<String> {
        val reachable = probes.filter { it.millis != null }.sortedBy { it.millis }
        val newest = reachable.mapNotNull { it.lastModified }.maxOrNull()
        val (fresh, stale) = reachable.partition { newest == null || it.lastModified == newest }
        val ranked = (fresh + stale).map { it.host }
        return ranked + (HOSTS - ranked.toSet()) + GEO
    }

    fun mirrorlist(hosts: List<String>) = hosts.joinToString("") { "Server = http://$it/\$arch/\$repo\n" }

    fun isOurs(text: String): Boolean {
        val known = UNRANKED.toSet() + RETIRED
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return lines.isNotEmpty() &&
            lines.all { line ->
                val host = line.removePrefix("Server = http://").substringBefore("/\$arch/\$repo", "")
                line == "Server = http://$host/\$arch/\$repo" && host in known
            }
    }

    suspend fun probeAll(): List<Probe> =
        coroutineScope {
            HOSTS.map { host -> async(Dispatchers.IO) { probe(host) } }.awaitAll()
        }

    suspend fun rankInto(rootfs: File): Boolean {
        val file = File(rootfs, PATH)
        val current = runCatching { file.readText() }.getOrNull()
        if (current != null && !isOurs(current)) return false
        val probes = probeAll()
        Log.i(TAG, probes.joinToString { "${it.host.substringBefore(".mirror")} ${it.millis ?: "-"}ms ${it.lastModified ?: "-"}" })
        if (probes.all { it.millis == null }) return false
        file.parentFile?.mkdirs()
        file.writeText(mirrorlist(rank(probes)))
        return true
    }

    @WorkerThread
    private fun probe(host: String): Probe {
        val start = System.nanoTime()
        var url = URL("http://$host/aarch64/core/core.db")
        repeat(3) {
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "HEAD"
                conn.instanceFollowRedirects = false
                conn.connectTimeout = PROBE_MS
                conn.readTimeout = PROBE_MS
                conn.useCaches = false
                val code = conn.responseCode
                if (code in 300..399) {
                    url = URL(url, conn.getHeaderField("Location") ?: return Probe(host, null, null))
                    return@repeat
                }
                if (code != 200) return Probe(host, null, null)
                val millis = (System.nanoTime() - start) / 1_000_000
                return Probe(host, millis, conn.lastModified.takeIf { it > 0 })
            } catch (e: Exception) {
                return Probe(host, null, null)
            } finally {
                conn.disconnect()
            }
        }
        return Probe(host, null, null)
    }

    /** pacman prints these when it gives up downloading, before it changes anything. */
    fun downloadFailed(output: List<String>) =
        output.any { "failed to synchronize all databases" in it || "failed to retrieve some files" in it }
}
