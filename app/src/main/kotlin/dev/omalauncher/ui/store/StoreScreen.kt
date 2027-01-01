package dev.omalauncher.ui.store

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.linux.Agent
import dev.omalauncher.widgets.StoreMessage
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.StoreLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import dev.omalauncher.ui.ImageViewer
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.LocalPanelScrollEnd
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.CatalogTheme
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.ThemeStore
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.RefreshButton
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.bleed
import dev.omalauncher.ui.home.Gestures
import dev.omalauncher.ui.settings.rememberWallpaperChooser

enum class StoreTab(
    internal val kind: OwlKind?,
    @StringRes internal val chip: Int,
) {
    Widgets(OwlKind.Widget, R.string.store_kind_widgets),
    Apps(OwlKind.App, R.string.store_kind_apps),
    Panels(OwlKind.Panel, R.string.store_kind_panels),
    Wallpapers(OwlKind.Wallpaper, R.string.store_chip_wallpapers),
    Themes(null, R.string.store_chip_themes),
}

internal val WideStore = 720.dp

internal fun storePaneWidth(width: Dp) = (width * 0.42f).coerceIn(340.dp, 520.dp)

@Composable
fun StoreScreen(
    engine: WidgetEngine,
    agents: List<Agent>,
    page: Int,
    themes: ThemeStore,
    gestures: Gestures,
    onDismiss: () -> Unit,
    onOpenApp: (String) -> Unit,
    initialTab: StoreTab = StoreTab.Widgets,
    fullScreen: Boolean = false,
    link: StoreLink? = null,
) {
    var arrival by remember { mutableStateOf(link) }
    var tab by remember { mutableStateOf(link?.let(::tabOf) ?: initialTab) }
    val scope = rememberCoroutineScope()
    val chooser = rememberWallpaperChooser(themes)
    val placings = remember { mutableStateOf<List<Placing>>(emptyList()) }
    var placing by placings
    val filters =
        remember {
            OwlKind.entries.associateWith { StoreFilter() }.also { if (fullScreen) it.getValue(OwlKind.Widget).tab = FULL_SCREEN }
        }
    val themeFilter = remember { ThemeFilter() }
    var themeAuthor by remember { mutableStateOf<String?>(null) }
    val switchScroll = rememberScrollState(if (initialTab == StoreTab.Themes) Int.MAX_VALUE else 0)
    val switch = @Composable {
        StoreSwitch(tab, switchScroll) {
            arrival = null
            tab = it
        }
    }
    val shelf = @Composable { kind: OwlKind, shelfLink: StoreLink?, onLeaveAuthor: () -> Unit ->
        WidgetShelf(engine, agents, page, kind, shelfLink, filters.getValue(kind), themes, gestures, scope, placings, switch, onDismiss, onOpenApp, onLeaveAuthor)
    }
    LaunchedEffect(tab) { if (tab == StoreTab.Themes) themes.catalog.refresh() }
    val kind = tab.kind
    val maker = themeAuthor
    when {
        kind != null -> key(kind) { shelf(kind, arrival) {} }
        maker != null -> key(maker) { shelf(OwlKind.Widget, StoreLink.Author(maker)) { themeAuthor = null } }
        else -> ThemeShelf(themes, themeFilter, scope, switch, onDismiss) { themeAuthor = it }
    }
    placing.firstOrNull()?.let { p ->
        val next = { placing = placing.drop(1) }
        when {
            p.kind == OwlKind.Panel -> PanelGestureDialog(engine, gestures, p.name, p.file, next)
            p.kind == OwlKind.Wallpaper -> WallpaperPlaceDialog(engine, themes, chooser, p.name, p.file, next)
        }
    }
}

@Composable
private fun WidgetShelf(
    engine: WidgetEngine,
    agents: List<Agent>,
    page: Int,
    kind: OwlKind,
    link: StoreLink?,
    filter: StoreFilter,
    themes: ThemeStore,
    gestures: Gestures,
    scope: CoroutineScope,
    placings: MutableState<List<Placing>>,
    switch: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onOpenApp: (String) -> Unit,
    onLeaveAuthor: () -> Unit,
) {
    val theme = themes.picked
    val market = engine.market(kind)
    val faces = engine.faceMarket.takeIf { kind == OwlKind.Widget }
    val shelves = listOfNotNull(market, faces)
    val nav = remember { StoreNav(link) }
    val author = nav.author
    val listedMarkets = if (author != null) engine.markets else shelves
    val ratings = remember(listedMarkets.map { it.entries }) { listedMarkets.associate { it.kind to StoreRating.byEntry(it.entries) } }
    val ratingsOf = { l: Listed -> ratings[l.market.kind]?.get(l.e.id).orEmpty() }
    val authored = author?.let { entriesBy(it, listedMarkets) }
    val catalog = themes.catalog
    val authorThemes = author?.let { themesBy(it, catalog.entries) }.orEmpty()
    val installedFrom = rememberInstalledFrom(themes)
    val authorGrid = remember(author) { LazyGridState() }
    var message by remember { mutableStateOf<StoreMessage?>(null) }
    var viewing by remember { mutableStateOf<Viewed?>(null) }
    var placing by placings
    val shelf = remember(market, faces, filter) { Shelf(market, faces, filter) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val notInStore = { name: String -> Toast.makeText(context, resources.getString(R.string.store_not_in_store, name), Toast.LENGTH_LONG).show() }
    LaunchedEffect(kind) {
        for (m in shelves) {
            launch {
                m.refresh()
                snapshotFlow { m.loading }.first { !it }
                if (m.error == null) nav.closeMissing(m.kind, m.entries.mapTo(HashSet()) { it.id })?.let(notInStore)
            }
        }
    }
    LaunchedEffect(author) {
        if (author == null) return@LaunchedEffect
        coroutineScope {
            for (m in engine.markets) launch { m.refreshIfStale() }
            if (catalog.entries.isEmpty()) launch { catalog.refresh() }
        }
        snapshotFlow { catalog.loading || engine.markets.any { it.loading } }.first { !it }
        val complete = catalog.error == null && engine.markets.all { it.error == null }
        if (complete && entriesBy(author, engine.markets).isEmpty() && themesBy(author, catalog.entries).isEmpty()) {
            notInStore(author)
            nav.leaveAuthor()
            onLeaveAuthor()
        }
    }
    val detail = nav.open?.let { (k, id) -> listedMarkets.firstOrNull { it.kind == k }?.let { m -> m.entries.firstOrNull { it.id == id }?.let { Listed(m, it) } } }
    val openTheme = nav.theme?.let { key -> authorThemes.firstOrNull { it.key == key } }
    BoxWithConstraints {
        engine.market.drawings?.let { StoreDrawer(it) { filter.grid.isScrollInProgress } }
        val wide = maxWidth - (PanelGap + PanelPadding) * 2 >= WideStore
        val alone = detail?.takeIf { !wide }
        val themeAlone = openTheme != null && !wide
        val back = {
            nav.back(wide)
            message = null
            if (author != null && nav.author == null) onLeaveAuthor()
        }
        val canGoBack = nav.canGoBack(wide)
        BackHandler(enabled = canGoBack, onBack = back)
        OverlayPanel(
            alone?.e?.name ?: author ?: stringResource(storeTitle(kind)),
            onDismiss,
            onBack = if (canGoBack) back else LocalPanelBack.current,
            scrollsUnderBars = !themeAlone,
            actions = {
                if (alone == null && !themeAlone) {
                    if (author != null) ShareButton(author, StoreLink.Author(author))
                    RefreshButton(listedMarkets.any { it.loading }) {
                        for (m in listedMarkets) scope.launch { m.refresh() }
                        if (author != null) scope.launch { catalog.refresh() }
                    }
                }
            },
        ) {
            BoxWithConstraints {
                val paneWidth = storePaneWidth(maxWidth)
                val picked = if (wide) detail ?: (if (authored != null) authored.firstOrNull() else shelf.first) else detail
                val pickedTheme = openTheme ?: authorThemes.firstOrNull().takeIf { wide && picked == null }
                val select = { l: Listed ->
                    nav.openEntry(l.ref)
                    message = null
                }
                val showTheme = @Composable { t: CatalogTheme, modifier: Modifier ->
                    ThemePane(themes, t, installedFrom[t.key], scope, modifier, onPick = { nav.openTheme(t.key) }, onAuthor = { if (!wide) back() })
                }
                val showDetail = @Composable { l: Listed, modifier: Modifier ->
                    val (market, e) = l
                    val pick = { nav.openEntry(l.ref) }
                    val companions = companionsOf(engine, e)
                    var skipped by remember(l.key) { mutableStateOf(emptySet<String>()) }
                    LaunchedEffect(l.key) { for (m in e.goesWith.map { engine.market(it.kind) }.distinct()) launch { m.refreshIfStale() } }
                    suspend fun installCompanion(c: Listed): StoreMessage? {
                        c.market.install(c.e, page)?.let { return it }
                        val file = c.market.installedVersion(c.e)?.file ?: return null
                        if (c.isDrawer) gestures.swipeUp = file else if (c.market.kind in PLACED) placing += Placing(c.market.kind, c.e.name, file)
                        return null
                    }
                    Detail(
                        engine = engine,
                        market = market,
                        e = e,
                        theme = theme,
                        linux = engine.linux,
                        page = page,
                        message = message,
                        ratings = ratingsOf(l),
                        modifier = modifier,
                        viewing = viewing != null,
                        onAuthor = {
                            nav.openAuthor(e.author, l.ref, wide)
                            message = null
                        },
                        onView = { image, whole -> viewing = Viewed(image, whole) },
                        onOpen = { market.installedVersion(e)?.let { onOpenApp(it.file) } },
                        placement = market.installedVersion(e)?.let { placement(market.kind, it.file, gestures, themes) },
                        onPlace = { market.installedVersion(e)?.let { placing = listOf(Placing(market.kind, e.name, it.file)) } },
                        companions = companions,
                        skipped = skipped,
                        drawerOpens = swipeUpText(engine, gestures),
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
                            if (market.kind == OwlKind.Panel && file != null) gestures.forget(file)
                            if (market.kind == OwlKind.Wallpaper && file != null) themes.forgetWallpaper(file)
                        },
                    )
                }
                val list = @Composable { modifier: Modifier ->
                    val selected = if (wide) pickedTheme?.let { "theme:${it.key}" } ?: picked?.key else null
                    if (authored != null) {
                        AuthorEntries(
                            listedMarkets,
                            authored,
                            themes,
                            authorThemes,
                            installedFrom,
                            authorGrid,
                            theme,
                            engine.linux,
                            ratingsOf,
                            selected,
                            modifier,
                            onOpen = select,
                            onOpenTheme = { nav.openTheme(it.key) },
                            onOpenApp,
                        )
                    } else {
                        Column(modifier) {
                            switch()
                            StoreList(engine, market, faces, agents, page, theme, filter, shelf, ratingsOf, selected, Modifier.weight(1f), select, onDismiss, onOpenApp)
                        }
                    }
                }
                when {
                    wide ->
                        Row {
                            list(Modifier.weight(1f))
                            Box(Modifier.padding(horizontal = 12.dp).width(1.dp).fillMaxHeight().background(Palette.border))
                            val pane = Modifier.width(paneWidth).fillMaxHeight()
                            if (pickedTheme != null) {
                                showTheme(pickedTheme, pane.padding(LocalPanelScrollEnd.current))
                            } else if (picked != null) {
                                showDetail(picked, pane)
                            } else {
                                Box(pane, contentAlignment = Alignment.Center) {
                                    BasicText(stringResource(pickText(kind)), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                                }
                            }
                        }
                    openTheme != null -> showTheme(openTheme, Modifier)
                    detail != null -> showDetail(detail, Modifier.padding(top = 8.dp).widthIn(max = ReadingWidth).align(Alignment.TopCenter))
                    else -> list(Modifier)
                }
            }
        }
        viewing?.let {
            BackHandler { viewing = null }
            val whole by produceState(it.image, it) { it.whole?.invoke()?.let { b -> value = b } }
            ImageViewer(whole, title = null) { viewing = null }
        }
    }
}

private fun tabOf(link: StoreLink) =
    when (link) {
        is StoreLink.Entry -> StoreTab.entries.firstOrNull { it.kind == link.entry.kind } ?: StoreTab.Widgets
        is StoreLink.Author -> StoreTab.Widgets
    }

@StringRes
private fun storeTitle(kind: OwlKind) =
    when (kind) {
        OwlKind.App -> R.string.store_apps_title
        OwlKind.Panel -> R.string.store_panels_title
        OwlKind.Wallpaper -> R.string.store_wallpapers_title
        else -> R.string.store_widgets_title
    }

@Composable
private fun StoreSwitch(
    tab: StoreTab,
    scroll: ScrollState,
    onSwitch: (StoreTab) -> Unit,
) {
    Row(
        Modifier.bleed(PanelPadding).horizontalScroll(scroll).padding(horizontal = PanelPadding).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (t in StoreTab.entries) {
            Chip(stringResource(t.chip), selected = t == tab) { onSwitch(t) }
        }
    }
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
