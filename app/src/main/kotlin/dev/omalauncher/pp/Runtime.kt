package dev.omalauncher.pp

import androidx.annotation.MainThread
import android.app.ActivityManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.net.toUri
import dev.omalauncher.pp.jobs.Jobs
import android.widget.Toast
import dev.omalauncher.pp.linux.AGENTS
import dev.omalauncher.pp.linux.Agent
import dev.omalauncher.pp.linux.AgentStore
import dev.omalauncher.pp.linux.AppRemoval
import dev.omalauncher.pp.linux.AudioBridge
import dev.omalauncher.pp.linux.Bootstrap
import dev.omalauncher.pp.linux.EDIT_COMMAND
import dev.omalauncher.pp.linux.FILES_COMMAND
import dev.omalauncher.pp.linux.OMATERMINAL_COMMAND
import dev.omalauncher.pp.linux.TERMINAL_COMMAND
import dev.omalauncher.pp.linux.VOICE_COMMAND
import dev.omalauncher.pp.linux.Gpu
import dev.omalauncher.pp.linux.LinuxApp
import dev.omalauncher.pp.linux.LinuxAppList
import dev.omalauncher.pp.linux.LinuxDns
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.linux.MissingApp
import dev.omalauncher.pp.linux.MissingApps
import dev.omalauncher.pp.linux.OpenBridge
import dev.omalauncher.pp.linux.PhoneBridge
import dev.omalauncher.pp.linux.ScreenCommands
import dev.omalauncher.pp.system.ScreenApps
import dev.omalauncher.pp.linux.ComputerLink
import dev.omalauncher.pp.linux.DeviceSync
import dev.omalauncher.pp.linux.Pacman
import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.linux.Snapshots
import dev.omalauncher.pp.linux.Ssh
import dev.omalauncher.pp.linux.SystemUpdates
import dev.omalauncher.pp.linux.LauncherFont
import dev.omalauncher.pp.linux.TerminalFont
import dev.omalauncher.pp.mcp.McpBridge
import dev.omalauncher.pp.linux.bundledIcons
import dev.omalauncher.pp.linux.defaultApps
import dev.omalauncher.pp.linux.rootFlags
import dev.omalauncher.pp.linux.matches
import dev.omalauncher.pp.linux.run
import dev.omalauncher.pp.linux.shellQuote
import dev.omalauncher.pp.theme.ForkStyle
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.theme.StyleStore
import dev.omalauncher.pp.theme.ThemeStore
import dev.omalauncher.pp.tiles.QuickTiles
import dev.omalauncher.pp.graphics.IconLook
import dev.omalauncher.pp.graphics.IconPackStore
import dev.omalauncher.pp.theme.WallpaperFile
import dev.omalauncher.pp.theme.wallpaperProblems
import dev.omalauncher.pp.ui.home.Gestures
import dev.omalauncher.pp.ui.KeyboardBridge
import dev.omalauncher.pp.voice.Speaker
import dev.omalauncher.pp.voice.VoiceSession
import dev.omalauncher.pp.ui.home.TerminalTiles
import dev.omalauncher.pp.ui.terminal.FontFilesCache
import dev.omalauncher.pp.ui.terminal.TerminalWindows
import dev.omalauncher.pp.terminal.TerminalLibrary
import dev.omalauncher.pp.ui.WindowManager
import dev.omalauncher.pp.ui.STORE_BAG_SVG
import dev.omalauncher.pp.graphics.bitmapMask
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.graphics.decodeImageIcon
import dev.omalauncher.pp.graphics.decodeSvgIcon
import dev.omalauncher.pp.ui.storeSvg
import dev.omalauncher.pp.upgrade.Provisioner
import dev.omalauncher.pp.wayland.AndroidClipboard
import dev.omalauncher.pp.wayland.GuestImages
import dev.omalauncher.pp.wayland.OutputInfo
import dev.omalauncher.pp.wayland.WaylandServer
import dev.omalauncher.pp.wayland.XdgToplevel
import dev.omalauncher.pp.widgets.render.ShaderGuard
import dev.omalauncher.pp.widgets.Shortcut
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.WidgetSpec
import dev.omalauncher.pp.widgets.app
import dev.omalauncher.pp.widgets.lang.Program
import dev.omalauncher.pp.widgets.runtime.Dictation
import dev.omalauncher.pp.widgets.runtime.StepCounter
import dev.omalauncher.pp.widgets.runtime.PhoneCalendar
import dev.omalauncher.pp.widgets.runtime.Location
import dev.omalauncher.pp.widgets.runtime.NotificationDots
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import dev.omalauncher.pp.apps.AndroidAppCatalog
import dev.omalauncher.pp.apps.AppUsage
import dev.omalauncher.pp.apps.androidAppKey
import dev.omalauncher.pp.apps.androidShortcutKey
import dev.omalauncher.pp.graphics.PixelIcons
import dev.omalauncher.pp.graphics.pixelTile
import dev.omalauncher.pp.linux.LinuxAppCatalog
import dev.omalauncher.pp.backup.Backup
import dev.omalauncher.pp.storage.LauncherData
import dev.omalauncher.pp.storage.PhoneFolders
import dev.omalauncher.pp.theme.LauncherStyle

class Runtime(
    private val context: Context,
) {
    val proot = Proot(context)
    val wm = WindowManager()
    val server = WaylandServer(proot.waylandSocket.path, wm).also { wm.server = it }
    private val guestImages = GuestImages(context, File(proot.tmpDir, "clipboard"), proot::guestPath)
    val keyboard = KeyboardBridge(wm, guestImages)
    val terminals = TerminalTiles(this)
    val style = StyleStore(context)
    val terminalFont = TerminalFont(proot, style)
    val launcherFont = LauncherFont(proot, style, context.resources).also { it.restore() }
    val gestures = Gestures(context, style)
    val linuxApps = LinuxAppCatalog(context, proot)
    /** The icon packs on the phone; style.toml's icons.pack picks one. */
    val iconPacks = IconPackStore(context)
    val androidApps = AndroidAppCatalog(context, iconPacks)
    val appWidgets = AppWidgetCatalog(context)
    val usage = AppUsage(context)

    /** Apps hidden and renamed, in apps.toml. */
    val appTweaks = AppTweakStore(context, androidApps)

    /** Focus mode and app timers: which apps show and open now; see [dev.omalauncher.pp.focus.Focus]. */
    val focus = dev.omalauncher.pp.focus.Focus(context, androidApps)
    val themes = ThemeStore(context, proot, style, isLinux = { linux }, onConfigChanged = ::syncGuest)
    private val audio = AudioBridge(proot)
    private val openBridge =
        OpenBridge(
            context,
            proot,
            onOpenFiles = ::openFiles,
            onOpenVoice = ::openVoice,
            onOpenTerminal = { scope.launch { openOmaterminal() } },
            onEdit = ::edit,
            onMcp = { mcp.serve(it) },
        )
    private val mcp = McpBridge(context, proot, this)
    val agents: AgentStore =
        AgentStore(proot, text = { id, arg -> context.getString(id, arg) }) {
            syncGuest()
            if (linux) scope.launch(Dispatchers.IO) { mcp.register(agents.installed) }
        }

    /** Linux apps' notifications, from the guest's session bus. */
    val notifications = LinuxNotifications(context, proot, linuxApps, ::focusApp)

    /** Coding agents' sessions in terminals, reported by their hooks: notifications, and widgets' android.agents. */
    val agentStatus = AgentStatus(context, this)
    val pacman = Pacman(context, proot)
    val widgets = WidgetEngine(context, proot, this).also { themes.onBackgroundRemoved = it.home::forgetImage }
    val missingApps = MissingApps(LinuxAppList(context.filesDir), pacman) { widgets.missing.values.flatten() }

    internal val shaderGuard by lazy { ShaderGuard.of(context) }

    val dictation = Dictation(context)

    val location = Location(context)

    val calendar = PhoneCalendar(context)

    val steps = StepCounter(context)

    val phoneFolders = PhoneFolders(context)

    val backup by lazy { Backup(context, proot, pacman) }

    /** `omalauncher` in the guest; `phone` is its old name. */
    val screenApps by lazy { ScreenApps(context) }

    private val screenCommands by lazy {
        ScreenCommands(ScreenAgent.declared(context), { ScreenAgent.control }, screenApps, save = { path, png ->
            proot.guestFile(path)?.takeIf { it.parentFile?.isDirectory == true }?.let { file ->
                runCatching { file.writeBytes(png) }.getOrNull()?.let { proot.guestFs.normalize(path) }
            }
        })
    }

    private val phoneBridge by lazy { PhoneBridge(context, proot, location, calendar, steps, { widgets.airpods }, { widgets.surroundings }, phoneFolders, { computerLink }, { deviceSync }, { screenCommands }, scope) }

    /** Computers linked through the Omarchy plugin, over SSH to the guest. */
    val computerLink: ComputerLink by lazy { ComputerLink(context, proot, widgets, themes, scope, { deviceSync.devices.isNotEmpty() }).also { it.onPauseChanged = { deviceSync.pauseChanged() } } }

    val deviceSync: DeviceSync by lazy { DeviceSync(context, proot, { computerLink.phoneId }, { computerLink.paused }, scope) }

    val speaker = Speaker(context)

    private val voiceSession = lazy { VoiceSession(context, proot, agents, speaker) }
    val voice by voiceSession

    init {
        agents.release = { agent -> voiceSession.isInitialized() && voice.release(agent.bin) }
    }

    /** Snapshots of the rootfs to roll back to; one is taken before each system update. */
    val snapshots: Snapshots =
        Snapshots(context, proot, style, pacman) {
            bootstrap.reloadJournal()
            updates.forget()
        }
    val updates: SystemUpdates = SystemUpdates(proot, pacman, agents, snapshots::beforeUpdate)

    val launcherUpdates = LauncherUpdates(context)

    val announcements = dev.omalauncher.pp.net.Announcements(context)
    val gitHubStars = dev.omalauncher.pp.net.GitHubStars(context)
    val hallOfFame = dev.omalauncher.pp.ui.settings.HallOfFamePosts(context)

    val gpu = Gpu(context, proot, pacman)

    /** The SSH server into Linux and its local servers on the LAN; settings › linux › ssh. */
    val ssh = Ssh(context, proot, pacman)
    private val dns = LinuxDns(context, proot.rootfs)

    private val launcherFiles = Provisioner(proot.filesDir, LauncherData.LAUNCHER_MANIFEST, listOf(widgets::managed, style::managed, { jobs.managed() }))

    private val provisioner: Provisioner =
        Provisioner(
            proot.filesDir,
            LauncherData.GUEST_MANIFEST,
            listOf(
                { defaultApps(proot.applications, omaterminal = TerminalLibrary.available) },
                { rootFlags(proot.home) },
                { bundledIcons(context, proot.home) },
                openBridge::managed,
                notifications::managed,
                { phoneBridge.managed() },
                { computerLink.managed() },
                { deviceSync.managed() },
                proot::managed,
                pacman::managed,
                agents::managed,
                agentStatus::managed,
                themes::managed,
                widgets::guestManaged,
                { mcp.managed(openBridge.guestFifo) },
            ),
        )
    val bootstrap = Bootstrap(context, proot, agents, pacman, provisioner)

    /** Scheduled agent jobs; they start the launcher, and with it Linux, when one is due. */
    val jobs = Jobs(context, proot, agents, bootstrap.state, startLauncher = ::start)
    private val scope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.e(TAG, "background job failed", e) })

    /** What the bar finds besides apps: the drawer lists it as `android.drawer`'s `search`. */
    val search = dev.omalauncher.pp.search.BarSearch(context, this, scope)
    val terminalWindows = TerminalWindows(proot, scope, FontFilesCache { File(context.cacheDir, "terminal-fonts") })

    /** [start] was called: the launcher is up in this process (a quick settings tile can bind before it is). */
    var started by mutableStateOf(false)
        private set
    private var prepared = false

    private val prefs = LauncherData.prefs(context)

    /** Installs from before Linux was optional count as done. */
    var launcherReady by mutableStateOf(prefs.getBoolean(SETUP_DONE, false) || bootstrap.wanted)
        private set

    var linux by mutableStateOf(false)
        private set

    val linuxRunning get() = linux

    private var linuxJob: Job? = null

    private suspend fun reportWallpaperProblems() {
        var known = emptyList<String>()
        snapshotFlow { Triple(style.style, themes.current, widgets.specs.toList()) to style.errors }
            .collectLatest { (inputs, errors) ->
                val (style, theme, specs) = inputs
                if (theme == null || specs.isEmpty()) return@collectLatest
                val files = specs.associate { it.file.name to WallpaperFile(it.kind, it.program != null) }
                val problems = withContext(Dispatchers.IO) { wallpaperProblems(style, theme.name, files) { theme.backgroundNamed(it) != null } }
                val solved = known - problems.toSet()
                known = problems
                if (solved.isNotEmpty()) this.style.solved(solved)
                (problems - errors.toSet()).forEach(this.style::report)
            }
    }
    init {
        // Saved, so removing Linux later doesn't bring the first-run screen back.
        if (launcherReady) prefs.edit { putBoolean(SETUP_DONE, true) }
        // Android's share sheet lists Linux only while it's installed; ShareInActivity's alias starts off
        scope.launch {
            bootstrap.state.collect { state ->
                when (state) {
                    LinuxState.Installed -> ShareInActivity.listedInShareSheet(context, true)
                    LinuxState.NotInstalled, LinuxState.Removing -> ShareInActivity.listedInShareSheet(context, false)
                    else -> Unit
                }
            }
        }
        themes.loadPalette()
        style.onExternalChange = { old, new ->
            val changed = new.changed(old)
            if (Style.THEME.key in changed || Style.BACKGROUND.key in changed) scope.launch { themes.followStyle() }
        }
        scope.launch {
            snapshotFlow { style.style[Style.TERMINAL_FONT] to style.style[Style.TERMINAL_TEXT] }.drop(1).collect { terminalFont.write() }
        }
        scope.launch {
            snapshotFlow { style.style[Style.FONT] }.drop(1).collect { launcherFont.apply() }
        }
        scope.launch { reportWallpaperProblems() }
        androidApps.iconsFirst = {
            usage.recent.take(20).filter { it.startsWith("a:") }.mapTo(HashSet()) { it.substringAfter(':') } + widgets.shortcuts.items.mapNotNull(::androidKeyOf)
        }
        // style.toml's [icons]: a new look, the icon pack updated or the theme's color an icon tint names draws every icon again.
        val density = context.resources.displayMetrics.density
        iconPacks.check(style.style[ForkStyle.ICON_PACK])
        androidApps.look = IconLook.of(style.style, density, iconPacks.stamp)
        scope.launch {
            snapshotFlow { style.style[ForkStyle.ICON_PACK] }.drop(1).collect { iconPacks.check(it) }
        }
        scope.launch {
            snapshotFlow { IconLook.of(style.style, density, iconPacks.stamp) }.drop(1).collect { androidApps.restyle(it) }
        }
        androidApps.start()
        appWidgets.start()
        // Ids bound for widgets that never made it on home (the app stopped while one was being added).
        appWidgets.forgetAllBut(widgets.androidWidgets.ids)
        keyboard.onShortcut = { code ->
            when (code) {
                KeyEvent.KEYCODE_ENTER -> true.also { terminal(null, "Terminal") }
                KeyEvent.KEYCODE_W -> wm.focused?.let { wm.close(it) } != null
                else -> false
            }
        }
        wm.created = { window -> if (followsTerminalFont(window.appId)) terminalFont.track(window) }
        wm.focusGained = { window -> wm.zoom(window, terminalFont.catchUp(window)) }
        wm.openAppWindow = { handle ->
            // Recents shows the activity's manifest label, not the task description's: hence the aliases in the manifest.
            val window = wm.windowByHandle(handle)
            val name = window?.let { displayName(it.appId, it.title) }
            openWindowTask(name, agentOf(window?.appId.orEmpty(), name), "omarchy://window/$handle")
        }
    }

    private fun openWindowTask(
        name: String?,
        agent: Agent?,
        uri: String,
    ) {
        val activity =
            when (name) {
                "Terminal" -> "TerminalWindow"
                OMATERMINAL_COMMAND -> "OmaterminalWindow"
                "btop" -> "BtopWindow"
                else -> agent?.windowAlias ?: "LinuxWindowActivity"
            }
        InstantActivity.startInstantly(
            context,
            Intent()
                .setClassName(context, "dev.omalauncher.pp.$activity")
                .setData(uri.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
        )
    }

    fun start() {
        if (started) return
        started = true
        if (ScreenAgent.declared(context) && !ScreenAgent.enabled(context)) screenApps.forget()
        scope.launch {
            withContext(Dispatchers.IO) {
                // A restore the app was killed during finishes before anything reads the rootfs.
                snapshots.recover()
                launcherFiles.sync()
                agents.load()
            }
            if (bootstrap.wanted) scope.launch { linuxApps.refresh() } else linuxApps.listed = true
            widgets.start()
            themes.load()
            style.start()
            appTweaks.start()
            jobs.start()
            if (launcherReady) scope.launch { themes.ensureReleaseRetrying() }
            // Shut down, it stays down: no foreground service, nothing started.
            if (bootstrap.wanted && !bootstrap.isOff) runLinux { bootstrap.run() } else bootstrap.run()
        }
    }

    fun finishWelcome() {
        prefs.edit { putBoolean(SETUP_DONE, true) }
        launcherReady = true
        scope.launch { themes.ensureReleaseRetrying() }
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

    /**
     * Shuts Linux down until [startLinux]: its windows, terminals, agents and PulseAudio end, once any pacman
     * job is done. Its files stay; widgets that need Linux turn back into placeholders.
     */
    fun shutDownLinux() {
        if (!linux || linuxJob?.isActive == true) return
        linuxJob =
            scope.launch {
                shuttingDown = true
                linux = false
                widgets.linuxChanged(false)
                audio.stop()
                notifications.stop()
                computerLink.linuxChanged(false)
                deviceSync.linuxChanged(false)
                ssh.linuxStopping()
                bootstrap.shutDown(proot::killAll)
                linuxApps.clear()
                setService(false)
                shuttingDown = false
            }
    }

    /** Waiting for pacman to finish, then ending Linux's processes; see [shutDownLinux]. */
    var shuttingDown by mutableStateOf(false)
        private set
    fun startLinux() {
        // Not while a snapshot is taken or restored: a restore swaps the system's folders under a Linux started from a
        // quick settings tile, and starts Linux again itself when it's done.
        if (bootstrap.state.value != LinuxState.Off || linuxJob?.isActive == true || snapshots.busy) return
        starting = true
        runLinux {
            bootstrap.turnOn()
            bootstrap.run()
            starting = false
        }
    }

    /** [startLinux] is preparing proot and the system; Linux is still [LinuxState.Off] meanwhile. */
    var starting by mutableStateOf(false)
        private set
    fun removeLinux() {
        val state = bootstrap.state.value
        if ((state != LinuxState.Installed && state != LinuxState.Off) || linuxJob?.isActive == true) return
        linuxJob =
            scope.launch {
                linux = false
                launcherFont.forget()
                widgets.linuxChanged(false)
                audio.stop()
                notifications.stop()
                computerLink.linuxChanged(false)
                deviceSync.linuxChanged(false)
                ssh.linuxStopping(removed = true)
                withContext(Dispatchers.IO) { proot.killAll() }
                bootstrap.remove()
                snapshots.deleteAll()
                withContext(Dispatchers.IO) {
                    updates.forget()
                    agents.load()
                }
                gpu.turnOff()
                linuxApps.clear()
                setService(false)
            }
    }

    /**
     * Rolls Linux back to snapshot [id] ([Snapshots.restore]): shuts it down first, as "shut down" does, and starts
     * it again afterwards if it was running. [withHome] rolls /root and /home back too.
     */
    fun restoreSnapshot(
        id: String,
        withHome: Boolean,
    ) {
        val state = bootstrap.state.value
        if ((state != LinuxState.Installed && state != LinuxState.Off) || linuxJob?.isActive == true || snapshots.busy) return
        snapshots.waitForRestore()
        val running = linux
        if (running) shutDownLinux()
        val shutDown = linuxJob
        scope.launch {
            shutDown?.join()
            // Unless something else (an install, a removal) held Linux meanwhile: then nothing is restored.
            if (bootstrap.state.value == LinuxState.Off) pacman.lock.withLock { snapshots.restore(id, withHome) } else snapshots.waitForRestore(false)
            if (running) startLinux()
        }
    }
    private fun setService(on: Boolean) {
        // Android 12+ refuses a foreground service started from the background; the work then goes on without it.
        runCatching { LinuxService.set(context, on) }.onFailure { Log.w(TAG, "cannot start the service", it) }
    }

    private fun syncGuest() {
        if (linux) provisioner.sync()
        agentStatus.syncHooks()
    }

    private var servicesStarted = false

    private suspend fun onLinuxReady() {
        if (linux) return
        if (!servicesStarted) {
            servicesStarted = true
            updateOutput()
            val clipboard = AndroidClipboard(context, guestImages, server::clipboardChanged)
            synchronized(server) { server.selection.system = clipboard }
            context.registerComponentCallbacks(
                object : ComponentCallbacks {
                    override fun onConfigurationChanged(newConfig: Configuration) = updateOutput()

                    @Deprecated("Deprecated in Java")
                    override fun onLowMemory() = Unit
                },
            )
            withContext(Dispatchers.IO) {
                server.start()
                proot.procShim.start()
                openBridge.start()
                phoneBridge.start()
                dns.start()
            }
        } else {
            terminalFont.write()
        }
        linux = true
        scope.launch { launcherFont.apply() }
        scope.launch { refreshApps() }
        themes.renderGuest()
        withContext(Dispatchers.IO) {
            provisioner.sync()
            audio.start()
            notifications.start()
            synchronized(server) { server.input.setKeymap(proot.keymap.path) }
            agents.load()
            mcp.register(agents.installed)
        }
        widgets.linuxChanged(true)
        agentStatus.start()
        computerLink.linuxChanged(true)
        deviceSync.linuxChanged(true)
        refreshApps()
        withContext(Dispatchers.IO) { updates.load() }
        scope.launch {
            bootstrap.runBacklog()
            updates.check()
        }
        scope.launch { gpu.recheck() }
        ssh.linuxStarted()
    }

    fun setGpu(on: Boolean) {
        if (!linux) return
        if (on) scope.launch { gpu.turnOn() } else gpu.turnOff()
    }

    fun checkUpdates() {
        if (linux) scope.launch { updates.check(force = true) }
        launcherUpdates.check(force = true)
    }

    fun updateSystem() {
        scope.launch {
            updates.updateAll()
            refreshApps()
        }
    }

    private fun updateOutput() {
        val metrics = context.resources.displayMetrics
        val mmPerPx = 25.4f / metrics.xdpi
        val scale = outputScale()
        server.updateOutput(
            OutputInfo(
                metrics.widthPixels,
                metrics.heightPixels,
                scale,
                (metrics.widthPixels * mmPerPx).toInt(),
                (metrics.heightPixels * mmPerPx).toInt(),
            ),
        )
        terminalFont.update(metrics.density, context.resources.configuration.fontScale, scale, metrics.widthPixels)
    }

    /** wl_output scales are integers. */
    private fun outputScale() =
        context.resources.displayMetrics.density
            .toInt()
            .coerceIn(1, 4)

    fun retryUpdates() {
        if (linux) scope.launch { bootstrap.runBacklog() }
    }

    private var screens = 0

    fun screenStarted() {
        if (screens++ == 0) proot.procShim.setActive(true)
        if (linux) scope.launch { updates.check() }
    }

    fun screenStopped() {
        screens = (screens - 1).coerceAtLeast(0)
        if (screens == 0) proot.procShim.setActive(false)
    }

    val appsListed get() = androidApps.listed && linuxApps.listed && widgets.allLoaded

    fun installMissing(apps: List<MissingApp>) {
        scope.launch {
            missingApps.install(apps)
            widgets.recheckDependencies()
            refreshApps()
        }
    }

    suspend fun refreshApps() {
        if (linux) linuxApps.refresh()
    }

    fun uninstall(
        app: LinuxApp,
        removal: AppRemoval,
    ) {
        val sameRemoval = linuxApps.removals.filterValues { it == removal }.keys + app.id
        scope.launch {
            val removed =
                when (removal) {
                    is AppRemoval.Package -> pacman.remove(removal.name)
                    is AppRemoval.Program -> withContext(Dispatchers.IO) { removal.file.delete() }
                    is AppRemoval.Entry -> withContext(Dispatchers.IO) { removal.file.delete() }
                }
            refreshApps()
            if (!removed) {
                Toast.makeText(context, context.getString(R.string.linux_app_uninstall_failed, app.name), Toast.LENGTH_LONG).show()
                return@launch
            }
            val listed = linuxApps.apps.mapTo(HashSet()) { it.id }
            for (id in sameRemoval - listed) widgets.shortcuts.removeLinux(id)
        }
    }

    fun shortcutIcon(
        shortcut: Shortcut,
        mono: Boolean,
    ): ImageBitmap? {
        if (shortcut.isStore) return storeIcon(mono)
        androidKeyOf(shortcut)?.let { return if (mono) androidApps.masks[it] else androidApps.icons[it] }
        shortcut.owl?.let { file -> return widgets.specs.app(file)?.let { owlIcon(it, mono) } }
        val id = shortcut.linux?.id ?: return null
        return linuxApps.icon(id, mono)
    }

    val storeLabel get() = context.getString(R.string.store_apps_title)

    private data class StoreLook(
        val accent: Int,
        val plate: Int,
        val mark: Int,
        val pixel: Boolean,
    )

    private var storeIcons by mutableStateOf<Pair<StoreLook, Pair<ImageBitmap, ImageBitmap>>?>(null)

    private var storeIconsAsked: StoreLook? = null

    @MainThread
    fun storeIcon(mono: Boolean): ImageBitmap? {
        val drawn = storeIcons
        val wanted = StoreLook(Palette.accent.toArgb(), Palette.surface.toArgb(), (Palette.named("bright_magenta") ?: Palette.accent).toArgb(), LauncherStyle.pixelIcons)
        if (drawn?.first != wanted && storeIconsAsked != wanted) {
            storeIconsAsked = wanted
            scope.launch {
                val icons = withContext(Dispatchers.Default) { drawStoreIcons(wanted) } ?: return@launch
                if (storeIconsAsked == wanted) storeIcons = wanted to icons
            }
        }
        val icons = drawn?.second ?: return null
        return if (mono) icons.second else icons.first
    }

    private fun drawStoreIcons(look: StoreLook): Pair<ImageBitmap, ImageBitmap>? {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        if (look.pixel) {
            val tile = pixelTile(PixelIcons.named(context, "app-store") ?: return null, size, look.plate, mapOf('m' to look.accent, 'k' to look.mark))
            return tile.asImageBitmap() to bitmapMask(tile).asImageBitmap()
        }
        val icon = decodeSvgIcon(storeSvg(look.plate), size, look.accent) ?: return null
        val bag = decodeSvgIcon(STORE_BAG_SVG, size, look.accent) ?: return null
        return icon.asImageBitmap() to bitmapMask(bag).asImageBitmap()
    }

    private val owlIcons = mutableStateMapOf<Pair<String, Int>, Pair<ImageBitmap, ImageBitmap>>()

    private val owlIconsAsked = ConcurrentHashMap.newKeySet<Pair<String, Int>>()

    fun owlIcon(
        spec: WidgetSpec,
        mono: Boolean,
    ): ImageBitmap? {
        val program = spec.program ?: return null
        val key = program.iconKey ?: return null
        val accent = Palette.accent.toArgb()
        val drawn =
            owlIcons[key to accent] ?: run {
                if (owlIconsAsked.add(key to accent)) {
                    scope.launch {
                        val icon = withContext(Dispatchers.Default) { drawOwlIcon(program, accent) } ?: return@launch
                        owlIcons[key to accent] = icon
                        owlIcons.keys.removeAll { it.first == key && it.second != accent }
                        owlIconsAsked.removeAll { it.first == key && it.second != accent }
                    }
                }
                owlIcons.entries.firstOrNull { it.key.first == key }?.value
            }
        return if (mono) drawn?.second else drawn?.first
    }

    suspend fun drawOwlIcons(specs: List<WidgetSpec>) {
        val accent = Palette.accent.toArgb()
        val programs = specs.mapNotNull { it.program }.filter { p -> p.iconKey.let { it != null && owlIconsAsked.add(it to accent) } }
        val drawn = withContext(Dispatchers.Default) { programs.map { p -> async { p.iconKey!! to drawOwlIcon(p, accent) } }.awaitAll() }
        for ((key, icon) in drawn) if (icon != null) owlIcons[key to accent] = icon
    }

    private fun drawOwlIcon(
        program: Program,
        accent: Int,
    ): Pair<ImageBitmap, ImageBitmap>? {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        val image = program.iconImage
        val bmp = if (image != null) decodeImageIcon(image, size) else decodeSvgIcon(program.icon!!, size, accent)
        return bmp?.let { it.asImageBitmap() to bitmapMask(it).asImageBitmap() }
    }

    fun shortcutLabel(shortcut: Shortcut): String {
        val own =
            storeLabel.takeIf { shortcut.isStore }
                ?: androidKeyOf(shortcut)?.let { androidApps.labels[it] }
                ?: shortcut.owl?.let { widgets.specs.app(it)?.name }
                ?: shortcut.label
        val key = shortcut.component?.let { "a:" + androidKeyOf(shortcut) } ?: AppTweaks.drawerKeyOfTile(shortcut.key)
        return key?.let { appTweaks.tweaks.label(it, own) } ?: own
    }

    fun hasDot(shortcut: Shortcut) =
        shortcut.component?.let { NotificationDots.has(it.packageName, shortcut.profile) }
            ?: shortcut.androidShortcut?.let { NotificationDots.has(it.packageName, shortcut.profile, it.id) }
            ?: false

    private fun androidKeyOf(shortcut: Shortcut) =
        shortcut.component?.let { androidApps.pinned(it, shortcut.profile)?.key ?: androidAppKey(it, shortcut.profile) }
            ?: shortcut.androidShortcut?.let { androidShortcutKey(it, shortcut.profile) }

    private val launchedNames = ConcurrentHashMap<String, String>()

    private val launchedAgents = ConcurrentHashMap<String, Agent>()

    private fun followsTerminalFont(appId: String) =
        when {
            appId == "foot" -> true
            launchedNames.containsKey(appId) -> !terminalFont.hasOwnSize(appId)
            appId.startsWith(TerminalTiles.APP_ID_PREFIX) -> !terminals.hasOwnFont(appId)
            else -> false
        }

    fun terminal(
        command: String?,
        name: String,
        agent: Agent? = null,
        builtIn: Boolean = builtInTerminal,
    ) {
        if (!linux) {
            openSettings(SettingsPage.Linux)
            return
        }
        if (builtIn) {
            val runs = agent ?: AGENTS.firstOrNull { it.name == name }
            val window = terminalWindows.add(command, name, runs, terminalFont.sizeOf(command))
            openWindowTask(name, runs, "omarchy://${TerminalWindows.HOST}/${window.id}")
            return
        }
        val slug = if (agent == null || agent.name == name) name else "${agent.bin} $name"
        val appId = "omarchy." + slug.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        launchedNames[appId] = name
        if (agent != null) launchedAgents[appId] = agent
        val args = command?.let { " -e bash -c " + shellQuote(it) }.orEmpty()
        launch("foot --app-id=$appId${terminalFont.optionFor(appId, command)}$args")
    }

    val builtInTerminal get() = style.style[Style.TERMINAL_BUILT_IN] && TerminalLibrary.available

    val linuxWindowShown = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun opensBuiltInTerminal(app: LinuxApp) =
        linux && if (app.exec == OMATERMINAL_COMMAND) TerminalLibrary.available else builtInTerminal && (app.terminal || app.exec == TERMINAL_COMMAND)

    private fun openOmaterminal() = terminal(null, OMATERMINAL_COMMAND, builtIn = TerminalLibrary.available)

    fun open(shortcut: Shortcut) {
        shortcut.linux?.let { pinned -> launch(linuxApps.apps.firstOrNull { it.id == pinned.id } ?: pinned) }
        shortcut.component?.let { c -> androidApps.pinned(c, shortcut.profile)?.let(androidApps::open) ?: androidApps.open(c, shortcut.profile) }
        shortcut.androidShortcut?.let { androidApps.open(it, shortcut.profile) }
        shortcut.owl?.let(::openOwlApp)
        if (shortcut.isStore) openAppStore()
    }

    fun launch(app: LinuxApp) {
        if (app.exec == FILES_COMMAND) return openFiles()
        if (app.exec == EDIT_COMMAND) return edit()
        if (app.exec == VOICE_COMMAND) return openVoice()
        if (app.exec == OMATERMINAL_COMMAND) return openOmaterminal()
        if (app.terminal) return terminal(app.exec, app.name)
        if (app.exec == TERMINAL_COMMAND && builtInTerminal) return terminal(null, app.name)
        // Single-instance apps exit on a second launch, showing nothing. Quickshell apps (App Finder) all share the
        // app_id org.quickshell; their window title is their name.
        wm.appWindows
            .firstOrNull { (it.appId.isNotEmpty() && app.matches(it.appId)) || it.title.equals(app.name, ignoreCase = true) }
            ?.let { if (bringToFront(it)) return }
        launchApp(app.exec)
    }

    /** A Linux notification was tapped: its app's window comes to the front, a terminal app's too, or the app opens. */
    private fun focusApp(app: LinuxApp) {
        wm.appWindows
            .firstOrNull { (it.appId.isNotEmpty() && app.matches(it.appId)) || displayName(it.appId, it.title) == app.name }
            ?.let { if (bringToFront(it)) return }
        launch(app)
    }

    fun bringToFront(window: XdgToplevel): Boolean {
        val handle = wm.handleOf(window) ?: return false
        val task =
            context.getSystemService(ActivityManager::class.java).appTasks.firstOrNull {
                runCatching { it.taskInfo?.baseIntent?.data?.lastPathSegment }.getOrNull() == handle
            } ?: return false
        return runCatching { task.moveToFront() }.isSuccess
    }

    fun displayName(
        appId: String,
        title: String,
    ): String {
        launchedNames[appId]?.let { return it }
        linuxApps.apps.firstOrNull { it.matches(appId) }?.let { return it.name }
        return title.ifEmpty { appId.ifEmpty { context.getString(R.string.home_linux_window) } }
    }

    /** A Linux window's Recents card label: [name] from [displayName], or the name apps.toml gives its app. */
    fun taskLabel(
        appId: String,
        name: String,
    ) = linuxApps.apps.firstOrNull { it.matches(appId) }?.let { appTweaks.tweaks.label("l:" + it.id, name) } ?: name
    fun agentOf(
        appId: String,
        name: String?,
    ): Agent? = launchedAgents[appId] ?: AGENTS.firstOrNull { it.name == name }

    fun iconNamed(name: String): ImageBitmap? = linuxApps.apps.firstOrNull { it.name == name }?.let { linuxApps.icon(it.id, mono = false) }

    fun openSettings(
        page: SettingsPage = SettingsPage.Settings,
        homePage: Int? = null,
    ) {
        InstantActivity.startInstantly(context, SettingsActivity.intent(context, page, homePage))
    }

    fun openAppStore() = openSettings(SettingsPage.AppStore, widgets.activePage)

    fun openOwlApp(name: String) {
        if (widgets.isApp(name)) InstantActivity.startInstantly(context, OwlAppActivity.intent(context, name))
    }

    fun openVoice() {
        InstantActivity.startInstantly(context, Intent(context, VoiceActivity::class.java))
    }

    fun backToVoice() {
        InstantActivity.startInstantly(context, VoiceActivity.back(context))
    }

    fun editByVoice(spec: WidgetSpec) {
        InstantActivity.startInstantly(context, VoiceActivity.edit(context, spec.file.name))
    }

    fun openFiles(path: String? = null) {
        InstantActivity.startInstantly(context, Intent(context, FilesActivity::class.java).putExtra(FilesActivity.EXTRA_PATH, path))
    }

    fun edit(
        path: String? = null,
        done: String? = null,
    ) {
        InstantActivity.startInstantly(context, EditorActivity.intent(context, path, done))
    }

    fun launch(
        command: String,
        onExit: () -> Unit = {},
    ) = start(command, keepChildren = false, onExit)

    /** Some apps' commands only start the app and exit. */
    fun launchApp(command: String) = start(command, keepChildren = true) {}

    private fun start(
        command: String,
        keepChildren: Boolean,
        onExit: () -> Unit,
    ) {
        if (!linux) {
            openSettings(SettingsPage.Linux)
            onExit()
            return
        }
        val name = LogText.command(command)
        Log.i(TAG, "launch: $name")
        thread(name = "guest-launch", isDaemon = true) {
            var lines = 0
            val code =
                runCatching {
                    proot.run("exec $command", keepChildren) {
                        lines++
                        if (BuildConfig.DEBUG) Log.i(TAG, "[${command.take(24)}] $it")
                    }
                }.getOrElse { -1 }
            Log.i(TAG, "exited $code: $name, $lines lines of output")
            onExit()
        }
    }

    // Last, after every property it reads: the quick settings tiles follow Linux's state from here on.
    init {
        QuickTiles.watch(context, this)
    }

    companion object {
        private const val TAG = "runtime"
        private const val SETUP_DONE = "setup_done"
    }
}
