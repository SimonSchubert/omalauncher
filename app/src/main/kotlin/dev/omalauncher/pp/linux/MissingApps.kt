package dev.omalauncher.pp.linux

import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MissingApp(
    val name: String,
    val fromAur: Boolean,
    val imported: Boolean,
)

@MainThread
class MissingApps(
    private val imported: LinuxAppList,
    private val pacman: Pacman,
    private val neededByWidgets: () -> Collection<String>,
) {
    var installing by mutableStateOf(false)
        private set

    var repoJob by mutableStateOf<JobState>(JobState.Idle)
        private set

    suspend fun count(): Int = names().size

    suspend fun find(): List<MissingApp> {
        val missing = names()
        val fromImport = withContext(Dispatchers.IO) { imported.keepOnly(missing.toSet()) }
        return describe(missing, fromImport, pacman.inRepos(missing))
    }

    suspend fun forgetImported() {
        withContext(Dispatchers.IO) { imported.forget() }
        pacman.revision.intValue++
    }

    suspend fun install(apps: List<MissingApp>) {
        if (installing) return
        installing = true
        try {
            val (aur, repo) = apps.partition { it.fromAur }
            if (repo.isNotEmpty()) pacman.installAll(repo.map { it.name }) { repoJob = it }
            for (app in aur) pacman.installFromAur(app.name)
        } finally {
            installing = false
        }
    }

    private suspend fun names(): List<String> {
        val needed = neededByWidgets()
        return withContext(Dispatchers.IO) { pacman.notInstalled(imported.read() + needed) }
    }

    companion object {
        internal fun describe(
            missing: List<String>,
            imported: List<String>,
            inRepos: Set<String>?,
        ): List<MissingApp> =
            missing
                .map { MissingApp(it, fromAur = inRepos != null && it !in inRepos, imported = it in imported) }
                .sortedWith(compareBy({ it.fromAur }, { it.name }))
    }
}
