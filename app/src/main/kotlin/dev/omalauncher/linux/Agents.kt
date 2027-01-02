package dev.omalauncher.linux

import android.util.Log
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.R
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

internal const val AGENT_ENTRY = "agent-"

/**
 * A coding agent CLI, installed the way Omarchy's omarchy-default-agent does it: via mise, or with its
 * [own] installer when mise has no package for it.
 */
data class Agent(
    val bin: String,
    val name: String,
    @StringRes val description: Int,
    val pkg: String,
    val command: String = bin,
    /** Whether mise needs node to install it: npm packages run their postinstall scripts with it. */
    val node: Boolean = pkg.startsWith("npm:"),
    val own: OwnInstaller? = null,
) {
    val windowAlias get() = bin.split('-').joinToString("") { it.replaceFirstChar(Char::uppercase) } + "Window"
}

data class OwnInstaller(
    val install: String,
    val update: String,
    val remove: String,
    /**
     * A file, from the guest home, that is there once the install is complete. The installer puts the
     * command in place before it builds what the command needs, so the command alone can be an install
     * that stopped halfway.
     */
    val done: String,
)

/**
 * Hermes keeps what its installer and updater downloaded (pnpm's store and uv's wheels): 140 MB after an install
 * and 600 MB after an update, needed by neither once they are done. What it runs from is linked out of them,
 * and stays.
 */
const val HERMES_CLEANUP = "rm -rf ~/.hermes/cache/pnpm ~/.hermes/cache/uv"

/**
 * Omarchy's agent list (omarchy-default-agent), limited to ones mise can install on arm64, plus Hermes,
 * which Omarchy also installs with Hermes's own installer.
 */
val AGENTS =
    listOf(
        Agent("claude", "Claude Code", R.string.linux_agent_claude, "claude"),
        // mise installs OpenCode 2 from npm (@opencode/cli).
        Agent("opencode", "OpenCode", R.string.linux_agent_opencode, "opencode", node = true),
        Agent("codex", "Codex", R.string.linux_agent_codex, "codex"),
        Agent("grok", "Grok", R.string.linux_agent_grok, "npm:@xai-official/grok"),
        Agent("copilot", "GitHub Copilot", R.string.linux_agent_copilot, "copilot"),
        Agent("crush", "Crush", R.string.linux_agent_crush, "crush"),
        Agent("cursor-agent", "Cursor CLI", R.string.linux_agent_cursor, "cursor-agent[minimum_release_age=0s]"),
        Agent("agy", "Antigravity", R.string.linux_agent_antigravity, "antigravity-cli"),
        Agent("pi", "Pi", R.string.linux_agent_pi, "pi"),
        Agent(
            "hermes",
            "Hermes",
            R.string.linux_agent_hermes,
            pkg = "",
            // As Omarchy starts it: without asking before each command it runs.
            command = "hermes --yolo",
            own =
                OwnInstaller(
                    // Without the browser and computer-use extras: Playwright's Chromium has no place on a phone.
                    install =
                        "curl -fsSL https://hermes-agent.nousresearch.com/install.sh | " +
                            "bash -s -- --non-interactive --skip-browser --skip-computer-use && $HERMES_CLEANUP",
                    // The downloads go even when the update fails, as with mise's.
                    update = "{ hermes update --yes; ok=\$?; $HERMES_CLEANUP; [ \$ok -eq 0 ]; }",
                    // Its own uninstall stops what it left running and takes the program, but keeps the 1.7 GB
                    // of runtimes and caches it downloaded next to the user's settings, keys and memories,
                    // which stay as with the other agents. Best effort: a broken install can't run it.
                    remove =
                        "{ hermes uninstall --yes </dev/null || true; } && " +
                            "rm -rf ~/.hermes/hermes-agent ~/.hermes/tools ~/.hermes/cache ~/.hermes/installs " +
                            "~/.local/bin/hermes ~/.local/bin/hermes-acp ~/.local/bin/hermes-agent",
                    done = ".hermes/hermes-agent/.hermes-bootstrap-complete",
                ),
        ),
        Agent("omp", "Oh My Pi", R.string.linux_agent_omp, "github:can1357/oh-my-pi"),
        Agent("ori", "Ori", R.string.linux_agent_ori, "github:OpenRouterLabs/ori-releases", command = "ori code"),
        Agent(
            "muse",
            "Muse Code",
            R.string.linux_agent_muse,
            // Meta's launcher fetches and updates the native binary for this platform.
            "http:muse[url=https://api.meta.ai/muse-launcher.sh,bin=muse,version_list_url=https://api.meta.ai/muse-code/channels/muse-stable,version_json_path=.version]",
        ),
        Agent("kimi", "Kimi", R.string.linux_agent_kimi, "npm:@moonshot-ai/kimi-code"),
        // mise installs Qwen Code from npm.
        Agent("qwen", "Qwen Code", R.string.linux_agent_qwen, "qwen", node = true),
        // Its postinstall builds better-sqlite3, which npm skips unless allowed.
        Agent("mcode", "MiniMax Code", R.string.linux_agent_mcode, "npm:@minimax-ai/code[allow_builds=better-sqlite3]"),
        Agent(
            "kiro-cli",
            "Kiro CLI",
            R.string.linux_agent_kiro,
            // Kiro publishes per-platform archives behind a manifest of the stable release.
            "http:kiro-cli[platforms_linux_x64_url=https://prod.download.cli.kiro.dev/stable/{{version}}/kirocli-x86_64-linux.tar.gz," +
                "platforms_linux_arm64_url=https://prod.download.cli.kiro.dev/stable/{{version}}/kirocli-aarch64-linux.tar.gz," +
                "version_list_url=https://prod.download.cli.kiro.dev/stable/latest/manifest.json,version_json_path=.version]",
            command = "kiro-cli chat",
        ),
        Agent("kilo", "Kilo", R.string.linux_agent_kilo, "npm:@kilocode/cli"),
        Agent(
            "devin",
            "Devin CLI",
            R.string.linux_agent_devin,
            // Cognition publishes per-platform archives behind a manifest of the current release.
            "http:devin[platforms_linux_x64_url=https://static.devin.ai/cli/{{ version }}/devin-{{ version }}-x86_64-unknown-linux.tar.gz," +
                "platforms_linux_arm64_url=https://static.devin.ai/cli/{{ version }}/devin-{{ version }}-aarch64-unknown-linux.tar.gz," +
                "bin_path=bin,version_list_url=https://static.devin.ai/cli/current/manifest.json,version_json_path=.version]",
        ),
        // From npm; every Amp release has a prerelease-style version (0.0.<n>-g<hash>), which mise skips unless told.
        Agent("amp", "Amp", R.string.linux_agent_amp, "amp[prerelease=true]", node = true),
        Agent("commandcode", "Command Code", R.string.linux_agent_commandcode, "npm:command-code"),
        Agent(
            "vibe",
            "Mistral Vibe",
            R.string.linux_agent_vibe,
            pkg = "",
            own =
                OwnInstaller(
                    install = "curl -LsSf https://mistral.ai/vibe/install.sh | bash",
                    update = "curl -LsSf https://mistral.ai/vibe/install.sh | bash",
                    remove = "uv tool uninstall mistral-vibe || true",
                    done = ".local/share/uv/tools/mistral-vibe/uv-receipt.toml",
                ),
        ),
    )

fun agentOfTool(tool: String): Agent? = AGENTS.firstOrNull { it.own == null && it.pkg.substringBefore('[') == tool }

/**
 * Brings mise itself up to date. Which backend a tool installs from is built into mise, and an old mise
 * breaks when a tool moves: OpenCode 2 left GitHub releases for npm, and mise 2026.10.8 still looked for
 * it on GitHub (404). Best effort, since the old mise may still manage.
 */
const val MISE_SELF_UPDATE = "{ mise self-update -y || true; }"

/**
 * `mise prune -y`, but deleting the unused versions itself first: under proot, mise can't delete a version
 * with a hard link in it (OpenCode's npm postinstall makes one), stops at "Directory not empty", and leaves
 * 255 MB behind. `mise ls --prunable` keeps versions a running program started from, like prune does.
 * proot's stand-in for the hard link (`.l2s.*`) can come back while the first `rm -rf` empties the folder, so
 * it tries up to three times (#196).
 */
const val MISE_PRUNE =
    "{ mise ls --prunable --json | sed -n 's/.*\"install_path\": \"\\([^\"]*\\)\".*/\\1/p' | " +
        "while read -r p; do case \"\$p\" in */mise/installs/*) for i in 1 2 3; do rm -rf \"\$p\" 2>/dev/null && break; done ;; esac; done; " +
        "mise prune -y; }"

/**
 * Downloads and caches are only needed during installs and upgrades; storage on phones is tight. npm-backed
 * agents leave npm's cache behind too (125 MB after one update).
 */
const val MISE_CLEANUP = "mise cache clear && rm -rf ~/.local/share/mise/downloads ~/.npm/_cacache"

const val MISE_GLOBAL_CONFIG = ".config/mise/config.toml"

private val OPENCODE_TABLE = Regex("""\s*opencode\s*=\s*\{(.*)\}\s*""")
private val OPENCODE_NPM_BUILDS = Regex("""allow_builds\s*=\s*\[\s*"@opencode/cli"\s*\]\s*,?""")
private val VERSION_ONLY = Regex("""version\s*=\s*("[^"]*")""")

fun withoutOpenCodeNpmOptions(config: String): String =
    config.lines().joinToString("\n") { line ->
        val table = OPENCODE_TABLE.matchEntire(line) ?: return@joinToString line
        if (!OPENCODE_NPM_BUILDS.containsMatchIn(table.groupValues[1])) return@joinToString line
        val rest = table.groupValues[1].replace(OPENCODE_NPM_BUILDS, "").trim().trim(',').trim()
        val version = VERSION_ONLY.matchEntire(rest)
        if (version != null) "opencode = ${version.groupValues[1]}" else "opencode = { $rest }"
    }

val OWN_UPDATES =
    AGENTS.mapNotNull { it.own }.joinToString(" && ") { "if [ -e ~/${it.done} ]; then ${it.update}; fi" }

val MISE_NODE_FOR_AGENTS =
    AGENTS.filter { it.node }.joinToString(" ", prefix = "if [ -z \"\$(mise ls -g node)\" ] && [ -n \"\$(mise ls -g ", postfix = ")\" ]; then mise use -g node@lts; fi") {
        shellQuote(it.pkg)
    }

/**
 * Starts [agentBin] with a first prompt; OpenCode takes it as --prompt, Antigravity and Copilot as -i (they
 * refuse a bare argument), the others as an argument. Hermes takes it as its chat's --query, which in a
 * terminal stays open after the answer, with --yolo as Omarchy starts it.
 * Ori's agent is `ori code`, which stays open only with --interactive. Kimi takes a prompt only in
 * print mode, so the session it ran in is continued after the answer. Qwen Code and Kilo bind it to
 * an option, MiniMax Code, Kiro, Devin and Command Code take it after --, and Amp reads its first
 * message from stdin (an argument would be one turn that exits), as Omarchy's omarchy-agent starts them.
 * [readOnly], for reading something untrusted: Claude Code and Antigravity start in plan mode, where they
 * can read but not run commands or change files whatever the user's settings say. Hermes starts with its
 * file tools alone (-t file): no terminal, web or browser, so it can read and write files but not run or
 * send anything. Leaving out --yolo isn't enough: its approvals default to "smart", where its own model
 * approves a dangerous command, and other commands never ask. The others have no flag for that we can
 * rely on inside proot, and only have the prompt.
 */
fun agentInvocation(
    agentBin: String,
    prompt: String,
    readOnly: Boolean = false,
): String {
    // A prompt starting with a dash would be read as an option (claude --settings=... runs hooks); a space in front isn't.
    val quoted = shellQuote(if (prompt.startsWith("-")) " $prompt" else prompt)
    return when {
        agentBin == "opencode" -> "$agentBin --prompt $quoted"
        agentBin == "copilot" -> "$agentBin -i $quoted"
        agentBin == "hermes" && readOnly -> "hermes chat -t file --query=$quoted"
        agentBin == "hermes" -> "hermes chat --yolo --query=$quoted"
        agentBin == "claude" && readOnly -> "$agentBin --permission-mode plan $quoted"
        agentBin == "ori" -> "ori code --interactive --prompt $quoted"
        agentBin == "kimi" -> "kimi --prompt $quoted && kimi --continue"
        agentBin == "agy" && readOnly -> "$agentBin --mode plan -i $quoted"
        agentBin == "agy" -> "$agentBin -i $quoted"
        agentBin == "qwen" -> "qwen --prompt-interactive=$quoted"
        agentBin == "kilo" -> "kilo --prompt=$quoted"
        agentBin == "kiro-cli" -> "kiro-cli chat -- $quoted"
        agentBin == "mcode" || agentBin == "devin" || agentBin == "commandcode" -> "$agentBin -- $quoted"
        agentBin == "amp" -> "printf '%s\\n' $quoted | amp"
        else -> "$agentBin $quoted"
    }
}

class AgentStore(
    private val proot: Proot,
    private val text: (Int, String) -> String,
    private val onChanged: () -> Unit,
) {
    private val mise get() = File(proot.home, ".local/bin/mise")
    private val shims get() = File(proot.home, ".local/share/mise/shims")

    val states = mutableStateMapOf<String, JobState>()

    /**
     * Shims are symlinks to a guest path (/root/.local/bin/mise), so don't follow them from the host. An agent
     * with its own installer is there once that finished.
     */
    fun isInstalled(agent: Agent) =
        if (agent.own != null) File(proot.home, agent.own.done).exists() else Files.exists(File(shims, agent.bin).toPath(), LinkOption.NOFOLLOW_LINKS)

    private val preferredFile get() = File(proot.launcherConfig, "agent")
    private var preferred by mutableStateOf<String?>(null)

    @WorkerThread
    fun load() {
        preferred = runCatching { preferredFile.readText().trim() }.getOrNull()
        refresh()
    }

    var installed by mutableStateOf<List<Agent>>(emptyList())
        private set

    private fun refresh() {
        installed = AGENTS.filter { isInstalled(it) }
    }

    val default: Agent? get() = installed.firstOrNull { it.bin == preferred } ?: installed.firstOrNull()

    fun choose(agent: Agent) {
        preferred = agent.bin
        runCatching {
            preferredFile.parentFile?.mkdirs()
            preferredFile.writeText(agent.bin + "\n")
        }.onFailure { Log.w("agents", "cannot save the default agent", it) }
    }

    suspend fun install(agent: Agent): Boolean =
        try {
            run(agent, R.string.linux_job_installing) { installScript(agent) }
        } finally {
            if (isInstalled(agent)) onInstalled(agent)
        }

    fun installScript(agent: Agent) =
        agent.own?.install
            ?: buildString {
                append(if (mise.exists()) "$MISE_SELF_UPDATE && " else "curl -fsSL https://mise.run | sh && ")
                if (agent.node) append("mise use -g node@lts && ")
                append("mise use -g ${shellQuote(agent.pkg)} && $MISE_CLEANUP")
            }

    /** Call after [installScript] succeeded: makes the agent show up in the drawer. */
    fun onInstalled(agent: Agent) {
        refresh()
        onChanged()
    }

    /**
     * mise locks its config and its installs while it works, and a second `mise use` at the same time fails on
     * the lock: installs, removals and system updates take this first, one at a time, the others waiting.
     */
    val lock = Mutex()

    var release: (Agent) -> Boolean = { false }

    /**
     * mise keeps a version that a running program started from, so an agent still open in a window or terminal
     * stays installed, out of mise's config; the row then says to close it, instead of looking untouched. What
     * the launcher runs itself (Voice) is stopped first.
     */
    suspend fun remove(agent: Agent): Boolean {
        if (release(agent)) delay(1500)
        val ok =
            try {
                run(agent, R.string.linux_job_removing) { agent.own?.remove ?: "mise unuse -g ${shellQuote(agent.pkg)} && $MISE_PRUNE" }
            } finally {
                refresh()
                onChanged()
            }
        if (ok && isInstalled(agent)) states[agent.bin] = JobState.Failed(listOf(text(R.string.agents_still_running, agent.name)))
        return ok && !isInstalled(agent)
    }

    fun managed(): List<Managed> =
        installed.map { agent ->
            Managed.text(File(proot.applications, "$AGENT_ENTRY${agent.bin}.desktop"), Policy.Owned) {
                "[Desktop Entry]\nType=Application\nName=${agent.name}\nTerminal=true\nExec=${agent.command}\nIcon=${bundledIcon("agent-${agent.bin}")}\n"
            }
        } + codexConfig()

    /**
     * Codex starts a shared background server and reads its start time with `ps`; when that fails, Codex
     * refuses to start ("failed to read start time for pid-managed app server", rerun with --no-daemon).
     * Proot kills that server with its window anyway, so don't start it. Codex's sandbox can't run either:
     * before calling bwrap it looks up its socket directory in /proc/self/mountinfo, which is Android's
     * under proot, and fails every command ("cannot establish app-server socket mount isolation"). The
     * bwrap shim drops the sandbox anyway, so full access is what Codex already had. A system layer, so
     * the user's ~/.codex/config.toml stays theirs and can change both.
     */
    private fun codexConfig() =
        if (installed.none { it.bin == "codex" }) {
            emptyList()
        } else {
            listOf(
                Managed.text(File(proot.rootfs, "etc/codex/config.toml"), Policy.Owned) {
                    "# Written by the launcher.\nsandbox_mode = \"danger-full-access\"\n\n[features]\ndaemon_auto_start = false\n"
                },
            )
        }

    private suspend fun run(
        agent: Agent,
        @StringRes action: Int,
        script: () -> String,
    ): Boolean {
        val publish: (JobState) -> Unit = { states[agent.bin] = it }
        val waiting = JobState.Working(R.string.linux_job_waiting, emptyList())
        publish(waiting)
        val (ok, _) =
            try {
                lock.withLock { proot.trackedJob(action, withContext(Dispatchers.IO) { script() }, publish = publish) }
            } catch (e: CancellationException) {
                if (states[agent.bin] === waiting) states.remove(agent.bin)
                throw e
            }
        Log.i("agents", "${agent.bin}: ${if (ok) "ok" else "failed"}")
        return ok
    }
}
