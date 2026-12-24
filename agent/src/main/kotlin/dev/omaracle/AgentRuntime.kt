package dev.omaracle

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.omalauncher.AssistActivity
import dev.omalauncher.InstantActivity
import dev.omalauncher.LinuxService
import dev.omalauncher.ScreenAgent
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.AgentStore
import dev.omalauncher.linux.AudioBridge
import dev.omalauncher.linux.Bootstrap
import dev.omalauncher.linux.GuestImages
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.linux.LinuxDns
import dev.omalauncher.linux.OpenBridge
import dev.omalauncher.linux.Pacman
import dev.omalauncher.linux.PhoneBridge
import dev.omalauncher.linux.PhoneCommands
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.ScreenCommands
import dev.omalauncher.linux.SessionBus
import dev.omalauncher.linux.SystemUpdates
import dev.omalauncher.net.GitHubRelease
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.storage.PhoneFolders
import dev.omalauncher.system.ScreenApps
import dev.omalauncher.ui.KeyboardBridge
import dev.omalauncher.ui.terminal.FontFilesCache
import dev.omalauncher.ui.terminal.TerminalWindows
import dev.omalauncher.upgrade.Provisioner
import dev.omalauncher.voice.Speaker
import dev.omalauncher.voice.VoiceHost
import dev.omalauncher.voice.VoiceSession
import dev.omalauncher.widgets.runtime.PhoneCalendar
import dev.omalauncher.widgets.runtime.PhoneLocation
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AgentRuntime(
    private val context: Context,
) : VoiceHost {
    private val scope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.e(TAG, "background job failed", e) })

    private val proot = Proot(context, emptyList())

    val keyboard = KeyboardBridge(null, GuestImages(context, File(proot.tmpDir, "clipboard"), proot::guestPath))

    val terminals = TerminalWindows(proot, scope, FontFilesCache { File(context.cacheDir, "terminal-fonts") })

    override val agents = AgentStore(proot, text = { id, arg -> context.getString(id, arg) }, onChanged = ::syncGuest)

    private val pacman = Pacman(context, proot, AGENT_PACKAGES)

    val updates = SystemUpdates(proot, pacman, agents)

    val release = GitHubRelease(context, tagPrefix = "omaracle-v")

    private val audio = AudioBridge(proot)
    private val sessionBus = SessionBus(proot)
    private val dns = LinuxDns(context, proot.rootfs)

    private val openBridge =
        OpenBridge(
            context,
            proot,
            onOpenFiles = null,
            onOpenVoice = ::openVoice,
            onOpenTerminal = null,
            onEdit = { _, reply -> scope.launch(Dispatchers.IO) { File(reply).writeText("micro\n") } },
        )

    val location = PhoneLocation(context)

    val calendar = PhoneCalendar(context)

    val phoneFolders = PhoneFolders(context)

    override val screenApps by lazy { ScreenApps(context) }

    private val screenCommands by lazy {
        ScreenCommands(ScreenAgent.declared(context), { ScreenAgent.control }, screenApps, save = { path, png ->
            proot.guestFile(path)?.takeIf { it.parentFile?.isDirectory == true }?.let { file ->
                runCatching { file.writeBytes(png) }.getOrNull()?.let { proot.guestFs.normalize(path) }
            }
        })
    }

    private val phoneCommands by lazy { PhoneCommands(context, proot, location, calendar, phoneFolders) { screenCommands } }

    private val phoneBridge by lazy { PhoneBridge(context, proot, phoneCommands.all, emptySet(), AGENT_COMMAND, scope) }

    override val speaker = Speaker(context)

    private val voiceSession = lazy { VoiceSession(context, proot, agents, speaker, AGENT_VOICE) }
    override val voice by voiceSession

    private val provisioner: Provisioner =
        Provisioner(
            proot.filesDir,
            LauncherData.GUEST_MANIFEST,
            listOf(openBridge::managed, { phoneBridge.managed() }, proot::managed, pacman::managed, agents::managed, { guides(proot) }),
        )

    override val bootstrap = Bootstrap(context, proot, agents, pacman, provisioner, showsWindows = false)

    private val prefs = LauncherData.prefs(context)

    var linuxStopped by mutableStateOf(prefs.getBoolean(LINUX_STOPPED, false))
        private set

    var linuxRunning by mutableStateOf(false)
        private set

    private var linuxJob: Job? = null

    private var started = false
    private var prepared = false
    private var servicesStarted = false

    init {
        applyColors()
        proot.stopped = linuxStopped
        agents.release = { agent -> voiceSession.isInitialized() && voice.release(agent.bin) }
    }

    private fun saveStopped(stopped: Boolean) {
        linuxStopped = stopped
        prefs.edit { putBoolean(LINUX_STOPPED, stopped) }
    }

    fun start() {
        if (started) return
        started = true
        if (!ScreenAgent.enabled(context)) screenApps.forget()
        scope.launch {
            withContext(Dispatchers.IO) { agents.load() }
            when {
                !bootstrap.wanted -> bootstrap.run()
                linuxStopped && bootstrap.installedWhileStopped() -> Unit
                else -> {
                    if (linuxStopped) {
                        saveStopped(false)
                        proot.stopped = false
                    }
                    runLinux { bootstrap.run() }
                }
            }
        }
    }

    fun installLinux(agents: List<Agent>) = runLinux { bootstrap.install(agents) }

    fun retryLinux() = runLinux { bootstrap.run() }

    fun cancelLinux() {
        val install = linuxJob
        if (!bootstrap.cancel()) return
        linuxJob =
            scope.launch {
                install?.cancel()
                withContext(Dispatchers.IO) { proot.killAll() }
                install?.join()
                bootstrap.remove()
                setService(false)
            }
    }

    private fun runLinux(work: suspend () -> Unit) {
        if (linuxJob?.isActive == true) return
        linuxJob = scope.launch { withService(work) }
    }

    private suspend fun withService(work: suspend () -> Unit) {
        setService(true)
        withContext(Dispatchers.IO) {
            if (!prepared) {
                proot.prepare()
                prepared = true
            }
        }
        work()
        if (bootstrap.isInstalled) onLinuxReady() else setService(false)
    }

    private suspend fun onLinuxReady() {
        if (linuxRunning) return
        withContext(Dispatchers.IO) {
            if (!servicesStarted) {
                servicesStarted = true
                proot.procShim.start()
                openBridge.start()
                phoneBridge.start()
                dns.start()
            }
            provisioner.sync()
            audio.start()
            sessionBus.start()
            agents.load()
            updates.load()
        }
        linuxRunning = true
        scope.launch {
            bootstrap.runBacklog()
            updates.check()
        }
    }

    fun retryUpdates() {
        if (linuxRunning) scope.launch { bootstrap.runBacklog() }
    }

    fun checkUpdates() {
        if (linuxRunning) scope.launch { updates.check(force = true) }
        release.check(force = true)
    }

    fun updateSystem() {
        if (linuxRunning) scope.launch { updates.updateAll() }
    }

    fun stopLinux() {
        if (linuxStopped || !bootstrap.isInstalled) return
        saveStopped(true)
        afterLinuxJob {
            endServices()
            withContext(Dispatchers.IO) { proot.stop() }
            setService(false)
        }
    }

    fun startLinux() {
        if (!linuxStopped) return
        saveStopped(false)
        afterLinuxJob {
            proot.stopped = false
            withService { bootstrap.run() }
        }
    }

    fun removeLinux() {
        if (!bootstrap.isInstalled || linuxJob?.isActive == true) return
        linuxJob =
            scope.launch {
                endServices()
                withContext(Dispatchers.IO) { proot.killAll() }
                bootstrap.remove()
                withContext(Dispatchers.IO) { agents.load() }
                updates.forget()
                setService(false)
                saveStopped(false)
                proot.stopped = false
            }
    }

    private fun afterLinuxJob(work: suspend () -> Unit) {
        val before = linuxJob
        linuxJob =
            scope.launch {
                before?.join()
                work()
            }
    }

    private fun endServices() {
        linuxRunning = false
        audio.stop()
        sessionBus.stop()
    }

    private fun setService(on: Boolean) {
        // Android 12+ refuses a foreground service started from the background; the work then goes on without it.
        runCatching { LinuxService.set(context, on) }.onFailure { Log.w(TAG, "cannot start the service", it) }
    }

    private fun syncGuest() {
        if (linuxRunning) provisioner.sync()
    }

    private var screens = 0

    fun screenStarted() {
        if (screens++ == 0) proot.procShim.setActive(true)
        release.check()
        if (linuxRunning) scope.launch { updates.check() }
    }

    fun screenStopped() {
        screens = (screens - 1).coerceAtLeast(0)
        if (screens == 0) proot.procShim.setActive(false)
    }

    override val openableLinuxApps get() = emptyList<LinuxApp>()

    override val openSettings: () -> Unit = { openSettings(SettingsPage.Main) }

    override val updateWaiting get() = release.newer != null || (linuxRunning && (updates.pending?.count ?: 0) > 0)

    fun openSettings(page: SettingsPage) = InstantActivity.startInstantly(context, SettingsActivity.intent(context, page))

    override val voiceInFront get() = MainActivity.front != null || AssistActivity.front != null

    override fun voiceAside() = AssistActivity.aside() || MainActivity.front?.backInstantly() != null

    override val voiceReady get() = linuxRunning

    override fun startForAssist(): Boolean {
        if (!bootstrap.wanted || linuxStopped) {
            openVoice()
            return false
        }
        start()
        return true
    }

    override fun openVoice() = InstantActivity.startInstantly(context, Intent(context, MainActivity::class.java))

    override fun backToVoice() = InstantActivity.startInstantly(context, MainActivity.back(context))

    override fun pickAgents() = openSettings(SettingsPage.Agents)

    override fun logIn(agent: Agent) = openTerminal(agent)

    fun openTerminal(agent: Agent? = null) {
        val window = terminals.add(agent?.command, agent?.name ?: context.getString(dev.omalauncher.R.string.activity_terminal), agent, null)
        InstantActivity.startInstantly(context, TerminalActivity.intent(context, window))
    }

    override fun launch(app: LinuxApp) = Unit

    private companion object {
        const val TAG = "omaracle"
        const val LINUX_STOPPED = "linux.stopped"
    }
}
