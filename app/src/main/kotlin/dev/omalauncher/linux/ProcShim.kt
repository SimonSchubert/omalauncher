package dev.omalauncher.linux

import android.os.FileObserver
import android.os.SystemClock
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Android's SELinux policy hides several /proc files from apps (stat, uptime,
 * loadavg, ...), which tools like btop require. For each unreadable one we
 * bind a stand-in over it, like proot-distro, and keep it current: /proc/stat
 * reports the CPU time of our own process tree (launcher + everything in the
 * guest), the only CPU usage an app is allowed to see.
 *
 * The stand-ins are rewritten in place, as /proc's own files change under a
 * reader: top keeps /proc/stat open and reads it again from the start each time,
 * and a file replaced by a new one would show it the first numbers forever.
 */
class ProcShim(
    private val dir: File,
) {
    private val cpus = Runtime.getRuntime().availableProcessors()
    private val startMs = SystemClock.elapsedRealtime()
    private val kernel = System.getProperty("os.version") ?: "unknown"

    private val hidden: Set<String> by lazy {
        listOf("stat", "uptime", "loadavg", "version", "vmstat").filterNot { readable("/proc/$it") }.toSet()
    }

    val binds: Map<String, File> by lazy {
        dir.mkdirs()
        write("loadavg") { "0.00 0.00 0.00 1/1 1\n" }
        write("version") { "Linux version $kernel (android) #1 SMP PREEMPT\n" }
        write("vmstat") { "pgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n" }
        update()
        hidden.associate { "/proc/$it" to File(dir, it) }
    }

    private var started = false
    private val lock = Object()

    private var active = true

    @Volatile
    private var lastRead = 0L

    private var lastScan = 0L

    /**
     * The stand-ins, open for writing from the start: opened again for each write, they'd count as the guest's
     * reads. Only the update thread (and [binds] before it starts) writes them.
     */
    private val files = HashMap<String, RandomAccessFile>()

    /** Held here: a FileObserver that is collected stops watching. */
    private var reads: FileObserver? = null

    fun start() {
        if (started || binds.isEmpty()) return
        started = true
        reads =
            // ACCESS too: a reader that keeps the file open, like top, opens it only once.
            object : FileObserver(dir, OPEN or ACCESS) {
                override fun onEvent(
                    event: Int,
                    path: String?,
                ) {
                    if (path != "stat") return
                    val now = SystemClock.uptimeMillis()
                    val idle = !reading(now, lastRead)
                    lastRead = now
                    if (idle) synchronized(lock) { lock.notify() }
                }
            }.apply { startWatching() }
        thread(name = "proc-shim", isDaemon = true) {
            while (true) {
                synchronized(lock) { while (!active) lock.wait() }
                runCatching { update() }
                synchronized(lock) { lock.wait(UPDATE_MS) }
            }
        }
    }

    fun setActive(on: Boolean) =
        synchronized(lock) {
            active = on
            lock.notify()
        }

    companion object {
        /** How long after a read the guest counts as still reading: btop and top read every 1 to 3 s. */
        const val READING_MS = 10_000L

        const val UPDATE_MS = 1_000L

        const val IDLE_SCAN_MS = 60_000L

        fun reading(
            now: Long,
            lastRead: Long,
        ) = lastRead > 0 && now - lastRead < READING_MS

        fun scanDue(
            now: Long,
            lastRead: Long,
            lastScan: Long,
        ) = lastScan == 0L || reading(now, lastRead) || now - lastScan >= IDLE_SCAN_MS - UPDATE_MS / 2

        /**
         * [text] at least [length] long, filled with spaces before its last newline: written over a longer
         * version in place, it leaves none of that one's end behind. Parsers of /proc split on white space.
         */
        fun padded(
            text: String,
            length: Int,
        ): String {
            if (text.length >= length) return text
            val fill = " ".repeat(length - text.length)
            return if (text.endsWith("\n")) text.dropLast(1) + fill + "\n" else text + fill
        }

        /** [ownCpuTicks] in Kotlin, of the processes in [proc]. cpp/procstat.c does the same. */
        internal fun kotlinCpuTicks(proc: File = File("/proc")): Pair<Long, Long> {
            var user = 0L
            var system = 0L
            proc.listFiles { f -> f.name.all(Char::isDigit) }.orEmpty().forEach { p ->
                val fields = statFields(p) ?: return@forEach
                user += fields.getOrNull(11)?.toLongOrNull() ?: 0
                system += fields.getOrNull(12)?.toLongOrNull() ?: 0
            }
            return user to system
        }
    }

    private fun readable(path: String) = runCatching { File(path).inputStream().use { it.read() } }.isSuccess

    private fun update() {
        val uptimeS = SystemClock.elapsedRealtime() / 1000.0
        write("uptime") { "%.2f %.2f\n".format(Locale.ROOT, uptimeS, uptimeS * cpus) }
        val now = SystemClock.uptimeMillis()
        if (!scanDue(now, lastRead, lastScan)) return
        lastScan = now
        val (user, system) = ownCpuTicks()
        // Ticks are 1/100 s. Everything we can't attribute to our processes counts as idle.
        val total = ((SystemClock.elapsedRealtime() - startMs) / 10) * cpus
        val idle = (total - user - system).coerceAtLeast(0)
        write("stat") {
            buildString {
                appendLine("cpu  $user 0 $system $idle 0 0 0 0 0 0")
                for (i in 0 until cpus) appendLine("cpu$i ${user / cpus} 0 ${system / cpus} ${idle / cpus} 0 0 0 0 0 0")
                appendLine("intr 0")
                appendLine("ctxt 0")
                appendLine("btime ${System.currentTimeMillis() / 1000 - uptimeS.toLong()}")
                appendLine("processes 0")
                appendLine("procs_running 1")
                appendLine("procs_blocked 0")
            }
        }
    }

    /** Sums utime/stime over all processes we can see, which Android limits to our own uid. */
    private fun ownCpuTicks(): Pair<Long, Long> = ProcStatNative.cpuTicks("/proc")?.let { it[0] to it[1] } ?: kotlinCpuTicks()


    private inline fun write(
        name: String,
        content: () -> String,
    ) {
        if (name !in hidden) return
        val file = files.getOrPut(name) { RandomAccessFile(File(dir, name), "rw") }
        val bytes = padded(content(), file.length().toInt()).toByteArray()
        file.seek(0)
        file.write(bytes)
    }
}
