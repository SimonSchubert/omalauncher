package dev.omalauncher.linux

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.R
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapObjects
import dev.omalauncher.upgrade.strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "updates"

private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

private const val RETRY_MS = 15 * 60 * 1000L

data class ToolUpdate(
    val name: String,
    val current: String,
    val latest: String,
)

data class PendingUpdates(
    /** Each as "name old → new"; a result saved before versions were kept has just names. */
    val packages: List<String>,
    val tools: List<ToolUpdate>,
    val checkedAt: Long,
    @StringRes val error: Int? = null,
) {
    val count get() = packages.size + tools.size
}

/** Updating is one job the user starts, never automatic: Arch upgrades are big and now and then need attention. */
class SystemUpdates(
    private val proot: Proot,
    private val pacman: Pacman,
    private val agents: AgentStore,
) {
    private val file = File(proot.filesDir, "updates.json")

    var pending by mutableStateOf<PendingUpdates?>(null)
        private set

    var checking by mutableStateOf(false)
        private set

    var job by mutableStateOf<JobState>(JobState.Idle)
        private set

    fun load() {
        val data = Versioned.readFile(file, VERSION) ?: return
        pending =
            PendingUpdates(
                packages = data.optJSONArray("packages")?.strings().orEmpty(),
                tools =
                    data.optJSONArray("tools")?.mapObjects { ToolUpdate(it.getString("name"), it.getString("current"), it.getString("latest")) }.orEmpty(),
                checkedAt = data.optLong("checkedAt"),
            )
    }

    fun forget() {
        file.delete()
        pending = null
        job = JobState.Idle
        lastAttempt = 0L
    }

    private var lastAttempt = 0L

    suspend fun check(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (checking || job is JobState.Working) return
        if (!force && (now - (pending?.checkedAt ?: 0L) < CHECK_INTERVAL_MS || now - lastAttempt < RETRY_MS)) return
        lastAttempt = now
        checking = true
        try {
            val result = withContext(Dispatchers.IO) { runCheck() }
            pending = result
            if (result.error == null) withContext(Dispatchers.IO) { save(result) }
        } finally {
            checking = false
        }
    }

    private fun runCheck(): PendingUpdates {
        val out = StringBuilder()
        val alpine = proot.distro == LinuxDistro.Alpine
        val script = if (alpine) "apk --no-cache version -l '<'" else CHECK_SCRIPT
        val code = runCatching { proot.run(script) { out.appendLine(it) } }.getOrElse { -1 }
        val text = out.toString()
        val now = System.currentTimeMillis()
        if (code != 0 || "#pacman-error" in text) {
            Log.w(TAG, "check failed ($code): ${text.takeLast(300)}")
            return PendingUpdates(pending?.packages.orEmpty(), pending?.tools.orEmpty(), pending?.checkedAt ?: 0L, error = R.string.linux_updates_unreachable)
        }
        if (alpine) {
            val packages = text.lineSequence().filter { it.contains(" < ") }.map { it.trim().replace(Regex("\\s+<\\s+"), " → ") }.toList()
            return PendingUpdates(packages, emptyList(), now)
        }
        val packages =
            text
                .substringAfter("#pacman\n")
                .substringBefore("#mise")
                .lines()
                .map { it.trim() }
                .filter { it.contains(" -> ") }
                .map { it.replace(" -> ", " → ") }
        return PendingUpdates(packages, parseMise(text.substringAfter("#mise\n", "")), now)
    }

    /** `mise outdated --json`: `{tool: {current, latest, ...}}`, named after the agent it is. */
    private fun parseMise(json: String): List<ToolUpdate> {
        val root = runCatching { JSONObject(json.trim().ifEmpty { "{}" }) }.getOrElse { return emptyList() }
        return root.keys().asSequence().mapNotNull { key ->
            val o = root.optJSONObject(key) ?: return@mapNotNull null
            val latest = o.optString("latest").ifEmpty { return@mapNotNull null }
            val name = AGENTS.firstOrNull { it.pkg == key || it.pkg == o.optString("name") }?.name ?: key
            ToolUpdate(name, o.optString("current").ifEmpty { "?" }, latest)
        }.toList()
    }

    private fun save(p: PendingUpdates) {
        val data =
            JSONObject()
                .put("packages", JSONArray(p.packages))
                .put("tools", JSONArray(p.tools.map { JSONObject().put("name", it.name).put("current", it.current).put("latest", it.latest) }))
                .put("checkedAt", p.checkedAt)
        runCatching { Versioned.writeFile(file, VERSION, data) }
    }

    suspend fun updateAll(): Boolean {
        if (job is JobState.Working) return false
        // mise's too, as agents install and remove with it: mise's first, as agent jobs never take pacman's.
        job = JobState.Working(R.string.linux_job_waiting, emptyList())
        val script = if (proot.distro == LinuxDistro.Alpine) "apk upgrade --update-cache" else UPDATE_SCRIPT
        val (ok, _) = agents.lock.withLock { proot.trackedJob(R.string.linux_job_updating, script, pacman.lock) { job = it } }
        withContext(Dispatchers.IO) { agents.load() }
        check(force = true)
        return ok
    }

    internal companion object {
        private const val VERSION = 1

        /**
         * pacman against a private copy of the sync databases in /tmp (what checkupdates does,
         * without fakeroot): the real ones stay as they are, so this can't cause a partial
         * upgrade and never waits on pacman's lock. Then mise, if it's installed. A check Android killed
         * leaves its own lock behind in /tmp, which outlives it until Linux restarts; [check] never runs
         * two at once, so a lock no pacman holds is that leftover and goes (#322).
         */
        val CHECK_SCRIPT =
            """
            t=/tmp/omalauncher-updates
            mkdir -p "${'$'}t"
            ln -sfn /var/lib/pacman/local "${'$'}t/local"
            pgrep -x pacman >/dev/null || rm -f "${'$'}t/db.lck"
            if pacman -Sy --dbpath "${'$'}t" --logfile /dev/null >/dev/null 2>&1; then
              echo '#pacman'
              pacman -Qu --dbpath "${'$'}t" 2>/dev/null
            else
              echo '#pacman-error'
            fi
            echo '#mise'
            if command -v mise >/dev/null; then mise outdated --json 2>/dev/null; fi
            true
            """.trimIndent()

        /**
         * Databases refreshed (-Syy) even if pacman thinks they're current: mirrors lag each other. The old
         * versions go even when one tool fails to upgrade, or every updated agent stays installed twice
         * (1.1 GB); the tool that failed keeps its old version, since its config still selects it.
         */
        val UPDATE_SCRIPT =
            "pacman -Syyu --noconfirm && $CLEAN_PACMAN_CACHE && " +
                "if command -v mise >/dev/null; then $MISE_SELF_UPDATE && $MISE_NODE_FOR_AGENTS && mise upgrade; " +
                "ok=\$?; $MISE_PRUNE; $MISE_CLEANUP; [ \$ok -eq 0 ]; fi && $OWN_UPDATES"
    }
}
