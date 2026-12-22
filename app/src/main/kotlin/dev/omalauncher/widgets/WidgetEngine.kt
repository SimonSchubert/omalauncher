package dev.omalauncher.widgets

import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import dev.omalauncher.widgets.lang.sha256Hex
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.FileObserver
import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.BuildConfig
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.Runtime
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.pacmanInstall
import dev.omalauncher.linux.runJob
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.theme.WallpaperPlace
import dev.omalauncher.theme.wallpaperState
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.lang.CompileError
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Source
import dev.omalauncher.widgets.lang.textsLanguage
import dev.omalauncher.widgets.market.Shared
import dev.omalauncher.widgets.runtime.WidgetInstance
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import dev.omalauncher.widgets.render.Previews

class WidgetSpec(
    val file: File,
    val name: String,
    val page: Int,
    val order: Int,
    val program: Program?,
    val error: String? = null,
    val size: Pair<Int, Int>? = null,
    val minSize: Pair<Int, Int> = 1 to 1,
    val stamp: Long = 0,
    val kind: OwlKind = OwlKind.Widget,
) {
    val isFace get() = kind == OwlKind.Face

    fun onPage(page: Int) = WidgetSpec(file, name, page, order, program, error, size, minSize, stamp, kind)
}

fun List<WidgetSpec>.app(file: String) = firstOrNull { it.file.name == file && it.kind == OwlKind.App }

class WidgetEngine(
    private val context: Context,
    private val proot: Proot,
    private val runtime: Runtime,
) {
    val dir = LauncherData.widgetsDir(context)
    private val errorDir get() = File(dir, ".errors")

    private val limits by lazy { BuildLimits.of(context) }

    /** What `owl-check` reads: per file, the SHA-256 the launcher last compiled, the result and the preview. */
    private val checkDir get() = File(dir, ".check")

    /** Where `owl-send` drops requests (<id>.req) and reads the answers (<id>.done); see [receive]. */
    private val inboxDir get() = File(dir, ".inbox")

    private val previewDir get() = File(dir, ".preview")

    private val hashes = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val stateDir = File(context.filesDir, "widget-state")
    private val pickedDir = File(context.filesDir, "widget-picked")
    val specs = mutableStateListOf<WidgetSpec>()
    /**
     * Observed: Linux coming up after the first load recomposes a tile that needs it before the reload starts its
     * instance, and when that reload changes no spec nothing else would draw the tile again.
     */
    private val instances = mutableStateMapOf<String, WidgetInstance>()
    val layout = WidgetLayout(context)
    val shortcuts = Shortcuts(context, layout)
    val androidWidgets = AndroidWidgets(context)

    val home =
        HomeStore(context, this, runtime).also { home ->
            layout.onSave = home::changed
            shortcuts.onSave = home::changed
        }
    private val scope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.e("widgets", "a widget's job failed", e) })
    private val services = WidgetServices(context, proot, runtime, scope)
    private val stateFiles = WidgetStateFiles(stateDir, pickedDir, scope)

    var launcherAction by services::launcherAction

    internal var appHandlers by services::appHandlers

    var view by services::view

    val airpods get() = services.airpods
    val surroundings get() = services.surroundings

    val volume get() = services.volume

    val calls get() = services.calls

    val sms get() = services.sms

    /** android.media and android.modes' Do Not Disturb switch need notification access. */
    val media get() = services.media

    val market = Market(this, OwlKind.Widget)
    val faceMarket = Market(this, OwlKind.Face)
    val appMarket = Market(this, OwlKind.App)
    val panelMarket = Market(this, OwlKind.Panel)
    val wallpaperMarket = Market(this, OwlKind.Wallpaper)

    val markets get() = listOf(market, faceMarket, appMarket, panelMarket, wallpaperMarket)

    fun market(kind: OwlKind) = markets.firstOrNull { it.kind == kind } ?: market

    var updating by mutableStateOf(false)
        private set

    var updateError by mutableStateOf<String?>(null)
        private set

    fun checkUpdates() {
        scope.launch { for (m in markets) m.refresh() }
    }

    fun updateAll() {
        if (updating) return
        updating = true
        updateError = null
        scope.launch {
            try {
                for (m in markets) {
                    for (e in m.updates.filterNot(m::edited)) {
                        m.install(e, page = 0)?.let { updateError = "${e.name}: $it" }
                    }
                }
            } finally {
                updating = false
            }
        }
    }

    private val autoInstall = HashSet<String>()

    val missing = mutableStateMapOf<String, List<String>>()

    val installs = mutableStateMapOf<String, Install>()

    sealed interface Install {
        data object Running : Install

        data class Failed(
            val log: String,
        ) : Install
    }

    /** Android replacing the home activity can deliver the old one's onStop after the new one's onStart: a count, not a flag. */
    private var started by mutableIntStateOf(0)

    val visible get() = started > 0

    fun homeStarted() {
        started++
        if (loaded) scope.launch { loadMissedEdits() }
    }

    private suspend fun loadMissedEdits() {
        val known = specs.associate { it.file.name to it.stamp }
        val onDisk = withContext(Dispatchers.IO) { widgetFiles().associate { it.name to it.lastModified() } }
        if (onDisk == known) return
        observer?.stopWatching()
        observer?.startWatching()
        changes.trySend(true)
    }

    fun homeStopped() {
        started = (started - 1).coerceAtLeast(0)
    }

    var linux by mutableStateOf(false)
        private set

    fun linuxChanged(on: Boolean) {
        if (linux == on) return
        linux = on
        if (!on) {
            missing.clear()
            installs.clear()
        }
        changes.trySend(false)
    }

    fun waitsForLinux(spec: WidgetSpec) = !linux && spec.program?.needsLinux == true

    var openScreen by mutableStateOf<String?>(null)

    /** Where [name]'s `persist` values are kept: `{"v":1,"savedAt":…,"values":{…}}` (PersistedValues). */
    fun persistedFile(name: String) = stateFiles.saved(name)

    @MainThread
    fun reloadPersisted(name: String) {
        instances[name]?.reloadPersisted()
    }

    fun isApp(name: String) = instances[name]?.program?.kind == OwlKind.App

    fun appInstance(name: String): Pair<WidgetSpec, WidgetInstance>? {
        val spec = specs.app(name) ?: return null
        return instances[name]?.takeIf { it.program.kind == OwlKind.App }?.let { spec to it }
    }

    private val shownApps = mutableStateMapOf<String, Int>()

    fun appStarted(name: String) {
        shownApps[name] = (shownApps[name] ?: 0) + 1
    }

    fun appStopped(name: String) {
        val n = (shownApps[name] ?: 0) - 1
        if (n > 0) shownApps[name] = n else shownApps.remove(name)
    }

    val appCloses = MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun apps(): List<WidgetSpec> = specs.filter { it.kind == OwlKind.App && it.program != null && !waitsForLinux(it) }

    fun panels(): List<WidgetSpec> = specs.filter { it.kind == OwlKind.Panel && it.file.name != STOCK_DRAWER }

    fun drawerPanel(): String? = listOf(LauncherStyle.style[Style.SWIPE_UP], DRAWER, STOCK_DRAWER).firstOrNull { panelInstance(it) != null }

    fun panelInstance(name: String): Pair<WidgetSpec, WidgetInstance>? {
        val spec = specs.firstOrNull { it.file.name == name && it.kind == OwlKind.Panel } ?: return null
        if (waitsForLinux(spec)) return null
        return instances[name]?.takeIf { it.program.kind == OwlKind.Panel }?.let { spec to it }
    }

    var shownPanels by mutableStateOf(emptySet<String>())

    val panelCloses = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private fun gesturePanels() = setOfNotNull(drawerPanel(), LauncherStyle.style[Style.SWIPE_DOWN])

    fun keybarInstance(): WidgetInstance? =
        listOf(KEYBAR, STOCK_KEYBAR).firstNotNullOfOrNull { name -> specs.firstOrNull { it.file.name == name && it.kind == OwlKind.Keybar }?.let(::instance) }

    private var keybarShown by mutableIntStateOf(0)

    fun keybarShown(shown: Boolean) {
        keybarShown += if (shown) 1 else -1
    }

    fun stripSpec(): WidgetSpec? = listOf(STRIP, STOCK_STRIP).firstNotNullOfOrNull { name -> specs.firstOrNull { it.file.name == name && it.kind == OwlKind.Strip && it.program != null } }

    fun stripInstance(): WidgetInstance? = stripSpec()?.let(::instance)

    var stripVertical by mutableStateOf(false)

    private val stripPrefs = LauncherData.prefs(context)

    var stripHeightPx by mutableIntStateOf(stripPrefs.getInt(STRIP_HEIGHT, -1))
        private set
    var stripWidthPx by mutableIntStateOf(stripPrefs.getInt(STRIP_WIDTH, -1))
        private set

    fun stripMeasured(
        vertical: Boolean,
        px: Int,
    ) {
        if (px == if (vertical) stripWidthPx else stripHeightPx) return
        if (vertical) stripWidthPx = px else stripHeightPx = px
        stripPrefs.edit { putInt(if (vertical) STRIP_WIDTH else STRIP_HEIGHT, px) }
    }

    fun onHome(spec: WidgetSpec) = spec.kind == OwlKind.Widget || spec.kind == OwlKind.Face

    fun screenInstance(): Pair<WidgetSpec, WidgetInstance>? {
        val name = openScreen ?: return null
        val spec = specs.firstOrNull { it.file.name == name } ?: return null
        return instance(spec)?.takeIf { it.program.screen != null }?.let { spec to it }
    }

    var activePage by mutableIntStateOf(1)

    fun setPage(
        fileName: String,
        page: Int,
    ) = layout.setPage(fileName, page)

    fun show(screen: Screen) {
        val seeding = screen == Screen.UNFOLDED && loaded && !layout.has(screen)
        if (seeding) seedUnfoldedScreen()
        if (layout.screen == screen) {
            if (seeding) repage()
            return
        }
        layout.show(screen)
        repage()
    }

    private fun seedUnfoldedScreen() {
        val main = itemsByPageOn(Screen.MAIN).values.flatten()
        val minWidth = main.associate { it.key to it.minSize.first }
        val seed =
            seedUnfolded(
                main.map { Triple(it.key, it.page, layout.cell(it.key, Screen.MAIN)) },
                layout.columnsOf(Screen.MAIN),
                layout.columnsOf(Screen.UNFOLDED),
            ) { minWidth[it] ?: 1 }
        layout.seed(Screen.UNFOLDED, seed)
    }

    private fun repage() {
        for (i in specs.indices) {
            val spec = specs[i]
            val page = layout.pageOn(spec.file.name, spec.program?.page ?: if (spec.isFace) FACE_PAGE else 1)
            if (spec.page != page) specs[i] = spec.onPage(page)
        }
    }

    fun placedOnPhone(item: HomeItem) = item !is WidgetItem || layout.page(item.key) != null

    fun moveToFreePage(item: HomeItem): Int {
        val page =
            if (item.isFace && item.page <= FACE_PAGE) {
                newFacePage()
            } else {
                pages.firstOrNull { it > item.page && layout.claim(item, itemsOn(it)) } ?: ((pages.maxOrNull() ?: 1) + 1)
            }
        moveToPage(item, page)
        return page
    }

    fun newFacePage() = minOf(pages.minOrNull() ?: 1, FACE_PAGE + 1) - 1

    fun arrangePages(order: List<Int>) {
        if (!loaded || order.sorted() != pages) return
        val first = order.indexOfFirst { p -> itemsOn(p).any { !it.isFace } }.let { if (it < 0) order.size else it }
        val moves = order.mapIndexed { i, p -> itemsOn(p) to i - first + 1 }
        for ((items, to) in moves) for (item in items) if (item.page != to) moveToPage(item, to)
    }

    fun removePage(page: Int) {
        if (!loaded) return
        for (item in itemsOn(page)) {
            when (item) {
                is WidgetItem -> removeWidget(item.spec)
                is Shortcut, is Folder -> shortcuts.remove(item.key)
                is AndroidWidgetItem -> {
                    androidWidgets.remove(item.appWidgetId)
                    home.removeAndroidWidgetTile(item.appWidgetId)
                }
            }
            layout.remove(item.key)
        }
        arrangePages(pages)
        home.changed()
    }

    fun moveToPage(
        item: HomeItem,
        page: Int,
        screen: Screen = layout.screen,
    ) {
        when (item) {
            is WidgetItem -> if (screen == layout.screen) placeOnPage(item.key, page) else layout.setPage(item.key, page, screen)
            is Shortcut, is Folder -> shortcuts.move(item.key, page, screen)
            is AndroidWidgetItem -> layout.setPage(item.key, page, screen)
        }
    }

    fun placeOnPage(
        fileName: String,
        page: Int,
    ) {
        setPage(fileName, page)
        val i = specs.indexOfFirst { it.file.name == fileName }
        if (i >= 0) specs[i] = specs[i].onPage(page)
    }

    private fun agentWidgetFile(agent: Agent) = "$AGENT_PREFIX${agent.bin}.owl"

    fun isAgentWidget(spec: WidgetSpec) = spec.file.name.startsWith(AGENT_PREFIX)

    private val bundledFiles by lazy {
        listOf("widgets", "widgets/examples").flatMap { context.assets.list(it).orEmpty().filter { n -> n.endsWith(".owl") } }.toSet()
    }

    fun isOwnWidget(spec: WidgetSpec): Boolean {
        val name = spec.file.name
        return name !in bundledFiles && !isAgentWidget(spec) && !name.startsWith(TERMINAL_PREFIX) && !name.startsWith(Shared.FILE_PREFIX) &&
            markets.none { m -> m.installed.values.any { i -> i.files.any { it.file == name } } }
    }

    @WorkerThread
    fun write(
        name: String,
        bytes: ByteArray,
    ) {
        writeWidget(dir, name, bytes)
        changes.trySend(true)
    }

    fun hasAgentWidget(agent: Agent) = specs.any { it.file.name == agentWidgetFile(agent) }

    suspend fun addAgentWidget(
        agent: Agent,
        page: Int,
    ) = withContext(Dispatchers.IO) {
        val name = agentWidgetFile(agent)
        setPage(name, page)
        write(name, agentWidget(agent).toByteArray())
    }

    suspend fun addTerminalWidget(page: Int) =
        withContext(Dispatchers.IO) {
            val name = TERMINAL_PREFIX + System.currentTimeMillis().toString(36) + ".owl"
            setPage(name, page)
            write(name, context.assets.open("widgets/$TERMINAL_ASSET").use { it.readBytes() })
        }

    fun sharedWidgetIsSame(shared: Shared): Boolean? = File(dir, shared.fileName).takeIf { it.exists() }?.let { it.readText() == shared.text }

    suspend fun addSharedWidget(
        shared: Shared,
        page: Int,
    ) = withContext(Dispatchers.IO) {
        val name = shared.fileName
        if (!File(dir, name).exists()) setPage(name, if (OwlKind.of(shared.text) == OwlKind.Face) newFacePage() else page)
        installDependenciesWhenLoaded(name)
        write(name, shared.text.toByteArray())
    }

    suspend fun saveForReview(shared: Shared): String =
        withContext(Dispatchers.IO) {
            File(dir, ".review").apply { mkdirs() }.resolve(shared.fileName).writeText(shared.forReview)
            ".review/${shared.fileName}"
        }

    fun installDependenciesWhenLoaded(fileName: String) {
        autoInstall += fileName
    }

    fun removeWidget(spec: WidgetSpec) {
        val trash = File(dir, ".removed").apply { mkdirs() }
        spec.file.renameTo(File(trash, spec.file.name))
        instances.remove(spec.file.name)?.let(stateFiles::stop)
        if (spec.kind == OwlKind.App) dropAppTasks(setOf(spec.file.name))
        if (openScreen == spec.file.name) openScreen = null
        shortcuts.removeOwl(spec)
        specs.remove(spec)
        forget(spec.file.name)
    }

    /** Android keeps the Recents card of an app in the background until it's opened again. */
    private fun dropAppTasks(names: Set<String>) {
        val hidden = names.filter { (shownApps[it] ?: 0) == 0 }
        if (hidden.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                for (task in context.getSystemService(android.app.ActivityManager::class.java).appTasks) {
                    val data = runCatching { task.taskInfo?.baseIntent?.data }.getOrNull() ?: continue
                    // The task may have gone since it was listed.
                    if (data.scheme == "owl" && data.schemeSpecificPart in hidden) runCatching { task.finishAndRemoveTask() }
                }
            }
        }
    }

    private fun forget(fileName: String) {
        layout.remove(fileName)
        stateFiles.forget(fileName)
        hashes.remove(fileName)
        File(checkDir, "$fileName.txt").delete()
        writeError(File(dir, fileName), null)
        File(previewDir, "$fileName.png").delete()
        File(previewDir, "$fileName.screen.png").delete()
    }

    fun itemsOn(page: Int): List<HomeItem> = itemsByPage[page].orEmpty()

    private fun nativeWidgetItems(screen: Screen): List<AndroidWidgetItem> {
        val records = androidWidgets.records.filter { it.onHome }.associateBy { it.appWidgetId }
        val saved = home.androidWidgetTiles(screen).associateBy { it.appWidgetId }
        return saved.map { (id, tile) ->
            val record = records[id]
            val size = androidWidgets.providerSize(id, screen, layout.geometry?.takeIf { it.screen == screen })
            AndroidWidgetItem(
                appWidgetId = id,
                page = layout.pageOn("android-widget:$id", 1, screen),
                provider = tile.provider?.let(android.content.ComponentName::unflattenFromString) ?: record?.provider,
                minSize = size.minimum.takeIf { size.geometryReady } ?: (1 to 1),
                maxSize = size.maximum,
                size = size.target,
                resizeMode = size.resizeMode,
                providerSizeReady = size.geometryReady,
                providerSizeFits = size.fits,
            )
        }
    }

    fun itemsByPageOn(screen: Screen): Map<Int, List<HomeItem>> {
        if (screen == layout.screen) return itemsByPage
        layout.pageStamp
        val widgets = specs.filter(::onHome).map { spec -> WidgetItem(spec.onPage(layout.pageOn(spec.file.name, spec.program?.page ?: if (spec.isFace) FACE_PAGE else 1, screen))) }
        val nativeWidgets = nativeWidgetItems(screen)
        return (widgets + shortcuts.onGrid(screen) + nativeWidgets).groupBy { it.page }
    }

    private val itemsByPage by derivedStateOf {
        layout.pageStamp
        (specs.filter(::onHome).map(::WidgetItem) + shortcuts.onGrid() + nativeWidgetItems(layout.screen)).groupBy { it.page }
    }

    private val pageList by derivedStateOf {
        layout.pageStamp
        (specs.filter(::onHome).map { it.page } + shortcuts.onGrid().map { it.page } + nativeWidgetItems(layout.screen).map { it.page }).distinct().sorted().ifEmpty { listOf(1) }
    }

    val pages: List<Int> get() = pageList

    fun instance(spec: WidgetSpec): WidgetInstance? = instances[spec.file.name]?.takeIf { it.program === spec.program }

    fun wallpapers(): List<WidgetSpec> = specs.filter { it.kind == OwlKind.Wallpaper && it.program != null }

    class Wallpaper(
        val file: String,
        val stamp: Long,
        val instance: WidgetInstance,
    )

    fun wallpaperEdits(): Flow<Any> = snapshotFlow { specs.filter { it.kind == OwlKind.Wallpaper }.map { it.file.name to it.stamp } }

    @MainThread
    suspend fun wallpaperStill(spec: WidgetSpec): File? = drawingStill.withLock { drawStill(spec) }

    private val drawingStill = Mutex()

    private suspend fun drawStill(spec: WidgetSpec): File? {
        val inst = instance(spec) ?: return null
        val name = spec.file.name
        val dm = context.resources.displayMetrics
        val stills = File(context.cacheDir, "wallpapers")
        val colors = Palette.current.named.hashCode()
        val out = File(stills, "$name.${listOf(spec.stamp, colors, dm.widthPixels, dm.heightPixels).joinToString("-")}.png")
        if (withContext(Dispatchers.IO) { out.isFile }) return out
        previewing += name
        val ok =
            try {
                previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, listOf(Previews.Shot(out, STILL_AFTER_MS, shrink = 3)), loadedOf(inst))
            } finally {
                previewing.remove(name)
            }
        withContext(Dispatchers.IO) { stills.listFiles { f -> f.name.startsWith("$name.") && f != out }?.forEach { it.delete() } }
        return out.takeIf { ok }
    }

    @MainThread
    suspend fun newWallpaper(
        name: String,
        current: Wallpaper?,
        shown: () -> Boolean,
    ): Wallpaper? {
        val file = File(dir, name)
        val stamp = withContext(Dispatchers.IO) { file.lastModified() }
        if (current != null && current.file == file.name && current.stamp == stamp) return null
        val program =
            withContext(Dispatchers.IO) { runCatching { Compiler.compile(file.readText()) } }
                .onFailure { Log.w("widgets", "can't show the wallpaper ${file.name}", it) }
                .getOrNull()
        if (program?.kind != OwlKind.Wallpaper) return null
        val inst = WidgetInstance(program, services, { writeError(file, it, append = true) }, linux = { linux })
        inst.start(scope, shown)
        return Wallpaper(file.name, stamp, inst)
    }

    fun tap(spec: WidgetSpec) {
        val inst = instance(spec) ?: return
        spec.program?.onTap?.run(inst.root, emptyList())
    }

    private val changes = Channel<Boolean>(Channel.CONFLATED)

    private var language = textsLanguage()

    @Suppress("unused") // Held so it isn't collected, which would stop the events.
    private var observer: FileObserver? = null

    @Suppress("unused") // The same, for preview requests.
    private var checkObserver: FileObserver? = null

    @Suppress("unused") // The same, for owl-send.
    private var inboxObserver: FileObserver? = null

    fun start() {
        scope.launch {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                checkDir.mkdirs()
                // Requests from before this start have been given up on: owl-send waits a few seconds at most.
                // The guest can write here: a link in the inbox's place must not take what it points to with it.
                runCatching { LauncherData.deleteTree(inboxDir) }
                inboxDir.mkdirs()
                markets.forEach { it.load() }
            }
            // owl-check asks for a new preview by writing the file's hash to <file>.want, and takes the preview that's there once that's gone.
            checkObserver =
                object : FileObserver(checkDir, CLOSE_WRITE or MOVED_TO) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path != null && path.endsWith(".themes") && BuildConfig.DEBUG) {
                            val file = File(checkDir, path)
                            val screens = runCatching { file.readLines() }.getOrDefault(emptyList()).map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                            file.delete()
                            scope.launch { previewThemes(path.removeSuffix(".themes"), screens) }
                            return
                        }
                        if (path == null || !path.endsWith(".want")) return
                        val want = File(checkDir, path)
                        val hash = runCatching { want.readText().trim() }.getOrNull()
                        val name = path.removeSuffix(".want")
                        scope.launch {
                            home.settle()
                            if (hash != null && hashes[name] == hash) renewPreview(name, hash)
                            withContext(Dispatchers.IO) { want.delete() }
                        }
                    }
                }.also { it.startWatching() }
            launch { for (name in previewQueue) preview(name) }
            inboxObserver =
                object : FileObserver(inboxDir, CLOSE_WRITE or MOVED_TO) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path != null && path.endsWith(".req")) scope.launch { receive(path.removeSuffix(".req")) }
                    }
                }.also { it.startWatching() }
            observer =
                object : FileObserver(dir, CLOSE_WRITE or MOVED_TO or MOVED_FROM or DELETE or CREATE) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path != null && path.endsWith(".owl")) changes.trySend(true)
                    }
                }.also { it.startWatching() }
            launch {
                snapshotFlow { loaded }.first { it }
                snapshotFlow { runtime.style.style[Style.COLUMNS] }.collect { layout.regrid(it, itemsByPageOn(Screen.MAIN).values.toList()) }
            }
            launch {
                snapshotFlow { loaded }.first { it }
                snapshotFlow { runtime.style.style[Style.UNFOLDED_COLUMNS] }.collect { layout.regrid(it, itemsByPageOn(Screen.UNFOLDED).values.toList(), Screen.UNFOLDED) }
            }
            launch { AppLanguage.language.drop(1).collect { changes.trySend(false) } }
            context.registerComponentCallbacks(
                object : ComponentCallbacks {
                    override fun onConfigurationChanged(newConfig: Configuration) {
                        if (textsLanguage() != language) changes.trySend(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onLowMemory() = Unit
                },
            )
            changes.trySend(false)
            for (written in changes) {
                // Editors write in several steps (truncate, write, rename); let them finish.
                if (written) delay(200)
                changes.tryReceive()
                val files = withContext(Dispatchers.IO) { widgetFiles() }
                if (!loaded) reload(withContext(Dispatchers.IO) { files.filter { !isApp(it) } }, complete = false)
                reload(files)
            }
        }
    }

    private fun widgetFiles() = dir.listFiles { f -> (!f.name.startsWith(".") || f.name == STOCK_DRAWER || f.name == STOCK_KEYBAR || f.name == STOCK_STRIP) && f.extension == "owl" }.orEmpty().sortedBy { it.name }

    @WorkerThread
    private fun isApp(file: File) = runCatching { OwlKind.of(file.readText()) == OwlKind.App }.getOrDefault(false)

    private val unsized = HashSet<String>()

    private suspend fun reload(
        files: List<File>,
        complete: Boolean = true,
    ) {
        val relanguaged = textsLanguage() != language
        language = textsLanguage()
        val old = specs.associateBy { it.file.name }
        val running = instances.mapValues { it.value.program }
        val linuxNow = linux
        val compiled =
            withContext(Dispatchers.IO) {
                stateFiles.settled()
                files
                    .map { f ->
                        async {
                            val spec = old[f.name]?.takeIf { !relanguaged && it.stamp == f.lastModified() } ?: compile(f, old[f.name])
                            val starts = spec.program?.takeIf { running[f.name] !== it && (linuxNow || !it.needsLinux) }
                            spec to starts?.let { stateFiles.kept(it, services, f.name) }
                        }
                    }.awaitAll()
            }
        val parsed = compiled.map { it.first }
        val kept = compiled.mapNotNull { (spec, k) -> k?.let { spec.file.name to it } }.toMap()
        unsized.retainAll(parsed.mapTo(HashSet()) { it.file.name })
        for (spec in parsed) {
            val name = spec.file.name
            if (spec.program == null) {
                if (old[name] == null && Screen.entries.none { layout.cell(name, it) != null }) unsized += name
            } else if (unsized.remove(name) && spec.size != null) {
                for (screen in Screen.entries) layout.clearCell(name, screen)
            }
        }
        val changed = parsed.filter { old[it.file.name] !== it }.map { it.file.name }
        specs.clear()
        specs += parsed.sortedWith(compareBy({ it.page }, { it.order }, { it.file.name }))
        val previous = HashMap(instances)
        instances.clear()
        for (spec in parsed) {
            val program = spec.program ?: continue
            if (program.needsLinux && !linux) continue
            val prev = previous.remove(spec.file.name)
            if (prev?.program === program) {
                instances[spec.file.name] = prev
                continue
            }
            prev?.let(stateFiles::stop)
            val name = spec.file.name
            val inst =
                WidgetInstance(
                    program,
                    services,
                    { message -> writeError(spec.file, message, append = true) },
                    stateFiles.saved(name),
                    stateFiles.sealed(name),
                    onScreen = { open ->
                        when {
                            program.kind == OwlKind.App -> if (!open) appCloses.tryEmit(name)
                            program.kind == OwlKind.Panel -> if (!open) panelCloses.tryEmit(name)
                            open -> openScreen = name
                            openScreen == name -> openScreen = null
                        }
                    },
                    linux = { linux },
                    foreground = { (shownApps[name] ?: 0) > 0 || openScreen == name || name in shownPanels },
                    onRetract = { message -> retractError(spec.file, message) },
                    pickedDir = stateFiles.picked(name),
                    kept = kept[name],
                    writer = stateFiles.writer,
                )
            prev?.let(inst::adopt)
            instances[spec.file.name] = inst
            inst.start(scope) { isLive(specs.firstOrNull { it.file.name == name } ?: spec) }
        }
        if (openScreen?.let { instances[it]?.program?.screen } == null) openScreen = null
        // Stopped first: stopping saves persisted values, which forget() then deletes.
        previous.values.forEach(stateFiles::stop)
        dropAppTasks(previous.filterValues { it.program.kind == OwlKind.App }.keys.toSet())
        // An empty listing at startup must not wipe the layout.
        if (old.isNotEmpty() && files.isNotEmpty()) {
            for (name in old.keys - parsed.map { it.file.name }.toSet()) forget(name)
        }
        if (allLoaded) changed.forEach(::requestPreview)
        if (!loaded) {
            loaded = true
            val first = pages.firstOrNull { p -> itemsOn(p).any { !it.isFace } }
            if (first != null && first != 1) arrangePages(pages)
        }
        if (!complete) return
        if (!allLoaded) {
            runtime.drawOwlIcons(parsed.filter { it.kind == OwlKind.App })
            allLoaded = true
            home.loaded()
            cleanupUninstalledAndroidWidgets()
        }
        checkDependencies(parsed)
    }

    @androidx.annotation.MainThread
    fun cleanupUninstalledAndroidWidgets(packageName: String? = null, replacing: Boolean = false) {
        androidWidgets.refreshProviderAvailability()
        if (replacing) return
        val tiles = home.androidWidgetTiles()
        val removeIds = tiles.filter { tile ->
            val provider = tile.provider?.let(android.content.ComponentName::unflattenFromString)
                ?: androidWidgets.records.firstOrNull { it.appWidgetId == tile.appWidgetId }?.provider
            provider != null && (packageName == null || packageName == provider.packageName) &&
                androidWidgets.confirmedUninstalled(tile.appWidgetId, provider)
        }.map { it.appWidgetId }.toSet()
        removeIds.forEach { id ->
            androidWidgets.remove(id)
            home.removeAndroidWidgetTile(id)
        }
        if (removeIds.isNotEmpty()) home.changed()
    }

    /**
     * Answers an `owl-send` request: lines of the widget's file name, the
     * command (set or refresh), and for set the state's name, then its value
     * to the end. The answer, `ok` or `error: ...`, goes to <id>.done.
     */
    private suspend fun receive(id: String) {
        val request = File(inboxDir, "$id.req")
        val text = withContext(Dispatchers.IO) { runCatching { request.readText() }.getOrNull().also { request.delete() } } ?: return
        val parts = text.split("\n", limit = 4)
        val name = parts[0]
        val spec = specs.firstOrNull { it.file.name == name }
        val inst = spec?.let(::instance)
        val reply =
            when {
                spec == null -> "error: the launcher hasn't loaded it"
                spec.program == null -> "error: it doesn't compile; run owl-check $name"
                inst == null -> "error: it isn't running" + if (waitsForLinux(spec)) ", because it needs Linux" else ""
                parts.getOrNull(1) == "refresh" -> "ok".also { inst.refreshNow() }
                parts.getOrNull(1) == "set" -> inst.setState(parts.getOrNull(2).orEmpty(), Json.parseOrText(parts.getOrNull(3).orEmpty()))?.let { "error: $it" } ?: "ok"
                else -> "error: unknown command '${parts.getOrNull(1).orEmpty()}'"
            }
        withContext(Dispatchers.IO) {
            runCatching { writeAtomically(File(inboxDir, "$id.done"), (reply + "\n").toByteArray()) }
        }
    }

    var loaded by mutableStateOf(false)
        private set

    var allLoaded by mutableStateOf(false)
        private set

    private val previews = Previews(context)
    private val previewQueue = Channel<String>(Channel.UNLIMITED)
    private val queued = HashSet<String>()

    private val previewing = mutableStateListOf<String>()

    @MainThread
    private fun requestPreview(name: String) {
        if (queued.add(name)) previewQueue.trySend(name)
    }

    @MainThread
    private suspend fun renewPreview(
        name: String,
        hash: String,
    ) {
        val spec = specs.firstOrNull { it.file.name == name && it.program != null } ?: return
        requestPreview(name)
        writeCheck(spec.file, hash, "ok").join()
    }

    private suspend fun preview(name: String) {
        queued.remove(name)
        val spec = specs.firstOrNull { it.file.name == name } ?: return
        val program = spec.program ?: return
        val hash = hashes[name] ?: return
        val skip =
            when {
                program.terminal -> "Terminal tiles aren't previewed"
                program.browser -> "Browser tiles aren't previewed"
                waitsForLinux(spec) -> "it needs Linux, which isn't installed"
                !missing[name].isNullOrEmpty() -> "it needs ${missing[name]!!.joinToString(" ")}; install with pacman -S --needed"
                instance(spec) == null -> "it isn't running"
                else -> null
            }
        if (skip != null) {
            writeCheck(spec.file, hash, "ok", "preview-skipped $hash $skip")
            return
        }
        val inst = instance(spec)!!
        if (!onHome(spec)) return previewView(spec, inst, hash)
        val cells = tileCells(spec)
        val (w, h) = if (spec.isFace) layout.pagePx(context.resources.displayMetrics) else layout.tilePx(cells, context.resources.displayMetrics)
        previewing += name
        val loaded = loadedOf(inst)
        var screen: String? = null
        val ok =
            try {
                previews.render(spec, inst, shownCells(cells), w, h, File(previewDir, "$name.png"), loaded).also {
                    if (it && program.screen != null) {
                        val dm = context.resources.displayMetrics
                        if (previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, File(previewDir, "$name.screen.png"), loaded)) {
                            screen = "screen $hash ${dm.widthPixels}x${dm.heightPixels}"
                        }
                    }
                }
            } finally {
                previewing.remove(name)
            }
        if (hashes[name] != hash || name in queued) return
        val line = if (ok) shownCells(cells).let { (c, r) -> "preview $hash ${c}x$r ${w}x$h" } else "preview-skipped $hash rendering failed"
        val home = if (spec.isFace) null else layout.cell(name)?.let { listOfNotNull("home $hash ${it.x} ${it.y} ${it.w} ${it.h}", layout.grid?.let { (cols, rows) -> "$cols $rows" }).joinToString(" ") }
        writeCheck(spec.file, hash, "ok", listOfNotNull(line, screen, home).joinToString("\n"))
    }

    private fun tileCells(spec: WidgetSpec) = (if (spec.isFace) layout.grid ?: (layout.columns to 12) else null) ?: layout.cell(spec.file.name)?.let { it.w to it.h } ?: spec.size?.let { (w, h) -> w.coerceIn(1, layout.columns) to h.coerceAtLeast(1) } ?: (3 to 3)

    private fun shownCells(cells: Pair<Int, Int>) = if (layout.turned) cells.second to cells.first else cells

    private fun loadedOf(inst: WidgetInstance): suspend () -> Unit = { snapshotFlow { inst.loaded() }.first { it } }

    private suspend fun previewView(
        spec: WidgetSpec,
        inst: WidgetInstance,
        hash: String,
    ) {
        val name = spec.file.name
        val dm = context.resources.displayMetrics
        val wallpaper = spec.kind == OwlKind.Wallpaper
        val screen = File(previewDir, "$name.screen.png")
        val shots = if (wallpaper) listOf(Previews.Shot(screen, 2_000), Previews.Shot(File(previewDir, "$name.later.png"), 3_000)) else listOf(Previews.Shot(screen))
        previewing += name
        val ok =
            try {
                previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, shots, loadedOf(inst))
            } finally {
                previewing.remove(name)
            }
        if (hashes[name] != hash || name in queued) return
        val tile =
            "preview-skipped $hash " +
                when (spec.kind) {
                    OwlKind.Panel -> "a panel has no tile"
                    OwlKind.Keybar -> "the terminal key bar has no tile"
                    OwlKind.Strip -> "the strip has no tile"
                    OwlKind.Wallpaper -> "a wallpaper has no tile"
                    else -> "an app has no tile"
                }
        val lines = mutableListOf(if (ok) "$tile\nscreen $hash ${dm.widthPixels}x${dm.heightPixels}" else "$tile; rendering its screen failed")
        if (wallpaper) {
            if (ok) lines += "later $hash"
            lines += "wallpaper $hash ${wallpaperState(LauncherStyle.style, name, withContext(Dispatchers.IO) { WallpaperPlace.shown(context) })}"
        }
        writeCheck(spec.file, hash, "ok", lines.joinToString("\n"))
    }

    /**
     * For scripts/store-previews.sh in debug builds: writing .check/<file>.themes asks for .preview/themes/<theme>/<file>.png
     * in every bundled Omarchy theme, then .preview/themes/<file>.done. Each line of the .themes file is a screen: the
     * states to set before it's drawn, as `view = "watch"; openId = ""`, in order; `wait = 60` pauses that many seconds
     * there. The first is <file>.png, the rest <file>.<n>.png.
     */
    private suspend fun previewThemes(
        name: String,
        screens: List<String> = emptyList(),
    ) {
        val spec = specs.firstOrNull { it.file.name == name } ?: return
        val inst = instance(spec) ?: return
        val cells = tileCells(spec)
        val (w, h) = if (spec.isFace) layout.pagePx(context.resources.displayMetrics) else layout.tilePx(cells, context.resources.displayMetrics)
        val themes = withContext(Dispatchers.IO) { runtime.themes.bundled }
        val before = Palette.current
        val dir = File(previewDir, "themes")
        previewing += name
        try {
            val loaded = loadedOf(inst)
            withTimeoutOrNull(30_000) { loaded() }
            val dm = context.resources.displayMetrics
            // A widget's screen { } instead of its tile, from a `screen = true` line on, until `screen = false`.
            var full = false
            for ((n, screen) in screens.ifEmpty { listOf("") }.withIndex()) {
                for ((state, value) in assignments(screen)) {
                    if (state == "wait") {
                        delay((value.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 300.0).times(1000).toLong())
                        continue
                    }
                    if (state == "screen" && spec.kind == OwlKind.Widget) {
                        full = value == "true" && inst.program.screen != null
                        if (value == "true" && !full) Log.w("widgets", "preview screen ${n + 1} of $name: it has no screen { }; drawing the tile")
                        continue
                    }
                    inst.setState(state, Json.parseOrText(value))?.let { Log.w("widgets", "preview screen ${n + 1} of $name: $it") }
                }
                if (screen.isNotEmpty()) {
                    delay(SCREEN_SETTLE_MS)
                    withTimeoutOrNull(30_000) { loaded() }
                }
                val ready: suspend () -> Unit = {}
                for (theme in themes) {
                    Palette.apply(theme.colors)
                    val out = File(dir, "${theme.name}/$name${if (n > 0) ".${n + 1}" else ""}.png")
                    if (!onHome(spec) || full) {
                        previews.renderScreen(spec, inst, dm.widthPixels, dm.heightPixels, out, ready)
                    } else {
                        previews.render(spec, inst, shownCells(cells), w, h, out, ready)
                    }
                }
            }
        } finally {
            Palette.restore(before)
            previewing.remove(name)
        }
        withContext(Dispatchers.IO) { File(dir, "$name.done").writeText("${cells.first}x${cells.second} ${w}x$h\n") }
    }

    private fun assignments(screen: String) = SCREEN_STATE.findAll(screen).map { it.groupValues[1] to it.groupValues[2].trim() }.toList()

    private fun isLive(spec: WidgetSpec): Boolean {
        if (!missing[spec.file.name].isNullOrEmpty()) return false
        if (spec.file.name in previewing) return true
        if ((shownApps[spec.file.name] ?: 0) > 0) return true
        if (spec.kind == OwlKind.Keybar) return keybarShown > 0
        if (!visible) return false
        if (spec.kind == OwlKind.Strip) return LauncherStyle.recentApps && stripSpec()?.file?.name == spec.file.name
        if (spec.file.name == openScreen) return true
        if (spec.kind == OwlKind.Panel) return spec.file.name in shownPanels || spec.file.name in gesturePanels()
        if (!onHome(spec)) return false
        val pages = pages
        val here = pages.indexOf(activePage)
        val there = pages.indexOf(spec.page)
        return here < 0 || there < 0 || kotlin.math.abs(here - there) <= 1
    }

    private fun compile(
        file: File,
        previous: WidgetSpec?,
    ): WidgetSpec {
        val stamp = file.lastModified()
        val bytes = runCatching { file.readBytes() }.getOrElse { return broken(file, previous, stamp, it.message ?: "can't read", "") }
        val text = String(bytes)
        val hash = sha256Hex(bytes)
        hashes[file.name] = hash
        return try {
            val p = Compiler.compile(text)
            writeError(file, null)
            // Advice, after the clear and before the check result, so owl-check prints it with the rest.
            for (w in p.warnings + limits.warnings(p)) writeError(file, "warning: $w", append = true)
            writeCheck(file, hash, "ok")
            WidgetSpec(file, p.name, layout.pageOn(file.name, p.page), p.order, p, null, p.size, p.minSize, stamp, p.kind)
        } catch (e: CompileError) {
            broken(file, previous, stamp, Source(text).format(e), hash, OwlKind.of(text))
        } catch (e: RuntimeException) {
            broken(file, previous, stamp, e.toString(), hash, OwlKind.of(text))
        }
    }

    private fun broken(
        file: File,
        previous: WidgetSpec?,
        stamp: Long,
        error: String,
        hash: String,
        kind: OwlKind = previous?.kind ?: OwlKind.Widget,
    ): WidgetSpec {
        writeError(file, error)
        writeCheck(file, hash, "error")
        return WidgetSpec(file, file.nameWithoutExtension, previous?.page ?: layout.pageOn(file.name, if (kind == OwlKind.Face) FACE_PAGE else 1), previous?.order ?: 999, null, error, previous?.size, previous?.minSize ?: (1 to 1), stamp, kind)
    }

    /** Error files are written in order: a clear must never land after the error that follows it. */
    private val errorWriter = Dispatchers.IO.limitedParallelism(1)

    private fun writeError(
        file: File,
        error: String?,
        append: Boolean = false,
    ) {
        val target = File(errorDir, file.name + ".txt")
        scope.launch(errorWriter) {
            runCatching {
                when {
                    error == null -> target.delete()
                    append -> {
                        errorDir.mkdirs()
                        val line = "runtime: $error"
                        if (target.length() < 64 shl 10 && (!target.exists() || line !in target.readLines())) target.appendText("$line\n")
                    }
                    else -> {
                        errorDir.mkdirs()
                        target.writeText(error + "\n")
                    }
                }
            }
        }
    }

    private fun retractError(
        file: File,
        error: String,
    ) {
        val target = File(errorDir, file.name + ".txt")
        scope.launch(errorWriter) {
            runCatching {
                if (!target.exists()) return@runCatching
                val lines = target.readLines()
                val kept = lines - "runtime: $error"
                when {
                    kept.size == lines.size -> Unit
                    kept.isEmpty() -> target.delete()
                    else -> target.writeText(kept.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    /**
     * Writes .check/<file>.txt for `owl-check`: `sha256 <hash>`, `result ok` or
     * `result error`, and once rendered, `preview <hash> <cells> <pixels>` or
     * `preview-skipped <hash> <why>`, then `screen <hash> <pixels>` for a screen { } and `home <hash> <x> <y> <w> <h> <columns> <rows>`
     * for a tile's cell on home and home's grid. After the error file, in the same order,
     * so a check that sees the hash also sees that version's errors.
     */
    private fun writeCheck(
        file: File,
        hash: String,
        result: String,
        preview: String? = null,
    ): Job {
        val text = "sha256 $hash\nresult $result\n" + (preview?.let { "$it\n" } ?: "")
        return scope.launch(errorWriter) {
            runCatching { writeAtomically(File(checkDir, "${file.name}.txt"), text.toByteArray()) }
        }
    }

    fun recheckDependencies() {
        scope.launch { checkDependencies(specs.toList()) }
    }

    private suspend fun checkDependencies(specs: List<WidgetSpec>) {
        if (!linux) return
        val programs = specs.mapNotNull { it.program }
        val packages = programs.flatMap { it.requires["pacman"].orEmpty() }.distinct()
        val bins = programs.flatMap { it.programs }.distinct()
        if (packages.isEmpty() && bins.isEmpty()) {
            missing.clear()
            return
        }
        val out = runCatching { services.shells.run(DependencyCheck.script(packages, bins), 20).out }.getOrElse { return }
        val found = DependencyCheck.parse(out)
        val missingPkgs = found.packages
        val missingBins = found.programs
        for (spec in specs) {
            val p = spec.program ?: continue
            val need = p.requires["pacman"].orEmpty().filter { it in missingPkgs }
            if (need.isEmpty()) missing.remove(spec.file.name) else missing[spec.file.name] = need
            if (need.isNotEmpty() && autoInstall.remove(spec.file.name)) installDependencies(spec)
            val undeclared = if (need.isEmpty()) p.programs.filter { it in missingBins } else emptyList()
            for (bin in undeclared) {
                if (warned.add("${spec.file.name}:${spec.stamp}:$bin")) {
                    writeError(spec.file, "warning: runs `$bin`, which isn't installed; add its package to requires { pacman: [...] }", append = true)
                }
            }
        }
    }

    private val warned = HashSet<String>()

    /** A full sync, as the bootstrap does, so no partial upgrades. */
    fun installDependencies(spec: WidgetSpec) {
        val name = spec.file.name
        val packages = missing[name].orEmpty()
        if (packages.isEmpty() || installs[name] == Install.Running) return
        installs[name] = Install.Running
        scope.launch {
            val (ok, tail) = runtime.pacman.lock.withLock { withContext(Dispatchers.IO) { proot.runJob(pacmanInstall(packages)) } }
            if (ok) installs.remove(name) else installs[name] = Install.Failed(tail.toString())
            checkDependencies(specs.toList())
        }
    }

    fun managed(): List<Managed> {
        fun asset(
            path: String,
            target: File,
            policy: Policy,
        ) = Managed.asset(context, path, target, policy)

        val assets = context.assets
        return buildList {
            add(asset("widgets/README.md", File(dir, "README.md"), Policy.Owned))
            for (name in assets.list("widgets/docs").orEmpty()) add(asset("widgets/docs/$name", File(dir, "docs/$name"), Policy.Owned))
            for (name in assets.list("widgets/examples").orEmpty()) add(asset("widgets/examples/$name", File(dir, "examples/$name"), Policy.Seeded))
            for (name in assets.list("widgets").orEmpty().filter { it.endsWith(".owl") }) add(asset("widgets/$name", File(dir, name), Policy.Seeded))
            add(asset("widgets/$DRAWER", File(dir, STOCK_DRAWER), Policy.Owned))
            add(asset("widgets/$KEYBAR", File(dir, STOCK_KEYBAR), Policy.Owned))
            add(asset("widgets/$STRIP", File(dir, STOCK_STRIP), Policy.Owned))
        }
    }

    /** Agents run in a project of their own read only their own global file, which points at the guide. */
    fun guestManaged(): List<Managed> =
        listOf(Managed.text(File(proot.home, GUEST_GUIDE), Policy.Owned) { agentGuide(limits) }) +
            listOf("AGENTS.md", "CLAUDE.md").map { Managed.text(File(proot.home, it), Policy.Seeded) { agentGuideCopy(limits) } } +
            AGENT_GLOBAL_FILES.map { Managed.text(File(proot.home, it), Policy.Seeded) { agentPointer(limits) } } +
            listOf("owl-check", "owl-send").map { bin ->
                Managed.asset(context, "$bin.sh", File(proot.rootfs, "usr/local/bin/$bin"), Policy.Owned, executable = true)
            }

    companion object {
        private val SCREEN_STATE = Regex("""(\w+)\s*=\s*("(?:[^"\\]|\\.)*"|[^;]+)""")

        private const val SCREEN_SETTLE_MS = 3_000L

        private const val STILL_AFTER_MS = 1_000L

        private const val TERMINAL_ASSET = "45-terminal.owl"

        const val DRAWER = "drawer.owl"

        const val STOCK_DRAWER = ".stock-drawer.owl"

        const val KEYBAR = "keybar.owl"

        const val STOCK_KEYBAR = ".stock-keybar.owl"

        const val STRIP = "strip.owl"

        const val STOCK_STRIP = ".stock-strip.owl"
        private const val STRIP_HEIGHT = "strip_height_px"
        private const val STRIP_WIDTH = "strip_width_px"
        private const val TERMINAL_PREFIX = "terminal-"
        private const val AGENT_PREFIX = "agent-"

        const val GUEST_DIR = ".config/omalauncher/widgets"

        const val GUEST_GUIDE = ".config/omalauncher/AGENTS.md"

        /** Global instructions of agents that don't read ~/AGENTS.md or ~/CLAUDE.md from a project of their own: Codex, OpenCode, Qwen Code, and Claude Code outside ~. */
        private val AGENT_GLOBAL_FILES = listOf(".claude/CLAUDE.md", ".codex/AGENTS.md", ".config/opencode/AGENTS.md", ".qwen/QWEN.md")

        private val AGENT_GLOBAL_POINTER =
            """
            # omalauncher

            This Linux runs inside an Android launcher, omalauncher, as Arch Linux ARM under proot. Before working on
            the phone, its home screen, widgets or apps (`.owl` files), or on why something doesn't work in this Linux
            (there is no systemd), read ~/$GUEST_GUIDE: the launcher keeps it up to date.
            """.trimIndent() + "\n"

        private const val LINUX_SECTION = "\n\n## This Linux"

        private val AGENT_GUIDE =
            """
            # omalauncher

            This Arch system runs inside an Android launcher, omalauncher; its source is at
            https://github.com/SimonSchubert/omalauncher, should you need to understand how the launcher works.

            ## This Linux

            It's Arch Linux ARM under proot, not a booted system: you are root already (no sudo needed), and there is no
            systemd (systemctl, services and timers don't work), no cron, no Docker and no kernel modules. A server, bot or
            gateway keeps running in the background, but only as long as the terminal or window it was started in stays
            open, and nothing starts it again: run it in the foreground there. An agent's own scheduler is such a program:
            Hermes's cron jobs and messaging bots only run while a window with Hermes is open.

            Install packages with pacman or yay, command-line tools with mise. A Chromium that a tool downloads
            (Playwright, an agent's browser) needs --no-sandbox, as you are root, and its libraries from pacman: nss
            at-spi2-core libcups libxcomposite libxdamage libxrandr mesa cairo pango.

            ## Files and apps

            /sdcard is the phone's own storage, but it shows only the files Linux put there itself: save files for the
            user's other apps in /sdcard/Download or /sdcard/Documents (pictures in /sdcard/Pictures). The user's other
            files are in the phone folders they let Linux reach, which have no path: `omalauncher folders` lists them,
            `omalauncher ls`, `get` and `put` list and copy files in and out, and `omalauncher pick` lets the user choose
            any file on the phone. What the user shares to Linux from another app's share sheet is saved in ~/Downloads,
            text and links as a shared-<date>-<time>.txt file.

            xdg-open opens http(s) links in Android's browser; `omarchy-edit <file>` opens a file in the launcher's
            editor and `omarchy-files [folder]` its file manager; GUI apps (Wayland) open as windows on the launcher.

            ## Widgets, apps and panels

            Home-screen widgets are `.owl` files in ~/$GUEST_DIR, written in a small declarative language documented in
            README.md there (and docs/ next to it); so are apps for the app drawer (`app "name" { }`) and panels that
            swiping up or down or a double tap on home opens (`panel "name" { }`, picked with gestures.swipe-up, gestures.swipe-down and gestures.double-tap in
            ~/${StyleStore.GUEST_DIR}/${StyleStore.FILE}). When the user asks for an app, a game or a tool for the phone,
            write it as an owl app unless they ask for something else, such as a web page or a Linux program; README.md
            lists games and other examples to start from.

            The app drawer is the panel drawer.owl there: to change the drawer, edit it; .stock-drawer.owl is the drawer
            as this launcher ships it. Likewise keybar.owl (`keybar "name" { }`) is the terminal key bar over the soft
            keyboard while typing in a terminal, and .stock-keybar.owl the bar as shipped; strip.owl (`strip "name" { }`)
            is the strip of recent apps above home's prompt bar, and .stock-strip.owl the strip as shipped.

            An animated wallpaper for the lock screen or home is a `wallpaper "name" { }` file there (docs/wallpapers.md),
            picked in ${StyleStore.FILE} with wallpaper for home and lock-wallpaper for the lock screen. When the user asks for a
            live wallpaper or an animated lock screen, write one. Only the user can make the launcher Android's wallpaper, once,
            in settings › style › wallpaper; owl-check says whether they have.

            Saved files show up on the phone within a second. After saving, run `owl-check <file>`: it prints the errors
            and the path of a PNG of the tile or view, drawn with live data; look at it to check the layout. examples/
            holds more widgets to learn from or move up to use. Scripts and hooks can set a running widget's state or
            refresh it with `owl-send <file> set <state> <value>` and `owl-send <file> refresh`.

            To add a real Android app widget as its own home-screen tile, long-press empty home space,
            choose “Add Android widget”, then select and configure the provider. The widget appears as a
            standalone resizable tile; Android widgets cannot be embedded inside an OWL file. Remove its
            tile through the launcher's normal home-tile removal action.

            ## The launcher's look and home

            The launcher's look (theme, the wallpapers of home and the lock screen, an image or an animated one each, tile
            spacing and borders, corners, the system bars' colors, the terminals' font) is ~/${StyleStore.GUEST_DIR}/${StyleStore.FILE}; ${StyleStore.DEFAULTS} next to it lists
            every setting with its default and range. Changes show within a second; ${StyleStore.ERRORS} there says what
            was ignored and why.

            Where everything on home is (pages in order, faces, widgets, pinned apps and folders, each tile's cell) is
            ~/${HomeStore.GUEST_DIR}/${HomeStore.FILE}; edit it to move, resize or pin things or reorder pages;
            ${HomeStore.ERRORS} next to it says what was left out and why. docs/home.md in the widgets folder explains it.

            ## The phone

            The phone's approximate location, its calendar, the AirPods connected to it, its battery, what its
            air pressure, light, temperature and humidity sensors read and the steps walked today are
            `omalauncher location`, `omalauncher calendar [days]`, `omalauncher airpods`, `omalauncher battery`,
            `omalauncher environment` and `omalauncher steps`
            (JSON; `omalauncher --help` says more), where the launcher was allowed them.
            `omalauncher notify <title> [text]` puts a notification on the phone, to tell the user something they should
            know while away, such as a long task being done; `omalauncher share <file>...` opens Android's share sheet for files, to send them on
            with an app the user picks. `omalauncher version` prints the launcher's version and the commands it has.

            ## Other devices

            Connected devices (the user's other phones and Omarchy computers with the Omalauncher plugin) keep widgets,
            their `persist` values, the theme and the background the same as this phone, over SSH on the local network.
            `omalauncher devices` lists them both ways, with what syncs with each;
            `omalauncher devices sync <device> theme|background on|off` and `… widget <name> on|off` change that,
            `omalauncher devices disconnect <device>` forgets one, and `omalauncher devices connect` puts a code on the
            screen for the user to scan with the other device. Only the user can accept a device, by confirming on the
            one that scans. `omalauncher-sync call <request>…` sends one request to a device this phone follows and
            prints its JSON answer (`omalauncher-sync --help` lists them: its widgets, a widget's file or values, its
            theme…); `--device=<name>` picks one when there are several.
            """.trimIndent() + "\n"

        internal fun agentPointer(limits: BuildLimits) = AGENT_GLOBAL_POINTER + "\n" + limits.abilities

        internal fun agentGuide(limits: BuildLimits) = AGENT_GUIDE.replaceFirst(LINUX_SECTION, "\n\n" + limits.abilities + LINUX_SECTION.drop(1)) + limits.guide

        private fun agentGuideCopy(limits: BuildLimits) =
            agentGuide(limits).replaceFirst(
                "\n\n## What you can do here",
                "\n\nThe launcher keeps this file up to date until it's edited; ~/$GUEST_GUIDE always matches the installed " +
                    "launcher, so where the two differ, that one is right.\n\n## What you can do here",
            )
    }
}
