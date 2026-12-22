package dev.omalauncher.ui.store

import dev.omalauncher.ui.LocalPanelScrollEnd
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridPrefetchStrategy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import dev.omalauncher.ui.DialogFrame
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.linux.Agent
import dev.omalauncher.widgets.Market
import dev.omalauncher.widgets.StoreMessage
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.Catalog
import dev.omalauncher.widgets.market.CatalogEntry
import kotlinx.coroutines.launch
import java.util.Locale
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.CodeBlock
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.ImageViewer
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.ThemeStore
import dev.omalauncher.theme.WallpaperPick
import dev.omalauncher.theme.WallpaperPlace
import dev.omalauncher.ui.Mark
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.RefreshButton
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.bleed
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.home.Gestures
import dev.omalauncher.ui.home.SearchField
import dev.omalauncher.ui.keyScrolled
import dev.omalauncher.ui.passesKeys
import dev.omalauncher.ui.settings.WallpaperChooser
import dev.omalauncher.ui.settings.rememberWallpaperChooser
import dev.omalauncher.ui.takesPassedKeys

@Composable
fun StoreScreen(
    engine: WidgetEngine,
    agents: List<Agent>,
    page: Int,
    theme: String?,
    onDismiss: () -> Unit,
    initialKind: OwlKind = OwlKind.Widget,
    onOpenApp: (String) -> Unit = {},
    gestures: Gestures? = null,
    themes: ThemeStore? = null,
) {
    var kind by remember { mutableStateOf(if (initialKind == OwlKind.Face) OwlKind.Widget else initialKind) }
    val market = engine.market(kind)
    val faces = engine.faceMarket.takeIf { kind == OwlKind.Widget }
    val shelves = listOfNotNull(market, faces)
    val marketRatings = remember(market.entries) { StoreRating.byEntry(market.entries) }
    val faceRatings = remember(faces?.entries) { faces?.let { StoreRating.byEntry(it.entries) }.orEmpty() }
    val ratingsOf = { l: Listed -> (if (l.market === faces) faceRatings else marketRatings)[l.e.id].orEmpty() }
    val scope = rememberCoroutineScope()
    val chooser = themes?.let { rememberWallpaperChooser(it) }
    var open by remember { mutableStateOf<Pair<OwlKind, String>?>(null) }
    var message by remember { mutableStateOf<StoreMessage?>(null) }
    var viewing by remember { mutableStateOf<Viewed?>(null) }
    var placing by remember { mutableStateOf<List<Placing>>(emptyList()) }
    val filters =
        remember {
            OwlKind.entries.associateWith { StoreFilter() }.also { if (initialKind == OwlKind.Face) it.getValue(OwlKind.Widget).tab = FULL_SCREEN }
        }
    val filter = filters.getValue(kind)
    val shelf = remember(market, faces, filter) { Shelf(market, faces, filter) }
    LaunchedEffect(kind) { for (m in shelves) launch { m.refresh() } }
    val detail = open?.let { (k, id) -> shelves.firstOrNull { it.kind == k }?.let { m -> m.entries.firstOrNull { it.id == id }?.let { Listed(m, it) } } }
    val back = {
        open = null
        message = null
    }
    BoxWithConstraints {
        val wide = maxWidth - (PanelGap + PanelPadding) * 2 >= 720.dp
        val alone = detail?.takeIf { !wide }
        OverlayPanel(
            alone?.e?.name ?: stringResource(storeTitle(kind)),
            onDismiss,
            onBack = if (alone != null) back else LocalPanelBack.current,
            scrollsUnderBars = true,
            actions = {
                if (alone == null) {
                    RefreshButton(shelves.any { it.loading }) { for (m in shelves) scope.launch { m.refresh() } }
                }
            },
        ) {
            BoxWithConstraints {
                val paneWidth = (maxWidth * 0.42f).coerceIn(340.dp, 520.dp)
                val picked = if (wide) detail ?: shelf.first else detail
                val select = { l: Listed ->
                    open = l.market.kind to l.e.id
                    message = null
                }
                val showDetail = @Composable { l: Listed, modifier: Modifier ->
                    val (market, e) = l
                    val pick = { open = market.kind to e.id }
                    val companions = companionsOf(engine, e)
                    var skipped by remember(l.key) { mutableStateOf(emptySet<String>()) }
                    LaunchedEffect(l.key) { for (m in e.goesWith.map { engine.market(it.kind) }.distinct()) launch { m.refreshIfStale() } }
                    suspend fun installCompanion(c: Listed): StoreMessage? {
                        c.market.install(c.e, page)?.let { return it }
                        val file = c.market.installedVersion(c.e)?.file ?: return null
                        if (gestures != null && c.isDrawer) gestures.swipeUp = file else if (c.market.kind in PLACED) placing += Placing(c.market.kind, c.e.name, file)
                        return null
                    }
                    Detail(
                        market = market,
                        e = e,
                        theme = theme,
                        linux = engine.linux,
                        page = page,
                        message = message,
                        ratings = ratingsOf(l),
                        modifier = modifier,
                        onView = { image, whole -> viewing = Viewed(image, whole) },
                        onOpen = { market.installedVersion(e)?.let { onOpenApp(it.file) } },
                        placement = market.installedVersion(e)?.let { placement(market.kind, it.file, gestures, themes) },
                        onPlace = { market.installedVersion(e)?.let { placing = listOf(Placing(market.kind, e.name, it.file)) } },
                        companions = companions,
                        skipped = skipped,
                        drawerOpens = gestures?.let { swipeUpText(engine, it) },
                        onSkip = { c -> skipped = if (c.key in skipped) skipped - c.key else skipped + c.key },
                        onInstallCompanion = { c ->
                            pick()
                            scope.launch { message = installCompanion(c) }
                        },
                        onInstall = {
                            pick()
                            scope.launch {
                                val fresh = market.installedVersion(e) == null
                                val along = if (fresh) companions.filter { it.canInstall && it.key !in skipped } else emptyList()
                                message = market.install(e, page)
                                if (message != null) return@launch
                                val file = market.installedVersion(e)?.file
                                if (fresh && file != null && market.kind in PLACED) placing = listOf(Placing(market.kind, e.name, file))
                                message = along.mapNotNull { installCompanion(it) }.firstOrNull()
                                if (message == null && market.kind == OwlKind.Widget && placing.isEmpty()) onDismiss()
                            }
                        },
                        onAddPages = {
                            pick()
                            scope.launch { message = market.addPages(e) }
                        },
                        onRemove = {
                            pick()
                            message = null
                            val file = market.installedVersion(e)?.file
                            market.remove(e)
                            if (market.kind == OwlKind.Panel && file != null) gestures?.forget(file)
                            if (market.kind == OwlKind.Wallpaper && file != null) themes?.forgetWallpaper(file)
                        },
                    )
                }
                val list = @Composable { modifier: Modifier ->
                    Column(modifier) {
                        StoreSwitch(kind) {
                            kind = it
                            open = null
                            message = null
                        }
                        StoreList(engine, market, faces, agents, page, theme, filter, shelf, ratingsOf, if (wide) picked?.key else null, Modifier.weight(1f), select, onDismiss, onOpenApp)
                    }
                }
                when {
                    wide ->
                        Row {
                            list(Modifier.weight(1f))
                            Box(Modifier.padding(horizontal = 12.dp).width(1.dp).fillMaxHeight().background(Palette.border))
                            val pane = Modifier.width(paneWidth).fillMaxHeight()
                            if (picked != null) {
                                showDetail(picked, pane)
                            } else {
                                Box(pane, contentAlignment = Alignment.Center) {
                                    BasicText(stringResource(pickText(kind)), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                                }
                            }
                        }
                    detail != null -> {
                        BackHandler(onBack = back)
                        showDetail(detail, Modifier.padding(top = 8.dp).widthIn(max = ReadingWidth).align(Alignment.TopCenter))
                    }
                    else -> list(Modifier)
                }
            }
        }
        viewing?.let {
            BackHandler { viewing = null }
            val whole by produceState(it.image, it) { it.whole?.invoke()?.let { b -> value = b } }
            ImageViewer(whole, title = null) { viewing = null }
        }
        placing.firstOrNull()?.let { p ->
            val next = { placing = placing.drop(1) }
            when {
                p.kind == OwlKind.Panel && gestures != null -> PanelGestureDialog(engine, gestures, p.name, p.file, next)
                p.kind == OwlKind.Wallpaper && themes != null && chooser != null -> WallpaperPlaceDialog(engine, themes, chooser, p.name, p.file, next)
            }
        }
    }
}

@StringRes
private fun storeTitle(kind: OwlKind) =
    when (kind) {
        OwlKind.App -> R.string.store_apps_title
        OwlKind.Panel -> R.string.store_panels_title
        OwlKind.Wallpaper -> R.string.store_wallpapers_title
        else -> R.string.store_widgets_title
    }

private val SHELVES = listOf(OwlKind.Widget, OwlKind.App, OwlKind.Panel, OwlKind.Wallpaper)

private val PLACED = listOf(OwlKind.Panel, OwlKind.Wallpaper)

private class Placing(
    val kind: OwlKind,
    val name: String,
    val file: String,
)

private class Placement(
    val on: List<String>,
    @param:StringRes val shown: Int,
    @param:StringRes val pick: Int,
)

@Composable
private fun placement(
    kind: OwlKind,
    file: String,
    gestures: Gestures?,
    themes: ThemeStore?,
): Placement? =
    when {
        kind == OwlKind.Panel && gestures != null ->
            Placement(gestureChoices(gestures).filter { it.second.get() == file }.map { it.first }, R.string.store_panel_on, R.string.store_panel_pick)
        kind == OwlKind.Wallpaper && themes != null ->
            Placement(themes.placesShowing(file).map { stringResource(placeName(it)) }, R.string.store_wallpaper_on, R.string.store_wallpaper_pick)
        else -> null
    }

@StringRes
private fun placeName(place: WallpaperPlace) =
    when (place) {
        WallpaperPlace.Home -> R.string.style_home_screen
        WallpaperPlace.Lock -> R.string.style_wallpaper_lock
    }

@Composable
private fun gestureChoices(gestures: Gestures) =
    listOf(
        stringResource(R.string.gestures_swipe_up) to gestures::swipeUp,
        stringResource(R.string.gestures_swipe_down) to gestures::swipeDown,
        stringResource(R.string.gestures_double_tap) to gestures::doubleTap,
    )

@Composable
private fun gestureChoiceLabel(
    engine: WidgetEngine,
    gestures: Gestures,
    choice: String,
) = when {
    choice == Gestures.NONE -> stringResource(R.string.gestures_nothing)
    choice == Gestures.LOCK && gestures.canLock -> stringResource(R.string.gestures_lock)
    else -> engine.panels().firstOrNull { it.file.name == choice }?.name ?: choice.removeSuffix(".owl")
}

@Composable
private fun swipeUpText(
    engine: WidgetEngine,
    gestures: Gestures,
): String {
    val opens = stringResource(R.string.store_panel_will_open, stringResource(R.string.gestures_swipe_up))
    if (gestures.swipeUp == Style.SWIPE_UP.default) return opens
    return "$opens · " + stringResource(R.string.store_panel_instead, gestureChoiceLabel(engine, gestures, gestures.swipeUp))
}

@Composable
private fun PlaceDialog(
    title: String,
    onDone: () -> Unit,
    choices: @Composable () -> Unit,
) = DialogFrame(onDone) {
    BasicText(title, style = Mono.copy(fontSize = TextSize.Title))
    choices()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        BracketAction(stringResource(R.string.store_panel_not_now), Palette.muted, onClick = onDone)
    }
}

@Composable
private fun PlaceChoice(
    label: String,
    here: Boolean,
    insteadOf: String?,
    onPick: () -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically) {
    BracketAction(label, if (here) Palette.green else Palette.accent, onClick = onPick)
    if (!here && insteadOf != null) {
        BasicText(
            stringResource(R.string.store_panel_instead, insteadOf),
            Modifier.weight(1f),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WallpaperPlaceDialog(
    engine: WidgetEngine,
    themes: ThemeStore,
    chooser: WallpaperChooser,
    name: String,
    file: String,
    onDone: () -> Unit,
) = PlaceDialog(stringResource(R.string.store_wallpaper_place_title, name), onDone) {
    val shown = themes.wallpaperShown
    val here = themes.placesShowing(file)
    for (place in WallpaperPlace.entries) {
        val both = place == WallpaperPlace.Home && themes.lockFollowsHome && WallpaperPlace.Lock in shown
        val now =
            when (val pick = themes.wallpaperOn(place)) {
                is WallpaperPick.Animated -> engine.wallpapers().firstOrNull { it.file.name == pick.file }?.name ?: pick.file.removeSuffix(".owl")
                is WallpaperPick.Image -> stringResource(R.string.style_wallpaper_image)
            }
        PlaceChoice(stringResource(if (both) R.string.store_wallpaper_both else placeName(place)), place in here, now.takeIf { place in shown }) {
            chooser.choose(place, WallpaperPick.Animated(file))
            onDone()
        }
    }
}

@Composable
private fun PanelGestureDialog(
    engine: WidgetEngine,
    gestures: Gestures,
    name: String,
    file: String,
    onDone: () -> Unit,
) = PlaceDialog(stringResource(R.string.store_panel_gesture_title, name), onDone) {
    for ((label, choice) in gestureChoices(gestures)) {
        val now = choice.get()
        PlaceChoice(label, now == file, gestureChoiceLabel(engine, gestures, now)) {
            choice.set(file)
            onDone()
        }
    }
}

@Composable
private fun StoreSwitch(
    kind: OwlKind,
    onSwitch: (OwlKind) -> Unit,
) {
    Row(
        Modifier.bleed(PanelPadding).horizontalScroll(rememberScrollState()).padding(horizontal = PanelPadding).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (shelf in SHELVES) {
            Chip(stringResource(if (shelf == OwlKind.Wallpaper) R.string.store_chip_wallpapers else kindPlural(shelf)), selected = shelf == kind) { if (shelf != kind) onSwitch(shelf) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class StoreFilter {
    var query by mutableStateOf("")
    var tab by mutableStateOf(ALL)
    val grid = LazyGridState(prefetchStrategy = LazyGridPrefetchStrategy())
}

private class Shelf(
    market: Market,
    faces: Market?,
    filter: StoreFilter,
) {
    val installedKeys by derivedStateOf { listed(market, faces).filter { it.market.installedVersion(it.e) != null }.mapTo(HashSet()) { it.key } }
    val updates by derivedStateOf { listed(market, faces).count { it.market.hasUpdate(it.e) } }
    val shown by derivedStateOf { shownEntries(market, faces, filter) { it.key in installedKeys } }
    val first by derivedStateOf { shown.firstOrNull() }
}

private data class Listed(
    val market: Market,
    val e: CatalogEntry,
) {
    val key get() = "${market.kind}:${e.id}"

    val installed get() = market.installedVersion(e) != null

    val canInstall get() = e.supported && !installed

    val isDrawer get() = market.kind == OwlKind.Panel && e.category == "drawer"
}

private fun companionsOf(
    engine: WidgetEngine,
    e: CatalogEntry,
) = e.goesWith.mapNotNull { c -> engine.market(c.kind).let { m -> m.entries.firstOrNull { it.id == c.id }?.let { Listed(m, it) } } }

@Composable
private fun StoreList(
    engine: WidgetEngine,
    market: Market,
    faces: Market?,
    agents: List<Agent>,
    page: Int,
    theme: String?,
    filter: StoreFilter,
    shelf: Shelf,
    ratingsOf: (Listed) -> Map<String, Double>,
    selected: String?,
    modifier: Modifier,
    onOpen: (Listed) -> Unit,
    onDismiss: () -> Unit,
    onOpenApp: (String) -> Unit,
) {
    val apps = market.kind == OwlKind.App
    val noun = stringResource(kindPlural(market.kind))
    val starsOf = { l: Listed -> StoreRating.average(ratingsOf(l).values) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier) {
        val all = listed(market, faces)
        val installedKeys = shelf.installedKeys
        val updates = shelf.updates
        val installed = all.filter { it.key in installedKeys }
        val tabs =
            buildList {
                add(ALL to if (apps) market.entries.size - installed.size else market.entries.size)
                add(NEW to all.count { it.e.new })
                if (faces != null) add(FULL_SCREEN to faces.entries.size)
                // Categories the store added after this launcher was built get a tab too.
                val known = { c: String -> Catalog.CATEGORIES.indexOf(c).takeIf { it >= 0 } ?: Int.MAX_VALUE }
                market.entries.mapNotNull { it.category }.filter { it != OTHER }.groupingBy { it }.eachCount().entries
                    .sortedWith(compareBy({ -it.value }, { known(it.key) }, { it.key }))
                    .forEach { (c, n) -> add(c to n) }
                market.entries.count { it.category == null }.takeIf { it > 0 }?.let { add(OTHER to it) }
                add(INSTALLED to installed.size)
            }
        val q = filter.query.trim().lowercase()
        val featuring = apps && filter.tab == ALL && q.isEmpty()
        val notInstalled = { l: Listed -> l.key !in installedKeys }
        val featured = if (featuring) all.filter { it.e.supported && notInstalled(it) }.take(FEATURED) else emptyList()
        val shown = shelf.shown.filter { !featuring || notInstalled(it) } - featured.toSet()
        val loading = market.loading || faces?.loading == true
        val error = market.error ?: faces?.error

        SearchField(filter.query, { filter.query = it }, onGo = { keyboard?.hide() }, placeholder = stringResource(R.string.store_search, all.size, noun))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.bleed(PanelPadding).horizontalScroll(rememberScrollState()).padding(horizontal = PanelPadding), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((name, n) in tabs) {
                val label = if (name == INSTALLED && updates > 0) stringResource(R.string.store_tab_updates, tabName(name), n, updates) else stringResource(R.string.store_tab, tabName(name), n)
                Chip(label, selected = filter.tab == name, highlight = name == FULL_SCREEN) { filter.tab = name }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (apps) AppRowMinWidth else 150.dp),
            modifier = Modifier.fillMaxSize(),
            state = filter.grid,
            contentPadding = LocalPanelScrollEnd.current,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (market.kind == OwlKind.Widget && filter.tab == ALL && q.isEmpty()) {
                item(key = "builtin", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Caption(stringResource(R.string.store_builtin))
                        Row(
                            Modifier.bleed(PanelPadding).horizontalScroll(rememberScrollState()).padding(horizontal = PanelPadding),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BuiltInEntry(stringResource(R.string.store_terminal), stringResource(R.string.store_terminal_details), added = false, page = page) {
                                scope.launch {
                                    engine.addTerminalWidget(page)
                                    onDismiss()
                                }
                            }
                            for (agent in agents) {
                                key(agent.bin) {
                                    BuiltInEntry(
                                        agent.name,
                                        stringResource(R.string.store_agent_details, agent.command),
                                        added = engine.hasAgentWidget(agent),
                                        page = page,
                                    ) {
                                        scope.launch {
                                            engine.addAgentWidget(agent, page)
                                            onDismiss()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // A lazy grid keeps its first item in view: without the row there while the catalog loads, that would be
            // the caption below, with the row scrolled away above it once it came.
            if (featuring) {
                item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
                    if (featured.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Caption(stringResource(R.string.store_featured))
                        LazyRow(Modifier.bleed(PanelPadding), contentPadding = PaddingValues(horizontal = PanelPadding), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(featured, key = { it.key }) { l -> FeaturedCard(l.market, l.e, theme, engine.linux, starsOf(l), selected = l.key == selected) { onOpen(l) } }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            item(key = "catalog", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Caption(stringResource(R.string.store_reviewed, noun, Market.REPO))
                    when {
                        loading && all.isEmpty() -> BasicText(stringResource(R.string.store_loading), style = Mono.copy(color = Palette.muted))
                        error != null && all.isEmpty() -> BasicText(error.resolve(), style = Mono.copy(color = Palette.red))
                        all.isEmpty() -> BasicText(stringResource(R.string.store_empty, noun), style = Mono.copy(color = Palette.muted))
                        shown.isEmpty() && q.isEmpty() && filter.tab == NEW -> BasicText(stringResource(R.string.store_no_new, noun), style = Mono.copy(color = Palette.muted))
                        shown.isEmpty() && q.isEmpty() && filter.tab == INSTALLED -> BasicText(stringResource(R.string.store_none_installed, noun), style = Mono.copy(color = Palette.muted))
                        shown.isEmpty() && q.isEmpty() && filter.tab == FULL_SCREEN ->
                            faces?.error?.let { BasicText(it.resolve(), style = Mono.copy(color = Palette.red)) }
                                ?: BasicText(stringResource(R.string.store_loading), style = Mono.copy(color = Palette.muted))
                        shown.isEmpty() && q.isNotEmpty() -> BasicText(stringResource(R.string.store_no_match, filter.query.trim()), style = Mono.copy(color = Palette.muted))
                    }
                }
            }
            items(shown, key = { it.key }) { l ->
                if (apps) {
                    AppRow(l.market, l.e, engine.linux, starsOf(l), selected = l.key == selected, onOpen = { onOpen(l) }, onOpenApp = onOpenApp)
                } else if (filter.tab == FULL_SCREEN || market.kind == OwlKind.Panel || market.kind == OwlKind.Wallpaper) {
                    FullScreenCard(l.market, l.e, theme, engine.linux, starsOf(l), selected = l.key == selected) { onOpen(l) }
                } else {
                    Card(l.market, l.e, theme, engine.linux, starsOf(l), selected = l.key == selected) { onOpen(l) }
                }
            }
        }
    }
}

private fun listed(
    market: Market,
    faces: Market?,
): List<Listed> = market.entries.map { Listed(market, it) } + faces?.let { f -> f.entries.map { Listed(f, it) } }.orEmpty()

internal fun searchMatches(query: String, text: String): Boolean = words(query) in words(text)

private fun words(s: String): String = s.lowercase().replace('-', ' ').replace('_', ' ')

private fun shownEntries(
    market: Market,
    faces: Market?,
    filter: StoreFilter,
    isInstalled: (Listed) -> Boolean,
): List<Listed> {
    val q = filter.query.trim().lowercase()
    // The store repo sets the catalog's order in order.txt.
    return listed(market, faces)
        .filter { l ->
            val (m, e) = l
            when (filter.tab) {
                ALL -> m === market || q.isNotEmpty()
                NEW -> e.new
                INSTALLED -> isInstalled(l)
                FULL_SCREEN -> m === faces
                OTHER -> m === market && e.category == null
                else -> m === market && e.category == filter.tab
            }
        }.filter { (_, e) -> q.isEmpty() || listOf(e.name, e.description, e.author, e.category.orEmpty()).any { searchMatches(q, it) } }
        .let { l -> if (filter.tab == NEW) l.sortedByDescending { it.e.added } else l }
}

private const val ALL = "all"
private const val NEW = "new"
private const val FULL_SCREEN = "full screen"
private const val OTHER = "other"
private const val INSTALLED = "installed"

@Composable
private fun tabName(tab: String) =
    when (tab) {
        ALL -> stringResource(R.string.store_tab_all)
        NEW -> stringResource(R.string.store_tab_new)
        OTHER -> stringResource(R.string.store_category_other)
        INSTALLED -> stringResource(R.string.store_tab_installed)
        FULL_SCREEN -> stringResource(R.string.store_full_screen)
        else -> tab
    }

@StringRes
private fun kindPlural(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widgets
        OwlKind.Face -> R.string.store_kind_faces
        OwlKind.App -> R.string.store_kind_apps
        OwlKind.Panel -> R.string.store_kind_panels
        OwlKind.Keybar -> R.string.store_kind_keybars
        OwlKind.Strip -> R.string.store_kind_strips
        OwlKind.Wallpaper -> R.string.store_kind_wallpapers
    }

@StringRes
internal fun kindName(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widget
        OwlKind.Face -> R.string.store_kind_face
        OwlKind.App -> R.string.store_kind_app
        OwlKind.Panel -> R.string.store_kind_panel
        OwlKind.Keybar -> R.string.store_kind_keybar
        OwlKind.Strip -> R.string.store_kind_strip
        OwlKind.Wallpaper -> R.string.store_kind_wallpaper
    }

@StringRes
private fun pickText(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_pick_widget
        OwlKind.Face -> R.string.store_pick_face
        OwlKind.App -> R.string.store_pick_app
        OwlKind.Panel -> R.string.store_pick_panel
        OwlKind.Keybar -> R.string.store_pick_keybar
        OwlKind.Strip -> R.string.store_pick_strip
        OwlKind.Wallpaper -> R.string.store_pick_wallpaper
    }

@Composable
private fun StoreMessage.resolve() = if (arg == null) stringResource(text) else stringResource(text, arg)

private val CardIconSize = 32.dp

private val BuiltInWidth = 180.dp
private val DetailIconSize = 48.dp
private val AppDetailIconSize = 72.dp

private val ScreenHeight = 320.dp

private const val PHONE_RATIO = 0.45f

@Composable
private fun Caption(text: String) = BasicText(text, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        label,
        Modifier
            .then(if (highlight && !selected) Modifier.runningLine(Palette.accent, 14.dp) else Modifier)
            .frame(1.dp, if (selected) Palette.accent else Palette.border, if (selected) Palette.accent.copy(alpha = 0.15f) else Color.Transparent, radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = Mono.copy(color = if (selected) Palette.accent else Palette.foreground, fontSize = TextSize.Small),
    )
}

@Composable
private fun Modifier.runningLine(
    color: Color,
    radius: Dp,
): Modifier {
    val at = rememberInfiniteTransition(label = "running line").animateFloat(0f, 1f, infiniteRepeatable(tween(RUNNING_LINE_MS, easing = LinearEasing)), label = "running line")
    return drawWithCache {
        val w = 1.5.dp.toPx()
        val inner = Size(size.width - w, size.height - w)
        val frame = Path().apply { addOutline(LauncherStyle.shape(radius).createOutline(inner, layoutDirection, this@drawWithCache)) }
        frame.translate(Offset(w / 2, w / 2))
        val measure = PathMeasure().apply { setPath(frame, false) }
        val length = measure.length
        val stroke = Stroke(w)
        val line = Path()
        onDrawWithContent {
            drawContent()
            val start = at.value * length
            val end = start + length / 4
            line.reset()
            measure.getSegment(start, minOf(end, length), line, true)
            if (end > length) measure.getSegment(0f, end - length, line, true)
            drawPath(line, color, style = stroke)
        }
    }
}

private const val RUNNING_LINE_MS = 2400

@Composable
private fun BuiltInEntry(
    name: String,
    details: String,
    added: Boolean,
    page: Int,
    onAdd: () -> Unit,
) {
    Column(
        Modifier
            .width(BuiltInWidth)
            .frame(1.dp, Palette.border, radius = 12.dp)
            .clickable(enabled = !added, onClick = onAdd)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val small = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)
        BasicText(name, style = Mono.copy(fontSize = TextSize.Body), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(details, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (added) {
            BasicText(stringResource(R.string.store_on_home), style = small.copy(color = Palette.green), maxLines = 1)
        } else {
            BasicText(stringResource(R.string.store_tap_to_add, page), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun rememberPreview(
    market: Market,
    e: CatalogEntry,
    theme: String?,
): ImageBitmap? {
    val preview by produceState<ImageBitmap?>(null, e.previewFor(theme)) { value = market.preview(e, theme) }
    return preview
}

@Composable
private fun rememberIcon(
    market: Market,
    e: CatalogEntry,
    size: Dp,
): ImageBitmap? {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val accent = Palette.accent.toArgb()
    val icon by produceState<ImageBitmap?>(null, e.icon, e.iconFile, px, accent) { value = market.icon(e, px, accent) }
    return icon
}

@Composable
private fun rememberCardPreview(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    portrait: Float? = null,
    width: Dp = CardPreviewWidth,
): ImageBitmap? {
    val density = LocalDensity.current
    val w = with(density) { width.roundToPx() }
    val (h, top) =
        when {
            portrait != null -> (w * portrait).toInt() to portrait
            else -> with(density) { CardPreviewHeight.roundToPx() } to (if (market.kind == OwlKind.Widget) null else CardPreviewHeight / CardPreviewMinWidth)
        }
    val preview by produceState<ImageBitmap?>(null, e.previewFor(theme), w, h) { value = market.thumbnail(e, theme, w, h, top) }
    return preview
}

private val CardPreviewHeight = 104.dp
private val CardPreviewMinWidth = 150.dp - 16.dp
private val CardPreviewWidth = 150.dp * 2 + 8.dp - 16.dp

@Composable
private fun Card(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme)
    CardFrame(selected, onOpen) {
        Box(Modifier.fillMaxWidth().height(CardPreviewHeight), contentAlignment = Alignment.Center) {
            if (preview != null && market.kind != OwlKind.Widget) {
                Image(preview, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
            } else if (preview != null) {
                Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Box(Modifier.fillMaxSize().background(Palette.surface), contentAlignment = Alignment.Center) {
                    BasicText(e.name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryIcon(market, e, CardIconSize)
            CardLabel(market, e, linux, stars, Modifier.weight(1f))
        }
    }
}

private fun Modifier.card(
    selected: Boolean,
    onOpen: () -> Unit,
) = frame(1.dp, if (selected) Palette.accent else Palette.border, radius = 12.dp).clickable(onClick = onOpen)

@Composable
private fun CardFrame(
    selected: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    padding: Dp = 8.dp,
    gap: Dp = 4.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.card(selected, onOpen).padding(padding), verticalArrangement = Arrangement.spacedBy(gap), content = content)

@Composable
private fun EntryIcon(
    market: Market,
    e: CatalogEntry,
    size: Dp,
) {
    if (e.icon == null && e.iconFile == null) return
    val icon = rememberIcon(market, e, size)
    Box(Modifier.size(size)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
private fun ScreenTop(
    preview: ImageBitmap?,
    name: String,
    top: Float,
) = Box(Modifier.fillMaxWidth().aspectRatio(1 / top).clip(RoundedCornerShape(8.dp)).background(Palette.surface), contentAlignment = Alignment.Center) {
    preview?.let { Image(it, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth) }
        ?: BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
}

@Composable
private fun CardLabel(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    stars: Double?,
    modifier: Modifier = Modifier,
    shape: Boolean = true,
    description: String? = null,
) {
    val (status, color) = cardStatus(market, e, linux, shape)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(e.name, Modifier.weight(1f, fill = false), style = Mono.copy(fontSize = TextSize.Body), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (e.new) NewBadge()
        }
        description?.let { BasicText(it, style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(status, Modifier.weight(1f), style = Mono.copy(color = color, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
            stars?.let { stars ->
                val label = stringResource(R.string.store_ai_stars, starsText(stars))
                BasicText(
                    "${starsText(stars)} ★",
                    Modifier.clearAndSetSemantics { contentDescription = label },
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun starsText(stars: Double) = String.format(Locale.getDefault(), "%.1f", stars)

@Composable
private fun cardStatus(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    shape: Boolean = true,
): Pair<String, Color> {
    val busy = market.busy[e.id]
    return when {
        busy != null -> stringResource(busy) to Palette.accent
        market.hasUpdate(e) -> stringResource(R.string.store_update_available) to Palette.accent
        market.installedVersion(e) != null -> stringResource(R.string.store_installed) to Palette.green
        !e.supported -> stringResource(R.string.store_needs_newer) to Palette.red
        !linux && e.needsLinux -> stringResource(R.string.store_needs_linux) to Palette.muted
        else -> "${category(e)}${if (shape) shapeText(market, e) else pagesText(e)}" to Palette.muted
    }
}

@Composable
private fun FullScreenCard(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme, portrait = FullScreenPreviewTop)
    CardFrame(selected, onOpen) {
        ScreenTop(preview, e.name, FullScreenPreviewTop)
        CardLabel(market, e, linux, stars, shape = false)
    }
}

private const val FullScreenPreviewTop = 2f

private const val FEATURED = 5

private val FeaturedWidth = 168.dp
private const val FeaturedTop = 1.7f

private val AppRowMinWidth = 320.dp
private val AppRowIconSize = 56.dp

@Composable
private fun FeaturedCard(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme, portrait = FeaturedTop, width = FeaturedWidth)
    CardFrame(selected, onOpen, Modifier.width(FeaturedWidth), padding = 6.dp, gap = 6.dp) {
        ScreenTop(preview, e.name, FeaturedTop)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryIcon(market, e, CardIconSize)
            CardLabel(market, e, linux, stars, Modifier.weight(1f), shape = false)
        }
    }
}

@Composable
private fun AppRow(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
    onOpenApp: (String) -> Unit,
) = Row(
    Modifier.fillMaxWidth().card(selected, onOpen).padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    EntryIcon(market, e, AppRowIconSize)
    CardLabel(market, e, linux, stars, Modifier.weight(1f), shape = false, description = e.description)
    val installed = market.installedVersion(e)
    if (installed != null && market.busy[e.id] == null && !market.hasUpdate(e) && (linux || !e.needsLinux)) {
        BracketAction(stringResource(R.string.store_open), Palette.accent) { onOpenApp(installed.file) }
    }
}

@Composable
private fun NewBadge() =
    BasicText(
        stringResource(R.string.store_badge_new),
        Modifier.frame(1.dp, Palette.accent, Palette.accent.copy(alpha = 0.15f), radius = 6.dp).padding(horizontal = 5.dp, vertical = 1.dp),
        style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
    )

@Composable
private fun rankingName(id: String) = when (StoreRating.family(id)) {
    StoreRating.CLAUDE -> stringResource(R.string.store_rating_claude)
    StoreRating.GROK -> stringResource(R.string.store_rating_grok)
    else -> id
}

@Composable
private fun AiRating(ratings: Map<String, Double>) {
    val stars = StoreRating.average(ratings.values) ?: return
    var explaining by remember { mutableStateOf(false) }
    val label = stringResource(R.string.store_ai_stars, starsText(stars))
    Box(
        Modifier
            .clickable(onClickLabel = stringResource(R.string.store_ai_rating)) { explaining = true }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { explaining = true; true }
            },
    ) { Stars(stars) }
    if (explaining) {
        DialogFrame({ explaining = false }) {
            BasicText(stringResource(R.string.store_ai_rating), style = Mono.copy(fontSize = TextSize.Title))
            BasicText(stringResource(R.string.store_ai_rating_how), style = Mono.copy(color = Palette.muted))
            BasicText(stringResource(R.string.store_ai_rating_by), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            for ((model, s) in ratings) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BasicText(rankingName(model), Modifier.weight(1f), style = Mono.copy(fontSize = TextSize.Body))
                    Stars(s)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BracketAction(stringResource(R.string.store_ai_rating_close), Palette.accent) { explaining = false }
            }
        }
    }
}

@Composable
private fun Stars(stars: Double) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            for (i in 1..5) {
                val fill = (stars - (i - 1)).coerceIn(0.0, 1.0).toFloat()
                Box {
                    Mark("★", "star", Palette.muted.copy(alpha = 0.4f))
                    if (fill > 0f) {
                        Mark("★", "star", Palette.accent, Modifier.drawWithContent { clipRect(right = size.width * fill) { this@drawWithContent.drawContent() } })
                    }
                }
            }
        }
        BasicText(starsText(stars), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small))
    }

private class Viewed(
    val image: ImageBitmap,
    val whole: (suspend () -> ImageBitmap?)?,
)

@Composable
private fun Screens(
    market: Market,
    preview: ImageBitmap?,
    screens: List<String>,
    onView: (ImageBitmap, (suspend () -> ImageBitmap?)?) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val most = maxWidth * 0.8f
    val shotHeight = with(LocalDensity.current) { ScreenHeight.roundToPx() }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val placeholder = preview?.let { it.width.toFloat() / it.height } ?: PHONE_RATIO
        item(key = "preview") { Shot(preview, most, placeholder) { onView(it, null) } }
        items(screens, key = { it }) { path ->
            val img by produceState(market.decodedImage(path, shotHeight), path, shotHeight) { if (value == null) value = market.image(path, shotHeight) }
            Shot(img, most, placeholder) { onView(it) { market.image(path) } }
        }
    }
}

@Composable
private fun Shot(
    image: ImageBitmap?,
    most: Dp,
    placeholder: Float,
    onView: (ImageBitmap) -> Unit,
) {
    val ratio = image?.let { it.width.toFloat() / it.height } ?: placeholder
    val height = minOf(ScreenHeight, most / ratio)
    Box(
        Modifier.height(height).aspectRatio(ratio).frame(1.dp, Palette.border, radius = 8.dp).clip(RoundedCornerShape(8.dp))
            .background(Palette.surface).clickable(enabled = image != null) { image?.let(onView) },
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

@Composable
private fun Detail(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    page: Int,
    message: StoreMessage?,
    ratings: Map<String, Double>,
    modifier: Modifier,
    onView: (ImageBitmap, (suspend () -> ImageBitmap?)?) -> Unit,
    onOpen: () -> Unit,
    placement: Placement?,
    onPlace: () -> Unit,
    companions: List<Listed>,
    skipped: Set<String>,
    drawerOpens: String?,
    onSkip: (Listed) -> Unit,
    onInstallCompanion: (Listed) -> Unit,
    onInstall: () -> Unit,
    onAddPages: () -> Unit,
    onRemove: () -> Unit,
) = key(e.id) {
    val installed = market.installedVersion(e)
    val update = market.hasUpdate(e)
    val preview = rememberPreview(market, e, theme)
    val busy = market.busy[e.id]
    val along = companions.filter { it.canInstall && it.key !in skipped }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalPanelScrollEnd.current), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val appPage = market.kind == OwlKind.App
        val screens = e.screensFor(theme)
        val shots = @Composable {
            if (screens.isNotEmpty()) {
                Screens(market, preview, screens, onView)
            } else {
                preview?.let {
                    val ratio = it.width.toFloat() / it.height
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val tap = if (market.kind == OwlKind.Widget) Modifier else Modifier.clickable { onView(it, null) }
                        Image(it, null, Modifier.widthIn(max = ScreenHeight * ratio).fillMaxWidth().aspectRatio(ratio).then(tap), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
        if (!appPage) {
            shots()
            Spacer(Modifier.height(4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (appPage) 14.dp else 10.dp)) {
            EntryIcon(market, e, if (appPage) AppDetailIconSize else DetailIconSize)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(e.name, Modifier.weight(1f, fill = false), style = Mono.copy(fontSize = TextSize.Title))
                    if (e.new) NewBadge()
                }
                BasicText("${category(e)} · ${e.author} · v${e.version} · ${e.license}${shapeText(market, e)}", style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                AiRating(ratings)
            }
        }
        if (!appPage) {
            BasicText(e.description, style = Mono.copy(fontSize = TextSize.Body))
            Spacer(Modifier.height(4.dp))
        }
        if (companions.isNotEmpty()) {
            GoesWith(companions, theme, linux, choosing = installed == null && e.supported && busy == null, skipped, drawerOpens, onView, onSkip, onInstallCompanion)
        }
        when {
            busy != null -> BasicText(stringResource(busy), style = Mono.copy(color = Palette.accent))
            !e.supported -> BasicText(stringResource(R.string.store_needs_newer_detail, e.owl), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
            update && market.edited(e) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        stringResource(if (installed?.sha256 == null) R.string.store_may_have_changes else R.string.store_you_changed),
                        style = Mono.copy(color = Palette.red, fontSize = TextSize.Small),
                    )
                    BracketAction(stringResource(R.string.store_update_anyway, installed?.version.toString(), e.version), Palette.accent, Modifier.passesKeys(), onInstall)
                }
            update -> BracketAction(stringResource(R.string.store_update, installed?.version.toString(), e.version), Palette.accent, Modifier.passesKeys(), onInstall)
            installed != null && market.kind == OwlKind.App && (linux || !e.needsLinux) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AddedMark(market.kind, Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    BracketAction(stringResource(R.string.store_open), Palette.accent, Modifier.takesPassedKeys(), onOpen)
                }
            installed != null && market.missingPages(e) > 0 ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AddedMark(market.kind, Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    val n = market.missingPages(e)
                    BracketAction(pluralStringResource(R.plurals.store_add_missing_pages, n, n), Palette.accent, Modifier.passesKeys(), onAddPages)
                }
            installed != null && placement != null ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (placement.on.isEmpty()) AddedMark(market.kind, Modifier.weight(1f, fill = false)) else BasicText(stringResource(placement.shown, placement.on.joinToString(", ")), Modifier.weight(1f, fill = false), style = Mono.copy(color = Palette.green))
                    Spacer(Modifier.width(8.dp))
                    BracketAction(stringResource(placement.pick), Palette.accent, Modifier.takesPassedKeys(), onPlace)
                }
            installed != null -> AddedMark(market.kind)
            else ->
                BracketAction(
                    when {
                        along.size == 1 -> stringResource(R.string.store_install_both)
                        along.isNotEmpty() -> stringResource(R.string.store_install_all, 1 + along.size)
                        market.kind == OwlKind.Widget -> stringResource(R.string.store_add_to_page, page)
                        market.kind == OwlKind.Face -> stringResource(R.string.store_add_as_face)
                        else -> stringResource(R.string.store_install)
                    },
                    Palette.accent,
                    Modifier.passesKeys(),
                    onInstall,
                )
        }
        if (installed != null && busy == null) {
            var confirming by remember { mutableStateOf(false) }
            val app = market.kind == OwlKind.App
            val word = stringResource(if (app) R.string.store_uninstall else R.string.store_remove)
            BracketAction(word, Palette.red) { confirming = true }
            if (confirming) {
                ConfirmDialog(
                    stringResource(if (app) R.string.store_uninstall_confirm else R.string.store_remove_confirm, e.name),
                    if (installed.pages.isEmpty()) {
                        stringResource(R.string.store_remove_file)
                    } else {
                        stringResource(R.string.store_remove_files)
                    },
                    word,
                    onDismiss = { confirming = false },
                ) {
                    confirming = false
                    onRemove()
                }
            }
        }
        message?.let { BasicText(it.resolve(), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small)) }
        if (!linux && e.needsLinux) NeedsLinuxNote(market.kind == OwlKind.App)
        if (market.kind == OwlKind.Wallpaper && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Caption(stringResource(R.string.store_wallpaper_needs_android_13))
        if (appPage) {
            Spacer(Modifier.height(6.dp))
            shots()
            Spacer(Modifier.height(4.dp))
            BasicText(e.description, style = Mono.copy(fontSize = TextSize.Body))
        }

        Spacer(Modifier.height(4.dp))
        InstallDisclosure(e.requires, e.commands) {
            if (market.changedSinceApproval(e)) {
                BasicText(stringResource(R.string.store_changed_since_approval), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
            }
        }
        for (c in along) {
            Spacer(Modifier.height(4.dp))
            BasicText("${c.e.name} · ${category(c.e)}", style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small))
            InstallDisclosure(c.e.requires, c.e.commands)
        }
    }
}

@Composable
private fun GoesWith(
    companions: List<Listed>,
    theme: String?,
    linux: Boolean,
    choosing: Boolean,
    skipped: Set<String>,
    drawerOpens: String?,
    onView: (ImageBitmap, (suspend () -> ImageBitmap?)?) -> Unit,
    onSkip: (Listed) -> Unit,
    onInstall: (Listed) -> Unit,
) = Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    BasicText(stringResource(R.string.store_goes_with), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    for (c in companions) {
        val picking = choosing && c.canInstall
        val on = c.key !in skipped
        val preview = rememberPreview(c.market, c.e, theme)
        val toggle = if (picking) Modifier.toggleable(on, role = Role.Checkbox) { onSkip(c) } else Modifier
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            preview?.let {
                Image(it, null, Modifier.height(72.dp).widthIn(max = 72.dp).clip(RoundedCornerShape(6.dp)).clickable { onView(it, null) }, contentScale = ContentScale.Fit)
            }
            Row(Modifier.weight(1f).then(toggle).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (picking) BasicText(if (on) "[x] " else "[ ] ", style = Mono.copy(color = if (on) Palette.accent else Palette.muted))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText("${c.e.name} · ${category(c.e)}", style = Mono.copy(fontSize = TextSize.Body))
                    val status = c.market.busy[c.e.id]
                    when {
                        status != null -> BasicText(stringResource(status), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small))
                        c.installed -> AddedMark(c.market.kind)
                        !c.e.supported -> BasicText(stringResource(R.string.store_needs_newer_detail, c.e.owl), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
                        drawerOpens != null && c.isDrawer -> BasicText(drawerOpens, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                    }
                    if (!linux && c.e.needsLinux) NeedsLinuxNote(c.market.kind == OwlKind.App)
                }
            }
            if (!choosing && c.canInstall && c.market.busy[c.e.id] == null) {
                BracketAction(stringResource(R.string.store_install), Palette.accent) { onInstall(c) }
            }
        }
    }
}

@Composable
private fun shapeText(
    market: Market,
    e: CatalogEntry,
) = e.size?.let { " · ${it.first}x${it.second}" } ?: ((if (market.kind == OwlKind.Face) " · " + stringResource(R.string.store_full_screen) else "") + pagesText(e))

@Composable
private fun pagesText(e: CatalogEntry) = if (e.pages.isEmpty()) "" else " · " + pluralStringResource(R.plurals.store_pages, 1 + e.pages.size, 1 + e.pages.size)

@Composable
private fun category(e: CatalogEntry) = e.category ?: stringResource(R.string.store_category_other)

@Composable
internal fun AddedMark(
    kind: OwlKind,
    modifier: Modifier = Modifier,
) =
    BasicText(
        when (kind) {
            OwlKind.Widget -> stringResource(R.string.store_added_widget)
            OwlKind.Face -> stringResource(R.string.store_added_face)
            OwlKind.App -> stringResource(R.string.store_added_app)
            OwlKind.Panel -> stringResource(R.string.store_added_panel)
            OwlKind.Wallpaper -> stringResource(R.string.store_added_wallpaper)
            OwlKind.Keybar, OwlKind.Strip -> stringResource(R.string.store_added_keybar)
        },
        modifier,
        style = Mono.copy(color = Palette.green),
    )

@Composable
internal fun NeedsLinuxNote(app: Boolean) =
    BasicText(
        if (app) {
            stringResource(R.string.store_needs_linux_app)
        } else {
            stringResource(R.string.store_needs_linux_widget)
        },
        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
    )

@Composable
internal fun InstallDisclosure(
    requires: Map<String, List<String>>,
    commands: List<String>,
    notice: @Composable () -> Unit = {},
) {
    val packages = requires.entries.joinToString("; ") { (m, l) -> "$m: ${l.joinToString(", ")}" }.ifEmpty { stringResource(R.string.store_packages_none) }
    Column(Modifier.keyScrolled(around = true), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(stringResource(R.string.store_installs_packages, packages), style = Mono.copy(fontSize = TextSize.Small))
        notice()
        BasicText(stringResource(if (commands.isEmpty()) R.string.store_runs_no_commands else R.string.store_runs_commands), style = Mono.copy(fontSize = TextSize.Small))
    }
    for (c in commands) CodeBlock(c.trimEnd())
}
