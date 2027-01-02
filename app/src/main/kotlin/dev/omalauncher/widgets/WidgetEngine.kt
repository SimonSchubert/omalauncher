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
import dev.omalauncher.system.FolderWatches
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.BuildConfig
import dev.omalauncher.net.httpGet
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.Runtime
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.Proot
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.lang.CompileError
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Source
import dev.omalauncher.widgets.lang.textsLanguage
import dev.omalauncher.widgets.market.Shared
import dev.omalauncher.widgets.runtime.Services
import dev.omalauncher.widgets.runtime.WidgetInstance
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    private val limits by lazy { BuildLimits.of(context) }

    /** Where `owl-send` drops requests (<id>.req) and reads the answers (<id>.done); see [receive]. */
    private val inboxDir get() = File(dir, ".inbox")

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
    private val checks = WidgetChecks(dir, scope)
    private val previews = WidgetPreviews(context, runtime, this, checks)
    private val dependencies = WidgetDependencies(proot, runtime, this, services, checks, scope)
    private val stateFiles = WidgetStateFiles(stateDir, pickedDir, File(context.cacheDir, "widget-removed"), scope)

    var launcherAction by services::launcherAction

    internal var appHandlers by services::appHandlers

    var view by services::view

    val airpods get() = services.airpods
    val surroundings get() = services.surroundings

    val volume get() = services.volume

    val calls get() = services.calls

    val sms get() = services.sms
    val grants get() = services.grants

    /** android.media and android.modes' Do Not Disturb switch need notification access. */
    val media get() = services.media
    val modes get() = services.modes
    val alarm get() = services.alarm

    val market = Market(this, OwlKind.Widget, StoreDrawings(File(context.cacheDir, "store-drawn"), BuildConfig.VERSION_CODE) { httpGet(Market.BASE + it) })
    val faceMarket = Market(this, OwlKind.Face)
    val appMarket = Market(this, OwlKind.App)
    val panelMarket = Market(this, OwlKind.Panel)
    val wallpaperMarket = Market(this, OwlKind.Wallpaper)

    val markets get() = listOf(market, faceMarket, appMarket, panelMarket, wallpaperMarket)

    private fun samplePhone(name: String): Services? {
        if (!BuildConfig.DEBUG) return null
        val sample = (runCatching { Json.parse(File(checks.dir, "$name.phone").readText()) }.getOrNull() as? Obj)?.fields ?: return null
        return SamplePhone(services, sample)
    }

    fun market(kind: OwlKind) = markets.firstOrNull { it.kind == kind } ?: market

    var updating by mutableStateOf(false)
        private set

    var updateError by mutableStateOf<Pair<String, StoreMessage>?>(null)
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
                        m.install(e, page = 0)?.let { updateError = e.name to it }
                    }
                }
            } finally {
                updating = false
            }
        }
    }

    val missing get() = dependencies.missing

    val installs get() = dependencies.installs

    fun installDependencies(spec: WidgetSpec) = dependencies.install(spec)

    fun recheckDependencies() = dependencies.recheck()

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
        watch?.close()
        watch = watchWidgets()
        changes.trySend(true)
    }

    private fun watchWidgets() =
        FolderWatches.ofApp.watch(dir) { event, name ->
            if (event != FileObserver.MODIFY && name != null && name.endsWith(".owl")) changes.trySend(true)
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
            dependencies.clear()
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

    private fun gesturePanels() = setOfNotNull(drawerPanel(), LauncherStyle.style[Style.SWIPE_DOWN], LauncherStyle.style[Style.SWIPE_DOWN_LEFT], LauncherStyle.style[Style.SWIPE_DOWN_RIGHT])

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

    fun sharedWidgetIsSame(shared: Shared): Boolean? = File(dir, shared.fileName).takeIf { it.exists() }?.let { runCatching { it.readText() == shared.text }.getOrDefault(false) }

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
        dependencies.installWhenLoaded(fileName)
    }

    class Removed(
        val item: HomeItem,
        internal val shortcuts: Shortcuts.Kept,
        internal val places: WidgetLayout.Places,
    )

    var removed by mutableStateOf<Removed?>(null)
        private set

    private var returning: String? = null

    @MainThread
    fun removeFromHome(item: HomeItem) {
        forgetRemoved()
        val kept = shortcuts.keep(item.key)
        val places = layout.places(kept.keys)
        when (item) {
            is WidgetItem -> removeWidget(item.spec, keepState = true)
            is Shortcut, is Folder -> shortcuts.remove(item.key)
            is AndroidWidgetItem -> {
                androidWidgets.remove(item.appWidgetId)
                home.removeAndroidWidgetTile(item.appWidgetId)
                return
            }
        }
        layout.remove(item.key)
        removed = Removed(item, kept, places)
    }

    @MainThread
    fun undoRemoval() {
        val back = removed ?: return
        removed = null
        val item = back.item
        val others = itemsOn(item.page).filter { it.key !in back.places.keys }
        if (item is WidgetItem) {
            val file = item.spec.file
            if (!file.exists() && !trashed(file).renameTo(file)) return stateFiles.dropAside()
            stateFiles.takeBack(file.name)
            returning = file.name
        } else {
            shortcuts.putBack(back.shortcuts)
        }
        layout.putBack(back.places)
        val cell = layout.cell(item.key)
        if (cell != null && others.any { layout.cell(it.key)?.overlaps(cell) == true }) layout.clearCell(item.key)
        if (item is WidgetItem) changes.trySend(false)
    }

    @MainThread
    fun forgetRemoved() {
        if (removed == null) return
        removed = null
        stateFiles.dropAside()
    }

    private fun trashed(file: File) = File(File(dir, ".removed").apply { mkdirs() }, file.name)

    fun removeWidget(
        spec: WidgetSpec,
        keepState: Boolean = false,
    ) {
        spec.file.renameTo(trashed(spec.file))
        instances.remove(spec.file.name)?.let(stateFiles::stop)
        if (spec.kind == OwlKind.App) dropAppTasks(setOf(spec.file.name))
        if (openScreen == spec.file.name) openScreen = null
        shortcuts.removeOwl(spec)
        specs.remove(spec)
        if (keepState) stateFiles.setAside(spec.file.name)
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
        checks.forget(fileName)
        previews.forget(fileName)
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
    suspend fun wallpaperStill(spec: WidgetSpec): File? = previews.wallpaperStill(spec)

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
        val inst = WidgetInstance(program, services, { checks.error(file, it, append = true) }, linux = { linux })
        inst.start(scope, shown)
        return Wallpaper(file.name, stamp, inst)
    }

    val batterySaver: Flow<Boolean> = services.androidUpdates("modes")!!.map { (it as Obj).fields.getValue("saver").truthy }.distinctUntilChanged()

    @MainThread
    fun playWallpaper(
        program: Program,
        shown: () -> Boolean,
    ): WidgetInstance = WidgetInstance(program, services, { Log.w("widgets", "the preview of ${program.name}: $it") }, linux = { linux }).also { it.start(scope, shown) }

    fun tap(spec: WidgetSpec) {
        val inst = instance(spec) ?: return
        spec.program?.onTap?.run(inst.root, emptyList())
    }

    private val changes = Channel<Boolean>(Channel.CONFLATED)

    private var language = textsLanguage()

    private var watch: FolderWatches.Watch? = null

    @Suppress("unused") // Held so it isn't collected, which would stop the events for preview requests.
    private var checkObserver: FileObserver? = null

    @Suppress("unused") // The same, for owl-send.
    private var inboxObserver: FileObserver? = null

    fun start() {
        stateFiles.dropAside()
        scope.launch {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                checks.dir.mkdirs()
                // Requests from before this start have been given up on: owl-send waits a few seconds at most.
                // The guest can write here: a link in the inbox's place must not take what it points to with it.
                runCatching { LauncherData.deleteTree(inboxDir) }
                inboxDir.mkdirs()
                markets.forEach { it.load() }
            }
            // owl-check asks for a new preview by writing the file's hash to <file>.want, and takes the preview that's there once that's gone.
            checkObserver =
                object : FileObserver(checks.dir, CLOSE_WRITE or MOVED_TO) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path != null && path.endsWith(".record") && BuildConfig.DEBUG) {
                            val file = File(checks.dir, path)
                            val screens = runCatching { file.readLines() }.getOrDefault(emptyList()).map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                            file.delete()
                            scope.launch { previews.record(path.removeSuffix(".record"), screens) }
                            return
                        }
                        if (path != null && path.endsWith(".themes") && BuildConfig.DEBUG) {
                            val file = File(checks.dir, path)
                            val screens = runCatching { file.readLines() }.getOrDefault(emptyList()).map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                            file.delete()
                            scope.launch { previews.themes(path.removeSuffix(".themes"), screens) }
                            return
                        }
                        if (path == null || !path.endsWith(".want")) return
                        val want = File(checks.dir, path)
                        val hash = runCatching { want.readText().trim() }.getOrNull()
                        val name = path.removeSuffix(".want")
                        scope.launch {
                            home.settle()
                            if (hash != null && checks.hashes[name] == hash) previews.renew(name, hash)
                            withContext(Dispatchers.IO) { want.delete() }
                        }
                    }
                }.also { it.startWatching() }
            launch { previews.drawQueued() }
            inboxObserver =
                object : FileObserver(inboxDir, CLOSE_WRITE or MOVED_TO) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path != null && path.endsWith(".req")) scope.launch { receive(path.removeSuffix(".req")) }
                    }
                }.also { it.startWatching() }
            watch = watchWidgets()
            launch {
                snapshotFlow { loaded }.first { it }
                snapshotFlow { runtime.style.style[Style.COLUMNS] }.collect { layout.regrid(it) { screen -> itemsByPageOn(screen).values.toList() } }
            }
            launch {
                snapshotFlow { loaded }.first { it }
                snapshotFlow { runtime.style.style[Style.UNFOLDED_COLUMNS] }.collect { layout.regrid(it, Screen.UNFOLDED) { screen -> itemsByPageOn(screen).values.toList() } }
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
        stateFiles.settled()
        val compiled =
            files.mapCompiling { f ->
                val spec = old[f.name]?.takeIf { !relanguaged && it.stamp == f.lastModified() } ?: compile(f, old[f.name])
                val starts = spec.program?.takeIf { running[f.name] !== it && (linuxNow || !it.needsLinux) }
                spec to starts?.let { stateFiles.kept(it, services, f.name) }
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
        repage()
        if (specs.any { it.file.name == returning }) {
            returning = null
            layout.save()
        }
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
                    samplePhone(name) ?: services,
                    { message -> checks.error(spec.file, message, append = true) },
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
                    onRetract = { message -> checks.retract(spec.file, message) },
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
        if (allLoaded) changed.forEach(previews::request)
        if (!loaded) {
            loaded = true
            val first = pages.firstOrNull { p -> itemsOn(p).any { !it.isFace } }
            if (first != null && first != 1) arrangePages(pages)
        }
        if (!complete) return
        if (!allLoaded) {
            runtime.looks.drawOwlIcons(parsed.filter { it.kind == OwlKind.App })
            allLoaded = true
            home.loaded()
            cleanupUninstalledAndroidWidgets()
        }
        dependencies.check(parsed)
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

    private fun isLive(spec: WidgetSpec): Boolean {
        if (!missing[spec.file.name].isNullOrEmpty()) return false
        if (previews.showing(spec.file.name)) return true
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
        checks.hashes[file.name] = hash
        return try {
            val p = Compiler.compile(text)
            checks.error(file, null)
            // Advice, after the clear and before the check result, so owl-check prints it with the rest.
            for (w in p.warnings + limits.warnings(p)) checks.error(file, "warning: $w", append = true)
            checks.result(file, hash, "ok")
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
        checks.error(file, error)
        checks.result(file, hash, "error")
        return WidgetSpec(file, file.nameWithoutExtension, previous?.page ?: layout.pageOn(file.name, if (kind == OwlKind.Face) FACE_PAGE else 1), previous?.order ?: 999, null, error, previous?.size, previous?.minSize ?: (1 to 1), stamp, kind)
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
        listOf(Managed.text(File(proot.home, GUEST_GUIDE), Policy.Owned) { AgentGuide.guide(limits) }) +
            listOf("AGENTS.md", "CLAUDE.md").map { Managed.text(File(proot.home, it), Policy.Seeded) { AgentGuide.guideCopy(limits) } } +
            AgentGuide.globalFiles(proot.home).map { Managed.text(it, Policy.Seeded) { AgentGuide.pointer(limits) } } +
            listOf("owl-check", "owl-send").map { bin ->
                Managed.asset(context, "$bin.sh", File(proot.rootfs, "usr/local/bin/$bin"), Policy.Owned, executable = true)
            }

    companion object {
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

    }
}
