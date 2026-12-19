package dev.omalauncher.linux

import android.content.Context
import android.os.FileObserver
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.R
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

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

    private val database = PacmanDatabase(proot.rootfs, File(proot.filesDir, "pacman-db-v1.zip"))
    private var databaseObserver: FileObserver? = null
    private var snapshotJob: Job? = null

    internal enum class Recovery { Idle, Working, Restored, Present, NoBackup, Outdated, Busy, Failed }

    internal var recovery by mutableStateOf(Recovery.Idle)
        private set

    internal fun startDatabaseBackups(scope: CoroutineScope) {
        if (databaseObserver != null) return
        val requests = Channel<Unit>(Channel.CONFLATED)
        val watched = File(proot.rootfs, "var/log")
        databaseObserver =
            object : FileObserver(watched, CLOSE_WRITE or MOVED_TO) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == "pacman.log") requests.trySend(Unit)
                }
            }.also { it.startWatching() }
        requests.trySend(Unit)
        snapshotJob = scope.launch {
            for (request in requests) {
                delay(500)
                requests.tryReceive()
                lock.withLock {
                    withContext(Dispatchers.IO) {
                        runCatching { database.snapshot() }.onFailure { Log.w(TAG, "could not back up the package database", it) }
                    }
                }
            }
        }
    }

    internal suspend fun stopDatabaseBackups() {
        databaseObserver?.stopWatching()
        databaseObserver = null
        snapshotJob?.cancelAndJoin()
        snapshotJob = null
    }

    internal suspend fun forgetDatabaseBackup() {
        stopDatabaseBackups()
        lock.withLock {
            withContext(Dispatchers.IO) {
                runCatching { database.forget() }.onFailure { Log.w(TAG, "could not delete the package database backup", it) }
            }
        }
        recovery = Recovery.Idle
    }

    internal suspend fun restoreDatabase(): Boolean {
        recovery = Recovery.Working
        try {
            val result = lock.withLock { withContext(Dispatchers.IO) { database.restore() } }
            recovery =
                when (result) {
                    PacmanDatabase.Restore.Restored -> Recovery.Restored
                    PacmanDatabase.Restore.Present -> Recovery.Present
                    PacmanDatabase.Restore.NoBackup -> Recovery.NoBackup
                    PacmanDatabase.Restore.Outdated -> Recovery.Outdated
                    PacmanDatabase.Restore.Busy -> Recovery.Busy
                }
            if (recovery == Recovery.Restored) revision.intValue++
        } catch (e: CancellationException) {
            recovery = Recovery.Idle
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "could not restore the package database", e)
            recovery = Recovery.Failed
        }
        return recovery == Recovery.Restored
    }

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

        /**
         * Deletes the local database entries a killed pacman left without a `desc` (#273), and returns their names.
         * pacman writes `desc` only after unpacking a package (an upgrade drops the old version's entry before), so
         * an app killed meanwhile (an update, Android, a force stop) left the folder with just `mtree`, and every later
         * transaction failed with "invalid or corrupted package". The package then counts as not installed; installing
         * it again needs `--overwrite '*'` for the files already there. Only while no pacman runs.
         */
        fun dropUnfinished(localDb: File): List<String> =
            localDb
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory && !File(it, "desc").exists() && runCatching { LauncherData.deleteTree(it) }.isSuccess }
                .map { it.name }
                .sorted()
    }
}
