package dev.omalauncher.linux

import android.util.Log
import androidx.annotation.WorkerThread
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal data class RepoPackage(
    val name: String,
    val version: String,
    val file: String,
    val depends: List<String>,
    val provides: List<String>,
)

internal object PacmanRepair {
    private const val EXPECTED = "var/lib/pacman/omalauncher-expected"
    private const val CACHE = "var/cache/pacman/pkg"
    private val repos = listOf("core", "extra", "alarm", "aur")

    const val STARTS = "pacman -V >/dev/null 2>&1"
    const val RUNNING = "pgrep -x pacman >/dev/null"

    private fun entries(rootfs: File) = File(rootfs, "var/lib/pacman/local").listFiles().orEmpty().filter { it.isDirectory }

    private fun expected(rootfs: File): Set<String> = runCatching { File(rootfs, EXPECTED).readLines() }.getOrDefault(emptyList()).filterTo(LinkedHashSet()) { it.isNotBlank() }

    fun expect(
        rootfs: File,
        names: Collection<String>,
    ) {
        val file = File(rootfs, EXPECTED)
        if (names.isEmpty()) file.delete() else runCatching { file.writeText(names.distinct().joinToString("") { it + "\n" }) }.onFailure { Log.w("pacman", "can't note the packages", it) }
    }

    fun expectInstalled(
        rootfs: File,
        missing: List<String> = missing(rootfs),
    ) = expect(rootfs, missing + entries(rootfs).map { packageName(it.name) })

    fun missing(rootfs: File): List<String> = (expected(rootfs) - entries(rootfs).filter { File(it, "desc").isFile }.mapTo(HashSet()) { packageName(it.name) }).toList()

    fun lock(rootfs: File) = File(rootfs, "var/lib/pacman/db.lck")

    fun packages(rootfs: File): List<RepoPackage> =
        repos.map { File(rootfs, "var/lib/pacman/sync/$it.db") }.filter { it.isFile }.flatMap { db -> db.inputStream().use(::readRepo) }

    fun downloadedForPacman(
        rootfs: File,
        packages: List<RepoPackage>,
    ): List<RepoPackage> =
        needed(packages).filter { p ->
            File(rootfs, "$CACHE/${p.file}").isFile && !File(rootfs, "var/lib/pacman/local/${p.name}-${p.version}/desc").isFile
        }

    fun readRepo(db: InputStream): List<RepoPackage> =
        TarArchiveInputStream(GZIPInputStream(db.buffered())).use { tar ->
            val entries = LinkedHashMap<String, StringBuilder>()
            for (entry in generateSequence { tar.nextEntry }) {
                if (entry.isFile) entries.getOrPut(entry.name.substringBeforeLast('/'), ::StringBuilder).append(tar.readBytes().decodeToString()).append("\n\n")
            }
            entries.values.mapNotNull { parse(it.toString()) }
        }

    private fun parse(entry: String): RepoPackage? {
        val fields = entry.split("\n\n").associate { block -> block.trim().lines().let { it.first() to it.drop(1) } }
        return RepoPackage(
            name = fields["%NAME%"]?.firstOrNull() ?: return null,
            version = fields["%VERSION%"]?.firstOrNull() ?: return null,
            file = fields["%FILENAME%"]?.firstOrNull() ?: return null,
            depends = fields["%DEPENDS%"].orEmpty().map(::bare),
            provides = fields["%PROVIDES%"].orEmpty().map(::bare),
        )
    }

    private fun bare(dependency: String) = dependency.substringBefore('<').substringBefore('>').substringBefore('=')

    fun needed(packages: List<RepoPackage>): List<RepoPackage> {
        val byName = HashMap<String, RepoPackage>()
        for (p in packages) byName.putIfAbsent(p.name, p)
        val byProvided = HashMap<String, RepoPackage>()
        for (p in packages) for (name in p.provides) byProvided.putIfAbsent(name, p)
        val found = LinkedHashMap<String, RepoPackage>()
        val open = ArrayDeque(listOf("pacman"))
        while (open.isNotEmpty()) {
            val name = open.removeFirst()
            val p = byName[name] ?: byProvided[name] ?: continue
            if (found.putIfAbsent(p.name, p) == null) open += p.depends
        }
        return found.values.toList()
    }

    fun unpackScript(
        files: List<String>,
        root: String = "/",
    ): String =
        files.joinToString(" && ", prefix = "cd ${shellQuote(root)} && ") {
            "tar -xf ${shellQuote("$CACHE/$it")} --no-same-owner --anchored --exclude='.[A-Z]*' --exclude=etc"
        }

    fun reinstallScript(names: Collection<String>) = "pacman -Sdd --noconfirm --overwrite '*' ${names.joinToString(" ") { shellQuote(it) }}"
}

@WorkerThread
internal fun <T> Proot.withPacman(
    onLine: (String) -> Unit = {},
    job: () -> T,
): T {
    runCatching { repairPacman(onLine) }.onFailure { Log.w("pacman", "repair failed", it) }
    val stillMissing = PacmanRepair.missing(rootfs)
    PacmanRepair.expectInstalled(rootfs)
    try {
        return job()
    } finally {
        if (!stopped && !PacmanRepair.lock(rootfs).exists()) PacmanRepair.expect(rootfs, stillMissing)
    }
}

@WorkerThread
internal fun Proot.repairPacman(onLine: (String) -> Unit = {}): Boolean {
    val missing = PacmanRepair.missing(rootfs)
    val starts = run(PacmanRepair.STARTS) == 0
    if (starts && missing.isEmpty()) return false
    if (run(PacmanRepair.RUNNING) == 0) return false
    Log.w("pacman", "repairing: starts=$starts missing=$missing")
    val packages = PacmanRepair.packages(rootfs)
    if (packages.isEmpty()) return false
    val inRepos = packages.mapTo(HashSet()) { it.name }
    val reinstallable = missing.filter { it in inRepos }
    PacmanRepair.expectInstalled(rootfs, reinstallable)
    val unpacked = if (starts) emptyList() else PacmanRepair.downloadedForPacman(rootfs, packages)
    if (unpacked.isNotEmpty() && run(PacmanRepair.unpackScript(unpacked.map { it.file }), onLine = onLine) != 0) return false
    val names = (unpacked.map { it.name } + reinstallable).distinct()
    return names.isNotEmpty() && run(PacmanRepair.reinstallScript(names), onLine = onLine) == 0
}
