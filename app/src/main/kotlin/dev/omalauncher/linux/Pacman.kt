package dev.omalauncher.linux

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.R
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

data class Package(
    val name: String,
    val version: String,
    val description: String,
    val repo: String?,
    val installed: Boolean,
)

private val OPTIONAL_PACKAGES = setOf("btop")

/** `-Rns base` would take pacman and bash with it; pacman refuses to remove what something else requires. */
val PROTECTED_PACKAGES = CORE_PACKAGES - OPTIONAL_PACKAGES + setOf("base", "archlinuxarm-keyring")

/** The local database names a package's directory `name-pkgver-pkgrel`, where neither version part may contain a dash. */
internal fun packageName(dir: String) = dir.substringBeforeLast('-').substringBeforeLast('-')

class Pacman(
    private val context: Context,
    private val proot: Proot,
) {
    val lock = Mutex()

    val states = mutableStateMapOf<String, JobState>()

    val revision = mutableIntStateOf(0)

    private val localDb = File(proot.rootfs, "var/lib/pacman/local")

    suspend fun search(query: String): List<Package> =
        coroutineScope {
            val q = query.trim()
            val aur = async { Aur.search(q) }
            val repos = searchRepos(q)
            val names = repos.mapTo(HashSet()) { it.name }
            val local = localNames()
            val fromAur = aur.await().filter { it.name !in names }.map { it.copy(installed = it.name in local) }
            val lower = q.lowercase()
            (repos + fromAur)
                .sortedWith(
                    compareBy<Package>(
                        { it.name != lower },
                        { !it.name.startsWith(lower) },
                        { lower !in it.name },
                        { it.repo == AUR },
                        { it.name },
                    ),
                ).take(MAX_RESULTS)
        }

    private suspend fun searchRepos(q: String): List<Package> {
        if (q.isEmpty()) return emptyList()
        val out = output("pacman -Ss -- ${shellQuote(q)}")
        val results = mutableListOf<Package>()
        val lines = out.lines()
        var i = 0
        while (i < lines.size) {
            val header = lines[i]
            // "extra/btop 1.3.2-1 (group) [installed]" followed by an indented description.
            if (header.isEmpty() || header[0].isWhitespace() || '/' !in header.substringBefore(' ')) {
                i++
                continue
            }
            val parts = header.split(' ')
            val description = lines.getOrNull(i + 1)?.takeIf { it.startsWith(" ") }?.trim().orEmpty()
            results +=
                Package(
                    name = parts[0].substringAfter('/'),
                    version = parts.getOrElse(1) { "" },
                    description = description,
                    repo = parts[0].substringBefore('/'),
                    installed = "[installed" in header,
                )
            i += 2
        }
        return results
    }

    private suspend fun localNames(): Set<String> =
        withContext(Dispatchers.IO) {
            localDb.list().orEmpty().mapTo(HashSet(), ::packageName)
        }

    suspend fun withoutRemoved(packages: List<String>): List<String> = localNames().let { local -> packages.filter { it !in OPTIONAL_PACKAGES || it in local } }

    suspend fun installed(): List<Package> = withContext(Dispatchers.IO) { installedIn(localDb) }

    suspend fun install(pkg: Package) =
        if (pkg.repo == AUR) {
            run(pkg.name, R.string.linux_job_building, "/usr/local/lib/aur/install.sh ${shellQuote(pkg.name)}")
        } else {
            run(pkg.name, R.string.linux_job_installing, pacmanInstall(listOf(pkg.name)))
        }

    fun managed(): List<Managed> {
        val dir = File(proot.rootfs, "usr/local/lib/aur")
        return listOf(
            "install.sh" to File(dir, "install.sh"),
            "fakeroot" to File(dir, "bin/fakeroot"),
            "yay" to File(proot.rootfs, "usr/local/bin/yay"),
        ).map { (asset, target) ->
            Managed.asset(context, "aur/$asset", target, Policy.Owned, executable = true)
        }
    }

    suspend fun remove(name: String) = run(name, R.string.linux_job_removing, "pacman -Rns --noconfirm ${shellQuote(name)}")

    private val shell = GuestShell(proot)

    private suspend fun output(script: String): String =
        runCatching { shell.run(script, timeoutSeconds = 30).out }.getOrElse {
            Log.w(TAG, "pacman query failed", it)
            ""
        }

    private suspend fun run(
        name: String,
        @StringRes action: Int,
        script: String,
    ): Boolean {
        val (ok, _) = proot.trackedJob(action, script, lock) { if (it == JobState.Idle) states.remove(name) else states[name] = it }
        Log.i(TAG, "${context.getString(action)} $name: ${if (ok) "ok" else "failed"}")
        revision.intValue++
        return ok
    }

    companion object {
        private const val TAG = "pacman"

        private const val MAX_RESULTS = 100

        internal fun installedIn(localDb: File): List<Package> =
            localDb
                .listFiles()
                .orEmpty()
                .mapNotNull { dir -> runCatching { parseDesc(File(dir, "desc").readLines()) }.getOrNull() }
                .sortedByDescending { it["INSTALLDATE"]?.toLongOrNull() ?: 0 }
                .distinctBy { it["NAME"] }
                .mapNotNull { fields ->
                    // %REASON% 1 = installed as a dependency; explicit packages have no entry.
                    if (fields["REASON"] == "1") return@mapNotNull null
                    val name = fields["NAME"] ?: return@mapNotNull null
                    Package(name, fields["VERSION"].orEmpty(), fields["DESC"].orEmpty(), null, installed = true)
                }.sortedBy { it.name }

        /** A local db `desc` file: `%KEY%` lines, each followed by its value (first line kept). */
        private fun parseDesc(lines: List<String>): Map<String, String> {
            val fields = HashMap<String, String>()
            for (i in lines.indices) {
                val key = lines[i]
                if (key.length > 2 && key.startsWith('%') && key.endsWith('%')) fields[key.trim('%')] = lines.getOrNull(i + 1).orEmpty()
            }
            return fields
        }

        const val MAX_DROPPED = 10

        /**
         * Deletes the local database entries a killed pacman left without a `desc` (#273), and returns their names.
         * pacman writes `desc` only after unpacking a package (an upgrade drops the old version's entry before), so
         * an app killed meanwhile left the folder with just `mtree`, and every later transaction failed with
         * "invalid or corrupted package". A dangling `desc`, a `desc` that is not a file, files beside a missing
         * `desc`, an unreadable folder, a locked `db.lck`, or more candidates than MAX_DROPPED: nothing is
         * deleted and it is logged. Only while no pacman runs.
         */
        fun dropUnfinished(localDb: File): List<String> {
            val lockFile = File(localDb.parentFile, "db.lck")
            if (!lockFile.exists()) return dropUnfinishedLocked(localDb)
            val held = runCatching {
                val raf = java.io.RandomAccessFile(lockFile, "rw")
                val channelLock = raf.channel.tryLock()
                if (channelLock == null) {
                    raf.close()
                    null
                } else {
                    channelLock to raf
                }
            }.getOrNull()
            if (held == null) {
                runCatching {
                    Log.e(TAG, "dropUnfinished aborted for ${localDb.path}: pacman db lock held; nothing deleted")
                }
                return emptyList()
            }
            val (channelLock, raf) = held
            return try {
                dropUnfinishedLocked(localDb)
            } finally {
                runCatching { channelLock.close() }
                runCatching { raf.close() }
                runCatching { lockFile.delete() }
            }
        }

        private fun dropUnfinishedLocked(localDb: File): List<String> {
            val entries = localDb.listFiles().orEmpty().filter { it.isDirectory }
            val candidates = mutableListOf<File>()
            for (entry in entries) {
                val names = entry.list() ?: return abortDropUnfinished(localDb, entries.size, candidates)
                val desc = File(entry, "desc")
                when {
                    desc.isFile -> Unit
                    Files.isSymbolicLink(desc.toPath()) -> return abortDropUnfinished(localDb, entries.size, candidates)
                    desc.exists() -> return abortDropUnfinished(localDb, entries.size, candidates)
                    "desc" in names -> return abortDropUnfinished(localDb, entries.size, candidates)
                    names.all { it == "mtree" } -> candidates += entry
                    else -> return abortDropUnfinished(localDb, entries.size, candidates)
                }
            }
            if (candidates.size > MAX_DROPPED) return abortDropUnfinished(localDb, entries.size, candidates)
            return candidates
                .filter { runCatching { LauncherData.deleteTree(it) }.isSuccess }
                .map { it.name }
                .sorted()
        }

        private fun abortDropUnfinished(
            localDb: File,
            total: Int,
            candidates: List<File>,
        ): List<String> {
            runCatching {
                Log.e(
                    TAG,
                    "dropUnfinished aborted for ${localDb.path}: ${candidates.size} of $total entries look unfinished " +
                        "(${candidates.take(3).joinToString(",") { it.name }}); nothing deleted",
                )
            }
            return emptyList()
        }
    }
}
