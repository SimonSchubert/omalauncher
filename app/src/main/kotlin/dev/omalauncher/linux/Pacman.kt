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

data class Package(
    val name: String,
    val version: String,
    val description: String,
    val repo: String?,
    val installed: Boolean,
)

class Pacman(
    private val context: Context,
    private val proot: Proot,
) {
    val lock = Mutex()

    val states = mutableStateMapOf<String, JobState>()

    val revision = mutableIntStateOf(0)

    /** `-Rns base` would take pacman and bash with it; pacman refuses to remove what something else requires. */
    private val alpine = proot.distro == LinuxDistro.Alpine
    val core = if (alpine) {
        ALPINE_PACKAGES.toSet() + setOf("alpine-base", "alpine-baselayout", "alpine-keys", "alpine-release", "apk-tools", "busybox", "musl-utils")
    } else {
        CORE_PACKAGES + setOf("base", "archlinuxarm-keyring")
    }

    private val localDb = File(proot.rootfs, "var/lib/pacman/local")

    suspend fun search(query: String): List<Package> =
        coroutineScope {
            val q = query.trim()
            if (alpine) {
                if (q.isEmpty()) return@coroutineScope emptyList()
                val installed = alpinePackages("apk info -v").mapTo(HashSet()) { it.name }
                val lower = q.lowercase()
                return@coroutineScope alpinePackages("apk search --description -- ${shellQuote(q)}", installed)
                    .sortedWith(compareBy({ it.name != lower }, { !it.name.startsWith(lower) }, { it.name }))
                    .take(MAX_RESULTS)
            }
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

    /**
     * Every installed package's name, from the local database's directory names:
     * `name-pkgver-pkgrel`, where neither version part may contain a dash.
     */
    private suspend fun localNames(): Set<String> =
        withContext(Dispatchers.IO) {
            localDb.list().orEmpty().mapTo(HashSet()) { it.substringBeforeLast('-').substringBeforeLast('-') }
        }

    suspend fun installed(): List<Package> =
        if (alpine) {
            val world = withContext(Dispatchers.IO) {
                File(proot.rootfs, "etc/apk/world").readLines().map { it.takeWhile { ch -> ch !in "@<>=~" } }.toSet()
            }
            alpinePackages("apk info -v").filter { it.name in world }.map { it.copy(installed = true) }
        } else withContext(Dispatchers.IO) {
            localDb
                .listFiles()
                .orEmpty()
                .mapNotNull { dir ->
                    val fields = runCatching { parseDesc(File(dir, "desc").readLines()) }.getOrNull() ?: return@mapNotNull null
                    // %REASON% 1 = installed as a dependency; explicit packages have no entry.
                    if (fields["REASON"] == "1") return@mapNotNull null
                    val name = fields["NAME"] ?: return@mapNotNull null
                    Package(name, fields["VERSION"].orEmpty(), fields["DESC"].orEmpty(), null, installed = true)
                }.sortedBy { it.name }
        }

    /** A local db `desc` file: `%KEY%` lines, each followed by its value (first line kept). */
    private fun parseDesc(lines: List<String>): Map<String, String> {
        val fields = HashMap<String, String>()
        for (i in lines.indices) {
            val key = lines[i]
            if (key.length > 2 && key.startsWith('%') && key.endsWith('%')) fields[key.trim('%')] = lines.getOrNull(i + 1).orEmpty()
        }
        return fields
    }

    suspend fun install(pkg: Package) =
        if (alpine) {
            run(pkg.name, R.string.linux_job_installing, "apk add -- ${shellQuote(pkg.name)}")
        } else if (pkg.repo == AUR) {
            run(pkg.name, R.string.linux_job_building, "/usr/local/lib/aur/install.sh ${shellQuote(pkg.name)}")
        } else {
            run(pkg.name, R.string.linux_job_installing, pacmanInstall(listOf(pkg.name)))
        }

    fun managed(): List<Managed> {
        if (alpine) return emptyList()
        val dir = File(proot.rootfs, "usr/local/lib/aur")
        return listOf(
            "install.sh" to File(dir, "install.sh"),
            "fakeroot" to File(dir, "bin/fakeroot"),
            "yay" to File(proot.rootfs, "usr/local/bin/yay"),
        ).map { (asset, target) ->
            Managed.asset(context, "aur/$asset", target, Policy.Owned, executable = true)
        }
    }

    suspend fun remove(name: String) = run(
        name,
        R.string.linux_job_removing,
        if (alpine) "apk del -- ${shellQuote(name)}" else "pacman -Rns --noconfirm ${shellQuote(name)}",
    )

    private suspend fun alpinePackages(script: String, installed: Set<String> = emptySet()): List<Package> =
        output(script).lineSequence().mapNotNull { line ->
            val fields = ALPINE_PACKAGE.matchEntire(line)?.groupValues ?: return@mapNotNull null
            Package(fields[1], fields[2], fields[3], null, fields[1] in installed)
        }.toList()

    private val shell = GuestShell(proot)

    private suspend fun output(script: String): String =
        runCatching { shell.run(script, timeoutSeconds = 30).out }.getOrElse {
            Log.w(TAG, "package query failed", it)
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
        private val ALPINE_PACKAGE = Regex("(.+)-([0-9][\\w.+~]*-r\\d+)(?: - (.*))?")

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
