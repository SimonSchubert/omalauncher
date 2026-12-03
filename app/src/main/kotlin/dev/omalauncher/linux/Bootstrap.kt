package dev.omalauncher.linux

import android.content.Context
import android.net.ConnectivityManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.annotation.StringRes
import dev.omalauncher.R
import dev.omalauncher.system.CountingInputStream
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.widgets.lang.hex
import dev.omalauncher.net.openHttp
import dev.omalauncher.upgrade.Provisioner
import dev.omalauncher.upgrade.StepJournal
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

private const val TAG = "bootstrap"
private const val ROOTFS_URL = "http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz"
private const val TARBALL = "ArchLinuxARM-aarch64-latest.tar.gz"
private const val ALPINE_TARBALL = "alpine-minirootfs-3.24.4-armv7.tar.gz"
private const val ALPINE_REPO = "https://dl-cdn.alpinelinux.org/alpine/v3.24"
private const val ALPINE_SHA256 = "2054061dafea7fe4cd38015701ee77119e780dd0382d0c32fad56986fe31b699"
internal val ALPINE_PACKAGES = listOf(
    "bash", "foot", "font-dejavu", "fontconfig", "xkbcli",
    "dbus", "pulseaudio", "util-linux",
)

private const val NETWORK_TRIES = 3

private const val FORK_CHECK_SECONDS = 30L

private const val TARBALL_SPACE = 900_000_000L

private const val SYSTEM_SPACE = 2_100_000_000L

private class NoRetry(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

private fun Throwable.outOfSpace() =
    generateSequence(this) { it.cause }.any {
        (it is ErrnoException && it.errno == OsConstants.ENOSPC) || it.message?.contains("ENOSPC") == true
    }

private fun gigabytes(bytes: Long) = "%.1f GB".format(bytes / 1e9)

private val PACKAGES =
    listOf(
        "foot", "ttf-dejavu", "btop", "fastfetch", "ttf-jetbrains-mono", "ttf-nerd-fonts-symbols-mono",
        "neovim", "starship", "eza", "bat", "fd", "ripgrep", "fzf", "zoxide", "tmux", "gum", "jq", "tealdeer",
        "man-db", "less", "dua-cli", "inxi", "whois", "git", "bash-completion", "pulseaudio", "pulseaudio-alsa", "micro",
        // What scripts and the Arch wiki take for granted: `hostname`, and `sudo -u` to run a service as its own user
        // (`su postgres` says the account expired, as Arch locks system accounts).
        "inetutils", "sudo",
    )

/** Omarchy's Winamp-style player; not in Arch's ARM repos, but upstream ships an arm64 build. */
private const val CLIAMP_VERSION = "v2.3.0"
private const val CLIAMP_URL = "https://github.com/bjarneo/cliamp/releases/download/$CLIAMP_VERSION/cliamp-linux-arm64"
private const val CLIAMP_SHA256 = "827b4aa879feecab33ea621dc1460c60ffa765c210b5046d679ce5a4073d2b32"

/** Firmware and kernel modules are useless under proot; pacman never unpacks them. */
private const val NO_EXTRACT = "NoExtract = usr/lib/firmware/* usr/lib/modules/*"

val CORE_PACKAGES = PACKAGES.toSet()

enum class Stage(
    @StringRes val label: Int,
) {
    Download(R.string.linux_stage_download),
    Extract(R.string.linux_stage_extract),
    Configure(R.string.linux_step_configure),
    Packages(R.string.linux_stage_packages),
    Agents(R.string.linux_stage_agents),
}

sealed interface LinuxState {
    data object Checking : LinuxState

    data object NotInstalled : LinuxState

    data class Installing(
        val stage: Stage,
        val step: String,
        val progress: Float?,
        val log: List<String>,
    ) : LinuxState

    data class Failed(
        val stage: Stage,
        val message: String,
        val log: List<String>,
    ) : LinuxState

    data object Installed : LinuxState

    data object Removing : LinuxState
}

private class Step(
    val id: String,
    val stage: Stage,
    @StringRes val label: Int,
    val network: Boolean,
    val optional: Boolean = false,
    val isDone: (() -> Boolean)? = null,
    val run: suspend () -> Unit,
)

class Bootstrap(
    private val context: Context,
    private val proot: Proot,
    private val agents: AgentStore,
    private val pacman: Pacman,
    private val provisioner: Provisioner,
) {
    private val _state = MutableStateFlow<LinuxState>(LinuxState.Checking)
    val state = _state.asStateFlow()

    val isInstalled get() = _state.value == LinuxState.Installed

    val wanted get() = journal.setupComplete || choiceFile.exists()

    private val _updates = MutableStateFlow<JobState>(JobState.Idle)
    val updates = _updates.asStateFlow()

    private val log = OutputTail(200)
    private val alpine = proot.distro == LinuxDistro.Alpine
    private val tarballName = if (alpine) ALPINE_TARBALL else TARBALL
    private val tarballSpace = if (alpine) 4_000_000L else TARBALL_SPACE
    private val systemSpace = if (alpine) 300_000_000L else SYSTEM_SPACE
    private val downloadLabel = if (alpine) R.string.linux_alpine_download else R.string.linux_step_download
    private val journal = StepJournal(File(proot.filesDir, if (alpine) "alpine-steps.json" else "rootfs-steps.json"))

    private val choiceFile get() = File(proot.filesDir, if (alpine) "setup-alpine" else "setup-agents")

    val chosenAgents: List<Agent>
        get() = runCatching { choiceFile.readLines() }.getOrDefault(emptyList()).mapNotNull { bin -> AGENTS.find { it.bin == bin } }

    fun choose(picked: List<Agent>) {
        proot.filesDir.mkdirs()
        choiceFile.writeText(picked.joinToString("") { it.bin + "\n" })
    }

    private var stage = Stage.Download
    private var step = ""

    private val steps = if (alpine) {
        listOf(
            Step("rootfs", Stage.Download, downloadLabel, network = true) { installRootfs() },
            Step("alpine-etc-1", Stage.Configure, R.string.linux_step_configure, network = false) { configure() },
            Step("forks-1", Stage.Configure, R.string.linux_step_forks, network = false, isDone = { journal.setupComplete }) { checkForks() },
            Step("machine-id-1", Stage.Configure, R.string.linux_step_configure, network = false) { writeMachineId() },
            Step("alpine-packages-1", Stage.Packages, R.string.linux_step_packages, network = true) {
                writeResolvConf()
                guest("apk update && apk add " + ALPINE_PACKAGES.joinToString(" "))
            },
            Step("keymap-1", Stage.Packages, R.string.linux_step_keymap, network = false, isDone = { proot.keymap.exists() }) { compileKeymap() },
        )
    } else {
        listOf(
            Step("rootfs", Stage.Download, R.string.linux_step_download, network = true) { installRootfs() },
            Step("etc-2", Stage.Configure, R.string.linux_step_configure, network = false) { configure() },
            Step("forks-1", Stage.Configure, R.string.linux_step_forks, network = false, isDone = { journal.setupComplete }) {
                checkForks()
            },
            Step("machine-id-1", Stage.Configure, R.string.linux_step_configure, network = false) { writeMachineId() },
            Step("keyring-1", Stage.Configure, R.string.linux_step_keyring, network = false) {
                guest("pacman-key --init && pacman-key --populate archlinuxarm")
            },
            // The ALARM image ships a kernel and firmware (~1 GB, split into sub-packages) we can't use.
            Step("no-kernel-1", Stage.Configure, R.string.linux_step_no_kernel, network = false) {
                guest("pacman -Rdd --noconfirm linux-aarch64 \$(pacman -Qq | grep ^linux-firmware); true")
            },
            Step("packages-2", Stage.Packages, R.string.linux_step_packages, network = true) {
                try {
                    guest(pacmanInstall(PACKAGES, refresh = true))
                } catch (e: IllegalStateException) {
                    if (Mirrors.downloadFailed(log.toList())) Mirrors.rotate(proot.rootfs, log.toList())
                    throw e
                }
            },
            Step("keymap-1", Stage.Packages, R.string.linux_step_keymap, network = false, isDone = { proot.keymap.exists() }) { compileKeymap() },
            Step("cliamp-$CLIAMP_VERSION", Stage.Packages, R.string.linux_step_cliamp, network = true) { installCliamp() },
        )
    }

    private fun Step.done() = isDone?.invoke() ?: (id in journal)

    private suspend fun Step.attempt() {
        repeat(if (network) NETWORK_TRIES - 1 else 0) { n ->
            try {
                return run()
            } catch (e: Exception) {
                if (e is NoRetry || e is CancellationException) throw e
                log.add(text(R.string.linux_log_retrying, "${e.message}", n + 2, NETWORK_TRIES))
                kotlinx.coroutines.delay(5_000L * (n + 1))
            }
        }
        run()
    }

    suspend fun run() =
        withContext(Dispatchers.IO) {
            try {
                when {
                    journal.setupComplete -> update()
                    !choiceFile.exists() -> {
                        _state.value = LinuxState.NotInstalled
                        if (proot.rootfs.exists()) runCatching { LauncherData.deleteTree(proot.rootfs) }.onFailure { Log.e(TAG, "leftover rootfs", it) }
                        return@withContext
                    }
                    else -> setup()
                }
                _state.value = LinuxState.Installed
            } catch (e: Throwable) {
                if (cancelled) {
                    Log.i(TAG, "setup cancelled")
                    return@withContext
                }
                Log.e(TAG, "setup failed", e)
                _state.value = LinuxState.Failed(stage, e.message ?: e.toString(), log.toList())
            }
        }

    fun installedWhileStopped(): Boolean {
        if (!journal.setupComplete) return false
        _state.value = LinuxState.Installed
        return true
    }

    @Volatile private var cancelled = false

    @Volatile private var connection: HttpURLConnection? = null

    val cancellable get() = !journal.setupComplete && !cancelled

    /**
     * Stops an install that hasn't completed: the download and the unpack stop at their next block. The caller kills
     * guest commands, waits for [run] to return, then calls [remove]. False when there's nothing to cancel.
     */
    fun cancel(): Boolean {
        if (!cancellable) return false
        cancelled = true
        connection?.disconnect()
        return true
    }

    private fun checkCancelled() {
        if (cancelled) throw CancellationException("cancelled")
    }

    suspend fun install(picked: List<Agent>) {
        if (alpine) {
            proot.filesDir.mkdirs()
            choiceFile.createNewFile()
        } else {
            choose(picked)
        }
        run()
    }

    /**
     * Deletes the rootfs and what we recorded about it. Callers stop guest
     * processes first. Launcher data (themes, widgets) lives outside it and stays.
     */
    suspend fun remove() =
        withContext(Dispatchers.IO) {
            _state.value = LinuxState.Removing
            backlog = emptyList()
            pacman.lock.withLock {
                try {
                    LauncherData.deleteTree(proot.rootfs)
                } catch (e: Exception) {
                    Log.e(TAG, "rootfs not fully deleted", e)
                }
                journal.reset()
                provisioner.forgetAll()
                choiceFile.delete()
                proot.keymap.delete()
                context.cacheDir.listFiles { f -> f.name.startsWith(tarballName) }?.forEach { it.delete() }
                log.clear()
                cancelled = false
            }
            _state.value = LinuxState.NotInstalled
        }

    private suspend fun setup() {
        for (step in steps) {
            if (step.done()) continue
            checkCancelled()
            report(step.stage, text(step.label))
            try {
                step.attempt()
                journal.mark(step.id)
            } catch (e: Exception) {
                if (!step.optional || e is CancellationException) throw e
                log.add(text(R.string.linux_log_step_failed, text(step.label), "${e.message}"))
            }
        }
        checkCancelled()
        if (!alpine) installAgents()
        journal.completeSetup()
    }

    private suspend fun update() {
        val pending = steps.filterNot { it.done() }
        val blocking = pending.takeWhile { !it.network }
        for (step in blocking) {
            report(step.stage, text(step.label))
            step.run()
            journal.mark(step.id)
        }
        backlog = pending.drop(blocking.size)
    }

    private var backlog: List<Step> = emptyList()

    private val backlogRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun runBacklog() {
        if (!backlogRunning.compareAndSet(false, true)) return
        try {
            runSteps()
        } finally {
            backlogRunning.set(false)
        }
    }

    private suspend fun runSteps() =
        withContext(Dispatchers.IO) {
            val todo = backlog.filterNot { it.done() }
            if (todo.isEmpty()) return@withContext
            for (step in todo) {
                _updates.value = JobState.Working(step.label, emptyList())
                try {
                    pacman.lock.withLock { step.attempt() }
                    journal.mark(step.id)
                } catch (e: Throwable) {
                    Log.w(TAG, "update step ${step.id} failed", e)
                    _updates.value = JobState.Failed(log.toList().takeLast(12) + (e.message ?: e.toString()))
                    return@withContext
                }
            }
            _updates.value = JobState.Idle
        }

    private suspend fun installAgents() {
        val chosen = chosenAgents
        for (agent in chosen) {
            if (agents.isInstalled(agent)) continue
            checkCancelled()
            try {
                report(Stage.Agents, text(R.string.linux_step_agent, agent.name))
                guest(agents.installScript(agent))
                agents.onInstalled(agent)
            } catch (e: IllegalStateException) {
                log.add(text(R.string.linux_log_agent_failed, agent.name))
            }
        }
        chosen.firstOrNull { agents.isInstalled(it) }?.let(agents::choose)
    }

    private fun report(
        stage: Stage,
        step: String,
        progress: Float? = null,
    ) {
        this.stage = stage
        this.step = step
        if (journal.setupComplete && _state.value == LinuxState.Installed) return
        _state.value = LinuxState.Installing(stage, step, progress, log.toList())
    }

    private fun installRootfs() {
        check(!journal.setupComplete) { "refusing to replace a set-up system" }
        LauncherData.deleteTree(proot.rootfs)
        val tarball =
            try {
                obtainTarball()
            } catch (e: Exception) {
                throw if (e.outOfSpace()) outOfSpace(e) else e
            }
        try {
            if (alpine) {
                val digest = MessageDigest.getInstance("SHA-256")
                DigestInputStream(tarball.inputStream(), digest).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (input.read(buffer) != -1) checkCancelled()
                }
                check(digest.digest().hex() == ALPINE_SHA256) { "Alpine root filesystem SHA-256 mismatch" }
            }
            extract(tarball)
        } catch (e: Exception) {
            if (e is NoRetry || e is CancellationException || e.outOfSpace()) {
                runCatching { LauncherData.deleteTree(proot.rootfs) }
                throw if (e is NoRetry || e is CancellationException) e else outOfSpace(e)
            }
            if (tarball.parentFile == context.cacheDir) tarball.delete()
            throw e
        }
        tarball.delete()
    }

    private fun requireSpace(bytes: Long) {
        val free = proot.filesDir.usableSpace
        if (free < bytes) {
            throw NoRetry(text(R.string.linux_error_no_space, gigabytes(bytes), gigabytes(free)))
        }
    }

    private fun outOfSpace(e: Exception) =
        NoRetry(text(R.string.linux_error_out_of_space, gigabytes(tarballSpace + systemSpace)), e)

    /** The server's "latest" moves: a download resumes only while If-Range says it's still the same file. */
    private fun obtainTarball(): File {
        val external = context.getExternalFilesDir(null)?.let { File(it, tarballName) }
        if (external != null && external.exists()) return external
        val target = File(context.cacheDir, tarballName)
        if (target.exists()) return target
        val partial = File(context.cacheDir, "$tarballName.part")
        val validator = File(context.cacheDir, "$tarballName.version")
        requireSpace(tarballSpace - (if (partial.exists()) partial.length() else 0L) + systemSpace)
        report(Stage.Download, text(downloadLabel), 0f)
        val conn = openHttp(if (alpine) "$ALPINE_REPO/releases/armv7/$tarballName" else ROOTFS_URL)
        connection = conn
        try {
            checkCancelled()
            download(conn, partial, validator)
        } finally {
            connection = null
            conn.disconnect()
        }
        checkCancelled()
        check(partial.renameTo(target)) { text(R.string.linux_error_move_download) }
        validator.delete()
        return target
    }

    private fun download(
        conn: HttpURLConnection,
        partial: File,
        validator: File,
    ) {
        val have = if (partial.exists() && validator.exists()) partial.length() else 0L
        if (have > 0) {
            conn.setRequestProperty("Range", "bytes=$have-")
            conn.setRequestProperty("If-Range", validator.readText())
        }
        val resumed = conn.responseCode == HttpURLConnection.HTTP_PARTIAL
        if (conn.responseCode !in 200..299) error(text(R.string.linux_error_http, conn.responseCode))
        val start = if (resumed) have else 0L
        val total = conn.contentLengthLong.let { if (it > 0) it + start else -1L }
        (conn.getHeaderField("ETag") ?: conn.getHeaderField("Last-Modified"))?.let(validator::writeText) ?: validator.delete()
        conn.inputStream.use { input ->
            java.io.FileOutputStream(partial, resumed).use { out ->
                val buf = ByteArray(1 shl 16)
                var done = start
                var lastReport = 0L
                while (true) {
                    checkCancelled()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (done - lastReport > 4 shl 20) {
                        lastReport = done
                        report(
                            Stage.Download,
                            if (total > 0) text(R.string.linux_step_downloaded, done shr 20, total shr 20) else text(R.string.linux_step_downloaded_unknown, done shr 20),
                            if (total > 0) done.toFloat() / total else null,
                        )
                    }
                }
            }
        }
        check(total <= 0 || partial.length() == total) { text(R.string.linux_error_cut_short) }
    }

    private fun extract(tarball: File) {
        report(Stage.Extract, text(R.string.linux_step_extract_start), 0f)
        val root = proot.rootfs
        LauncherData.deleteTree(root)
        requireSpace(systemSpace)
        root.mkdirs()
        journal.reset()
        provisioner.forgetAll()
        val total = tarball.length()
        val counter = CountingInputStream(tarball.inputStream())
        TarArchiveInputStream(GZIPInputStream(BufferedInputStream(counter, 1 shl 16), 1 shl 16)).use { tar ->
            var count = 0
            while (true) {
                checkCancelled()
                val entry = tar.nextEntry ?: break
                val name = entry.name.removePrefix("./").trimEnd('/')
                if (name.isEmpty() || skipEntry(name)) continue
                val file = File(root, name)
                file.parentFile?.mkdirs()
                when {
                    entry.isDirectory -> file.mkdirs()
                    entry.isSymbolicLink -> {
                        file.delete()
                        Os.symlink(entry.linkName, file.path)
                    }
                    // Hard links aren't allowed in app storage; copy the target instead.
                    entry.isLink -> {
                        val target = File(root, entry.linkName.removePrefix("./"))
                        if (target.exists()) target.copyTo(file, overwrite = true)
                    }
                    entry.isFile -> file.outputStream().use { tar.copyTo(it) }
                    else -> continue
                }
                if (!entry.isSymbolicLink) runCatching { Os.chmod(file.path, entry.mode and 0x1ff or 0x180) }
                if (++count % 500 == 0) {
                    report(Stage.Extract, context.resources.getQuantityString(R.plurals.linux_step_extracted, count, count), counter.count.toFloat() / total)
                }
            }
        }
    }

    private fun skipEntry(name: String) =
        name == "boot" ||
            name.startsWith("boot/") ||
            name.startsWith("usr/lib/firmware/") ||
            name.startsWith("usr/lib/modules/") ||
            name.startsWith("dev/")

    private fun writeResolvConf() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val properties = if (alpine) connectivity.getLinkProperties(connectivity.activeNetwork) else null
        File(proot.rootfs, "etc/resolv.conf").apply {
            delete()
            writeText(LinuxDns.resolvConf(properties?.dnsServers.orEmpty(), properties?.domains))
        }
    }

    private fun configure() {
        val root = proot.rootfs
        writeResolvConf()
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        File(root, "etc/locale.conf").writeText("LANG=C.UTF-8\n")
        if (alpine) {
            File(root, "etc/apk/repositories").writeText("$ALPINE_REPO/main\n$ALPINE_REPO/community\n")
            return
        }
        File(root, Mirrors.PATH).writeText(Mirrors.mirrorlist(Mirrors.ordered(Mirrors.country(context))))
        // pacman drops privileges and uses Landlock for downloads; neither works under proot.
        // Its low-speed timeout aborts big packages on slow phone connections, every retry.
        val conf = File(root, "etc/pacman.conf")
        conf.writeText(
            conf
                .readText()
                .replace(Regex("(?m)^(DownloadUser|CheckSpace|DisableSandbox|DisableDownloadTimeout|NoExtract)\\b.*\n"), "")
                .replaceFirst("[options]", "[options]\nDisableSandbox\nDisableDownloadTimeout\n$NO_EXTRACT"),
        )
    }

    /**
     * The image's /etc/machine-id is empty for systemd to fill at first boot, and the guest never boots: D-Bus
     * and what asks it for the machine's id called that invalid. An id that's there is kept.
     */
    private fun writeMachineId() {
        val file = File(proot.rootfs, "etc/machine-id")
        if (runCatching { file.readText() }.getOrDefault("").isBlank()) file.writeText(java.util.UUID.randomUUID().toString().replace("-", "") + "\n")
    }

    private fun compileKeymap() {
        guest(
            "xkbcli compile-keymap --layout us > /tmp/keymap.xkb || " +
                "/usr/lib/xkbcommon/xkbcli-compile-keymap --layout us > /tmp/keymap.xkb",
        )
        // Clients mmap the keymap and parse it as a C string.
        writeAtomically(proot.keymap, proot.hostFile("/tmp/keymap.xkb").readBytes() + 0)
    }

    /**
     * Streamed to disk and hashed on the way: the binary is ~36 MB, and holding it while a buffer
     * doubles needs more heap than small phones give an app (48 MB on a 2 GB Android 10 device).
     */
    private fun installCliamp() {
        val target = File(proot.rootfs, "usr/local/bin/cliamp")
        val tmp = File(target.parentFile, ".cliamp.download")
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = openHttp(CLIAMP_URL, connectTimeout = 10_000, readTimeout = 20_000)
        try {
            conn.useCaches = false
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} for $CLIAMP_URL")
            target.parentFile?.mkdirs()
            DigestInputStream(conn.inputStream, digest).use { input ->
                tmp.outputStream().use { out ->
                    input.copyTo(out, 1 shl 16)
                    out.fd.sync()
                }
            }
        } finally {
            conn.disconnect()
        }
        if (digest.digest().hex() != CLIAMP_SHA256) {
            tmp.delete()
            error(text(R.string.linux_error_cliamp_mismatch, CLIAMP_VERSION))
        }
        tmp.setExecutable(true, false)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            error(text(R.string.linux_error_cant_replace, target))
        }
    }

    /**
     * Runs a pipeline, the smallest guest command that forks. Some custom ROM kernels (4.14, with Android's cgroup v2
     * freezer backported but not its follow-up, upstream 05b289263772) make every fork of a traced process restart
     * forever (#105), and the next step, pacman-key, would hang without a word. Such a phone gets an error naming the cause.
     */
    private fun checkForks() {
        val process = proot.process("echo forks | cat").start()
        val output = StringBuffer()
        val reader = thread(isDaemon = true) { runCatching { process.inputStream.bufferedReader().forEachLine { output.appendLine(it) } } }
        if (process.waitFor(FORK_CHECK_SECONDS, TimeUnit.SECONDS)) {
            reader.join(1_000)
            output.lines().forEach(log::add)
            check(process.exitValue() == 0 && "forks" in output) { text(R.string.linux_error_cant_run, process.exitValue()) }
            return
        }
        process.destroyForcibly()
        // The guest shell is proot's tracee and outlives a killed proot.
        proot.killAll()
        log.add("a guest command that starts another one didn't finish in $FORK_CHECK_SECONDS s (kernel ${System.getProperty("os.version")})")
        error(text(R.string.linux_error_kernel))
    }

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun guest(script: String) {
        log.add("$ $script")
        val code = proot.run(script) { line -> if (log.add(line)) report(stage, step) }
        check(code == 0) { text(R.string.linux_error_command, script.take(60), code) }
    }
}
