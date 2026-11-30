package dev.omalauncher.ui.store

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.contentDescription
import dev.omalauncher.ui.DialogFrame
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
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
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.RefreshButton
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.bleed
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.home.SearchField
import dev.omalauncher.ui.keyScrolled
import dev.omalauncher.ui.passesKeys
import dev.omalauncher.ui.takesPassedKeys

/**
 * The store, with a toggle between widgets and apps. Widgets: built-in terminal tiles (a plain shell,
 * and one per installed coding agent), then reviewed widgets from the marketplace repo as a grid of previews, with search
 * and category tabs (one for the newest, one for full-screen widgets, faces, as portrait screenshots).
 * Apps: the reviewed ones, the same way.
 * Tapping one opens its page, which shows what it installs and runs; from there a widget goes on the current page,
 * a face left of page 1 and an app in the drawer (or any of them updates). An installed app opens from its page too.
 */
@Composable
fun StoreScreen(
    engine: WidgetEngine,
    agents: List<Agent>,
    page: Int,
    /** The Omarchy theme in use, so previews show widgets in its colors. */
    theme: String?,
    onDismiss: () -> Unit,
    /** The kind it opens on: the widget store, or the app store; faces open the widget store on its full screen tab. */
    initialKind: OwlKind = OwlKind.Widget,
    /** Opens the installed app in this file, as the drawer does. */
    onOpenApp: (String) -> Unit = {},
) {
    var kind by remember { mutableStateOf(if (initialKind == OwlKind.Face) OwlKind.Widget else initialKind) }
    val market = engine.market(kind)
    // Faces are full-screen widgets: they show among the widgets, from their own catalog.
    val faces = engine.faceMarket.takeIf { kind == OwlKind.Widget }
    val shelves = listOfNotNull(market, faces)
    // Each entry's stars from every model that rated it, each catalog placed among its own; the store shows their average.
    val marketRatings = remember(market.entries) { StoreRating.byEntry(market.entries) }
    val faceRatings = remember(faces?.entries) { faces?.let { StoreRating.byEntry(it.entries) }.orEmpty() }
    val ratingsOf = { l: Listed -> (if (l.market === faces) faceRatings else marketRatings)[l.e.id].orEmpty() }
    val scope = rememberCoroutineScope()
    // The kind and id of the entry whose page shows.
    var open by remember { mutableStateOf<Pair<OwlKind, String>?>(null) }
    var message by remember { mutableStateOf<StoreMessage?>(null) }
    var viewing by remember { mutableStateOf<ImageBitmap?>(null) }
    // Each kind keeps its search, tab and scroll while the other shows.
    val filters =
        remember {
            OwlKind.entries.associateWith { StoreFilter() }.also { if (initialKind == OwlKind.Face) it.getValue(OwlKind.Widget).tab = FULL_SCREEN }
        }
    val filter = filters.getValue(kind)
    LaunchedEffect(kind) { for (m in shelves) launch { m.refresh() } }
    val detail = open?.let { (k, id) -> shelves.firstOrNull { it.kind == k }?.let { m -> m.entries.firstOrNull { it.id == id }?.let { Listed(m, it) } } }
    val back = {
        open = null
        message = null
    }
    BoxWithConstraints {
        // What the panel's content gets: the screen less the gap and padding on both sides.
        val wide = maxWidth - (PanelGap + PanelPadding) * 2 >= 720.dp
        // On its own, an entry's page takes the header: a chevron back to the grid and its name, nothing else.
        val alone = detail?.takeIf { !wide }
        OverlayPanel(
            alone?.e?.name ?: stringResource(if (kind == OwlKind.App) R.string.store_apps_title else R.string.store_widgets_title),
            onDismiss,
            onBack = if (alone != null) back else LocalPanelBack.current,
            actions = {
                if (alone == null) {
                    StoreSwitch(kind) {
                        kind = it
                        open = null
                        message = null
                    }
                    RefreshButton(shelves.any { it.loading }) { for (m in shelves) scope.launch { m.refresh() } }
                }
            },
        ) {
            BoxWithConstraints {
                val paneWidth = (maxWidth * 0.42f).coerceIn(340.dp, 520.dp)
                // Side by side, the pane is never empty: until one is tapped, the grid's first entry shows in it.
                val picked = if (wide) detail ?: shownEntries(market, faces, filter).firstOrNull() else detail
                val select = { l: Listed ->
                    open = l.market.kind to l.e.id
                    message = null
                }
                val showDetail = @Composable { l: Listed, modifier: Modifier ->
                    val (market, e) = l
                    // Acting on the preselected entry picks it, so its message stays with it when the grid's first entry changes.
                    val pick = { open = market.kind to e.id }
                    Detail(
                        market = market,
                        e = e,
                        theme = theme,
                        linux = engine.linux,
                        page = page,
                        message = message,
                        ratings = ratingsOf(l),
                        modifier = modifier,
                        onView = { viewing = it },
                        onOpen = { market.installedVersion(e)?.let { onOpenApp(it.file) } },
                        onInstall = {
                            pick()
                            scope.launch {
                                message = market.install(e, page)
                                // A widget closes the store to show it on its page; an app or a face stays, its page saying where it went.
                                if (message == null && market.kind == OwlKind.Widget) onDismiss()
                            }
                        },
                        onAddPages = {
                            pick()
                            scope.launch { message = market.addPages(e) }
                        },
                        onRemove = {
                            pick()
                            message = null
                            market.remove(e)
                        },
                    )
                }
                val list = @Composable { modifier: Modifier ->
                    StoreList(engine, market, faces, agents, page, theme, filter, ratingsOf, if (wide) picked?.key else null, modifier, select, onDismiss, onOpenApp)
                }
                when {
                    // Side by side: the grid, and the picked widget's page beside it.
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
        // Over the panel too. Composed last, so Back closes it before anything else.
        viewing?.let {
            BackHandler { viewing = null }
            ImageViewer(it, title = null) { viewing = null }
        }
    }
}

/** The other store's button in the header: apps in the widget store, widgets in the app store. */
@Composable
private fun StoreSwitch(
    kind: OwlKind,
    onSwitch: (OwlKind) -> Unit,
) {
    val other = if (kind == OwlKind.App) OwlKind.Widget else OwlKind.App
    Box(Modifier.padding(end = 4.dp)) { Chip(stringResource(kindPlural(other)), selected = false) { onSwitch(other) } }
}

/** What the grid shows and where it's scrolled, kept while an entry's page covers it or the layout changes. */
private class StoreFilter {
    var query by mutableStateOf("")
    var tab by mutableStateOf(ALL)
    val grid = LazyGridState()
}

/** An entry with the market it's from: among the widgets, a face's is the faces'. */
private data class Listed(
    val market: Market,
    val e: CatalogEntry,
) {
    /** Unique across both markets, where a widget and a face may share an id. */
    val key get() = "${market.kind}:${e.id}"
}

/**
 * The store's search, category tabs and grid for [market]'s kind, with [faces], full-screen widgets, among the widgets;
 * [selected] is the key of the entry whose page shows beside it.
 */
@Composable
private fun StoreList(
    engine: WidgetEngine,
    market: Market,
    faces: Market?,
    agents: List<Agent>,
    page: Int,
    theme: String?,
    filter: StoreFilter,
    /** An entry's stars from each model that rated it. */
    ratingsOf: (Listed) -> Map<String, Double>,
    selected: String?,
    modifier: Modifier,
    onOpen: (Listed) -> Unit,
    onDismiss: () -> Unit,
    /** Opens an installed app, by its file. */
    onOpenApp: (String) -> Unit,
) {
    val apps = market.kind == OwlKind.App
    // Faces get a "new" tab like widgets; apps have never had one.
    val noun = stringResource(kindPlural(market.kind))
    val starsOf = { l: Listed -> StoreRating.average(ratingsOf(l).values) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier) {
        val all = listed(market, faces)
        val installed = all.filter { it.market.installedVersion(it.e) != null }
        val tabs =
            buildList {
                // Full-screen widgets have their own tab, not a place in all, until a search looks through everything.
                // An app store's all leaves out the apps already installed, which the installed tab lists.
                add(ALL to if (apps) market.entries.size - installed.size else market.entries.size)
                // There even when nothing is new.
                if (!apps) add(NEW to all.count { it.e.new })
                // Faces have a tab of their own rather than their categories, which are the widgets'.
                if (faces != null) add(FULL_SCREEN to faces.entries.size)
                // The biggest categories first, ties in the catalog's order. Ones the store added after this launcher was built
                // get a tab too, so a new category doesn't wait for an update.
                val known = { c: String -> Catalog.CATEGORIES.indexOf(c).takeIf { it >= 0 } ?: Int.MAX_VALUE }
                market.entries.mapNotNull { it.category }.filter { it != OTHER }.groupingBy { it }.eachCount().entries
                    .sortedWith(compareBy({ -it.value }, { known(it.key) }, { it.key }))
                    .forEach { (c, n) -> add(c to n) }
                market.entries.count { it.category == null }.takeIf { it > 0 }?.let { add(OTHER to it) }
                // There even when nothing is, as "new" is, so each kind's store has the same tabs.
                add(INSTALLED to installed.size)
            }
        val q = filter.query.trim().lowercase()
        // Apps start with the store's highest ranked that aren't installed, its first few in the catalog's order, as a
        // row of big screenshots to swipe through, and the list under it goes on from there. Installed ones are left out
        // of both, so installing a featured app brings up the next; a search and the installed tab still find them.
        val featuring = apps && filter.tab == ALL && q.isEmpty()
        val notInstalled = { l: Listed -> l.market.installedVersion(l.e) == null }
        val featured = if (featuring) all.filter { it.e.supported && notInstalled(it) }.take(FEATURED) else emptyList()
        val shown = shownEntries(market, faces, filter).filter { !featuring || notInstalled(it) } - featured.toSet()
        val updates = installed.count { it.market.hasUpdate(it.e) }
        val loading = market.loading || faces?.loading == true
        val error = market.error ?: faces?.error

        SearchField(filter.query, { filter.query = it }, onGo = { keyboard?.hide() }, placeholder = stringResource(R.string.store_search, all.size, noun))
        Spacer(Modifier.height(8.dp))
        // Scrolls under the panel's padding, up to its frame or, side by side, the divider.
        Row(Modifier.bleed(PanelPadding).horizontalScroll(rememberScrollState()).padding(horizontal = PanelPadding), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((name, n) in tabs) {
                val label = if (name == INSTALLED && updates > 0) stringResource(R.string.store_tab_updates, tabName(name), n, updates) else stringResource(R.string.store_tab, tabName(name), n)
                Chip(label, selected = filter.tab == name, highlight = name == FULL_SCREEN) { filter.tab = name }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyVerticalGrid(
            // Apps are rows, as app stores list them: one column on a phone, more on a tablet.
            columns = GridCells.Adaptive(if (apps) AppRowMinWidth else 150.dp),
            modifier = Modifier.fillMaxSize(),
            state = filter.grid,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (market.kind == OwlKind.Widget && filter.tab == ALL && q.isEmpty()) {
                // One row that scrolls sideways, so a long list of agents doesn't push the catalog off the screen.
                item(key = "builtin", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Caption(stringResource(R.string.store_builtin))
                        // Scrolls under the panel's padding, as the tabs do.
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
            // The featured row is there while the catalog loads too, empty: the grid keeps its first item in view, which
            // would otherwise be the caption below, with the row scrolled away above it once it came.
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
                        // Its own catalog: loading or failed while the widgets' is there.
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
                } else if (filter.tab == FULL_SCREEN) {
                    FullScreenCard(l.market, l.e, theme, engine.linux, starsOf(l), selected = l.key == selected) { onOpen(l) }
                } else {
                    Card(l.market, l.e, theme, engine.linux, starsOf(l), selected = l.key == selected) { onOpen(l) }
                }
            }
        }
    }
}

/** [market]'s entries, then [faces]', each with its market. */
private fun listed(
    market: Market,
    faces: Market?,
): List<Listed> = market.entries.map { Listed(market, it) } + faces?.let { f -> f.entries.map { Listed(f, it) } }.orEmpty()

/** The entries [filter]'s tab and search leave of [market]'s and [faces]', in the order the grid shows them. */
/** Whether [text] contains [query], ignoring case and with - and _ read as spaces: "now playing" finds now-playing. */
internal fun searchMatches(query: String, text: String): Boolean = words(query) in words(text)

private fun words(s: String): String = s.lowercase().replace('-', ' ').replace('_', ' ')

private fun shownEntries(
    market: Market,
    faces: Market?,
    filter: StoreFilter,
): List<Listed> {
    val q = filter.query.trim().lowercase()
    // In the catalog's order, which the store repo sets in order.txt.
    return listed(market, faces)
        .filter { (m, e) ->
            when (filter.tab) {
                // Faces have their own tab, until a search looks through everything.
                ALL -> m === market || q.isNotEmpty()
                NEW -> e.new
                INSTALLED -> m.installedVersion(e) != null
                FULL_SCREEN -> m === faces
                OTHER -> m === market && e.category == null
                else -> m === market && e.category == filter.tab
            }
        }.filter { (_, e) -> q.isEmpty() || listOf(e.name, e.description, e.author, e.category.orEmpty()).any { searchMatches(q, it) } }
        // Newest first; a stable sort, so a day's widgets keep the catalog's order.
        .let { l -> if (filter.tab == NEW) l.sortedByDescending { it.e.added } else l }
}

private const val ALL = "all"
private const val NEW = "new"
private const val FULL_SCREEN = "full screen"
private const val OTHER = "other"
private const val INSTALLED = "installed"

/** A tab's name: one of the store's own, or a category as the catalog names it. */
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

/** What [kind]s are called, as the store lists them. */
@StringRes
private fun kindPlural(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widgets
        OwlKind.Face -> R.string.store_kind_faces
        OwlKind.App -> R.string.store_kind_apps
        OwlKind.Panel -> R.string.store_kind_panels
        OwlKind.Keybar -> R.string.store_kind_keybars
        OwlKind.Strip -> R.string.store_kind_strips
    }

/** What one [kind] is called. */
@StringRes
internal fun kindName(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widget
        OwlKind.Face -> R.string.store_kind_face
        OwlKind.App -> R.string.store_kind_app
        OwlKind.Panel -> R.string.store_kind_panel
        OwlKind.Keybar -> R.string.store_kind_keybar
        OwlKind.Strip -> R.string.store_kind_strip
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
    }

@Composable
private fun StoreMessage.resolve() = if (arg == null) stringResource(text) else stringResource(text, arg)

private val CardIconSize = 32.dp

/** A built-in entry's width, room for "tap to add to page 10". */
private val BuiltInWidth = 180.dp
private val DetailIconSize = 48.dp
private val AppDetailIconSize = 72.dp

/** How tall an entry's page shows its preview and screens, so its description stays in view. */
private val ScreenHeight = 320.dp

/** Width over height of a phone screen, for an app's screens before they load. */
private const val PHONE_RATIO = 0.45f

@Composable
private fun Caption(text: String) = BasicText(text, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    /** Draws the eye while not selected: a short line in the accent runs around its frame. */
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        label,
        // Outside the frame, so the line draws over its border.
        Modifier
            .then(if (highlight && !selected) Modifier.runningLine(Palette.accent, 14.dp) else Modifier)
            .frame(1.dp, if (selected) Palette.accent else Palette.border, if (selected) Palette.accent.copy(alpha = 0.15f) else Color.Transparent, radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = Mono.copy(color = if (selected) Palette.accent else Palette.foreground, fontSize = TextSize.Small),
    )
}

/**
 * A line a quarter of the frame long that runs around it once every few seconds, over a 1 dp [frame] of the same [radius]
 * in the theme's shape; it goes before the frame, which would otherwise draw its border over it.
 */
@Composable
private fun Modifier.runningLine(
    color: Color,
    radius: Dp,
): Modifier {
    val at = rememberInfiniteTransition(label = "running line").animateFloat(0f, 1f, infiniteRepeatable(tween(RUNNING_LINE_MS, easing = LinearEasing)), label = "running line")
    // The frame is measured once per size and shape; each frame only cuts the line out of it.
    return drawWithCache {
        // A little thicker than the frame and inside it, its outer edge on the frame's.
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
            // Read only here, so each frame redraws the line and recomposes nothing.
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

/** A built-in entry, a card in the built-in row: a terminal tile, plain or running an agent's CLI, straight from the launcher rather than the catalog. */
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

/** [e]'s icon, as the drawer draws it, or null while it loads or when it has none. */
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

/**
 * [e]'s preview the size a card draws it. Cards are at least 150 dp wide and, with an adaptive grid, under twice that and the gap;
 * less their padding, a preview is [CardPreviewWidth] at most and [CardPreviewHeight] high, and a whole screen shows
 * its top [CardPreviewHeight] / [CardPreviewMinWidth] of its width at most.
 */
@Composable
private fun rememberCardPreview(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    /** As a portrait screenshot's top, this much of its width high: the full screen tab's cards, the featured apps. */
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

/** A grid cell: the preview, the name, and whether it's installed; [selected] while its page shows beside the grid. */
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
                // A whole phone screen would be a sliver this high: its top, as wide as the card, reads as the app or face.
                Image(preview, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
            } else if (preview != null) {
                Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Box(Modifier.fillMaxSize().background(Palette.surface), contentAlignment = Alignment.Center) {
                    BasicText(e.name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                }
            }
        }
        // An app's icon goes before its name and status, as in the drawer; widgets have none.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryIcon(market, e, CardIconSize)
            CardLabel(market, e, linux, stars, Modifier.weight(1f))
        }
    }
}

/** Every card's frame, a grid cell's, a featured app's or an app's row: accented while [selected], tapped to open. */
private fun Modifier.card(
    selected: Boolean,
    onOpen: () -> Unit,
) = frame(1.dp, if (selected) Palette.accent else Palette.border, radius = 12.dp).clickable(onClick = onOpen)

/** A card with [content] in a column: a grid cell, as wide as the grid gives it, or a featured app, [modifier]'s width. */
@Composable
private fun CardFrame(
    selected: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    padding: Dp = 8.dp,
    gap: Dp = 4.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.card(selected, onOpen).padding(padding), verticalArrangement = Arrangement.spacedBy(gap), content = content)

/** [e]'s icon at [size], as the drawer draws it, wherever the store shows one; nothing for a widget, which has none. */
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

/** A portrait screenshot's top, [top] of its width high, or [name] while it loads: a full-screen widget's card, a featured app's. */
@Composable
private fun ScreenTop(
    preview: ImageBitmap?,
    name: String,
    top: Float,
) = Box(Modifier.fillMaxWidth().aspectRatio(1 / top).clip(RoundedCornerShape(8.dp)).background(Palette.surface), contentAlignment = Alignment.Center) {
    preview?.let { Image(it, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth) }
        ?: BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
}

/** A card's name, marked when it's new, an app row's [description] under it, and its [cardStatus] last. */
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
            BasicText(status, Modifier.weight(1f, fill = false), style = Mono.copy(color = color, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // As the Play Store lists them: the number, then a star; the page says what rated it.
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

/** A rating as the user's locale writes one decimal: 4.5, or 4,5 in German. */
private fun starsText(stars: Double) = String.format(Locale.getDefault(), "%.1f", stars)

/** A card's status line and its color: what's happening to [e], whether it's installed, or what it is. */
@Composable
private fun cardStatus(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    /** Whether it says what shape [e] is, its size or full screen, after its category. */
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

/**
 * A grid cell on the full screen tab: a face's preview as a portrait screenshot, most of its screen, with its name and status
 * under it. The other tabs' cards show only a screen's top; here it reads as a whole page.
 */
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
        // The tab says they're full screen, so their status leaves it out.
        CardLabel(market, e, linux, stars, shape = false)
    }
}

/** A full-screen card's preview is twice as high as it's wide: a phone screen less a little of its bottom. */
private const val FullScreenPreviewTop = 2f

/** How many apps the app store's featured row shows. */
private const val FEATURED = 5

/** A featured card's width, and its screenshot's height over that: most of a phone screen, so a game reads as one. */
private val FeaturedWidth = 168.dp
private const val FeaturedTop = 1.7f

/** The narrowest an app's row gets before the grid puts one fewer in a line. */
private val AppRowMinWidth = 320.dp
private val AppRowIconSize = 56.dp

/** A card in the app store's featured row: a big portrait screenshot of the app, its icon, name and status under it. */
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

/**
 * An app in the app store's list: its icon, big as on a phone's home, its name, what it does and its status, and
 * open at its end once it's installed. A tap anywhere else shows its page, which installs it.
 */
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
    // Opens as the drawer does, unless it waits for Linux or an update; the page says why.
    val installed = market.installedVersion(e)
    if (installed != null && market.busy[e.id] == null && !market.hasUpdate(e) && (linux || !e.needsLinux)) {
        BracketAction(stringResource(R.string.store_open), Palette.accent) { onOpenApp(installed.file) }
    }
}

/** Marks an entry added to the store in the last few days, beside its name; its status stays as it is. */
@Composable
private fun NewBadge() =
    BasicText(
        stringResource(R.string.store_badge_new),
        Modifier.frame(1.dp, Palette.accent, Palette.accent.copy(alpha = 0.15f), radius = 6.dp).padding(horizontal = 5.dp, vertical = 1.dp),
        style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
    )

/** The name the AI rating dialog shows for ranking [id], by its family: grok-4.7 and grok-5 are both Grok. Anything else shows as itself. */
@Composable
private fun rankingName(id: String) = when (StoreRating.family(id)) {
    StoreRating.CLAUDE -> stringResource(R.string.store_rating_claude)
    StoreRating.GROK -> stringResource(R.string.store_rating_grok)
    else -> id
}

/**
 * The average of [ratings]' stars, model to stars, out of 5. A tap explains where they come from, an AI's comparison
 * and not people's reviews, and lists each model's own stars.
 */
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

/** [stars] out of 5, the last one filled as far as its tenths go, and its number. */
@Composable
private fun Stars(stars: Double) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            for (i in 1..5) {
                val fill = (stars - (i - 1)).coerceIn(0.0, 1.0).toFloat()
                Box {
                    BasicText("★", style = Mono.copy(color = Palette.muted.copy(alpha = 0.4f), fontSize = TextSize.Body))
                    if (fill > 0f) {
                        BasicText(
                            "★",
                            Modifier.drawWithContent { clipRect(right = size.width * fill) { this@drawWithContent.drawContent() } },
                            style = Mono.copy(color = Palette.accent, fontSize = TextSize.Body),
                        )
                    }
                }
            }
        }
        BasicText(starsText(stars), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small))
    }

/**
 * An app's, face's or widget's [preview] and its other [screens] side by side, swiped through; each one loads as it scrolls into
 * view, and a tap on one shows it full screen. Each keeps its own shape: a widget's tile beside its screens at the phone's size.
 */
@Composable
private fun Screens(
    market: Market,
    preview: ImageBitmap?,
    screens: List<String>,
    onView: (ImageBitmap) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    // A wide tile no wider than most of the panel, lower instead, so the screen after it shows at the edge.
    val most = maxWidth * 0.8f
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item(key = "preview") { Shot(preview, most, onView) }
        items(screens, key = { it }) { path ->
            val img by produceState<ImageBitmap?>(null, path) { value = market.image(path) }
            Shot(img, most, onView)
        }
    }
}

/** One of [Screens], [ScreenHeight] high, or lower to stay within [most]; phone-shaped until it loads. Keys stop at it, so the arrows go through them, the row scrolling to follow, and Enter opens it as a tap does. */
@Composable
private fun Shot(
    image: ImageBitmap?,
    most: Dp,
    onView: (ImageBitmap) -> Unit,
) {
    val ratio = image?.let { it.width.toFloat() / it.height } ?: PHONE_RATIO
    val height = minOf(ScreenHeight, most / ratio)
    Box(
        Modifier.height(height).aspectRatio(ratio).frame(1.dp, Palette.border, radius = 8.dp).clip(RoundedCornerShape(8.dp))
            .background(Palette.surface).clickable(enabled = image != null) { image?.let(onView) },
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** A widget's or app's page: a large preview, what it is, what it installs and runs, and the button that adds it. */
@Composable
private fun Detail(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    page: Int,
    message: StoreMessage?,
    /** Its stars from each model that rated it. */
    ratings: Map<String, Double>,
    modifier: Modifier,
    onView: (ImageBitmap) -> Unit,
    onOpen: () -> Unit,
    onInstall: () -> Unit,
    onAddPages: () -> Unit,
    onRemove: () -> Unit,
) = key(e.id) {
    val installed = market.installedVersion(e)
    val update = market.hasUpdate(e)
    val preview = rememberPreview(market, e, theme)
    val busy = market.busy[e.id]
    // Keyed by the widget, so picking another one beside the grid starts its page at the top.
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // An app's page reads like an app store's: its icon, name and install first, then its screens and what it does.
        val appPage = market.kind == OwlKind.App
        val screens = e.screensFor(theme)
        val shots = @Composable {
            if (screens.isNotEmpty()) {
                Screens(market, preview, screens, onView)
            } else {
                preview?.let {
                    // As wide as the panel, but no taller than 320 dp, so a tall widget doesn't push its description off screen:
                    // narrowing the width keeps the image inside its slot instead of drawing over the text below.
                    val ratio = it.width.toFloat() / it.height
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        // A whole screen, an app's or a face's, is shown bigger on a tap; a widget is already its full size here.
                        val tap = if (market.kind == OwlKind.Widget) Modifier else Modifier.clickable { onView(it) }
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
                // The models' rankings (tools/rank.py), not people's votes, and the line says so.
                AiRating(ratings)
            }
        }
        if (!appPage) {
            BasicText(e.description, style = Mono.copy(fontSize = TextSize.Body))
            Spacer(Modifier.height(4.dp))
        }
        when {
            busy != null -> BasicText(stringResource(busy), style = Mono.copy(color = Palette.accent))
            !e.supported -> BasicText(stringResource(R.string.store_needs_newer_detail, e.owl), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
            // Settings leaves an edited one alone; here it's updated knowing what goes.
            update && market.edited(e) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        stringResource(if (installed?.sha256 == null) R.string.store_may_have_changes else R.string.store_you_changed),
                        style = Mono.copy(color = Palette.red, fontSize = TextSize.Small),
                    )
                    BracketAction(stringResource(R.string.store_update_anyway, installed?.version.toString(), e.version), Palette.accent, Modifier.passesKeys(), onInstall)
                }
            update -> BracketAction(stringResource(R.string.store_update, installed?.version.toString(), e.version), Palette.accent, Modifier.passesKeys(), onInstall)
            // An app opens from here, unless it waits for Linux.
            installed != null && market.kind == OwlKind.App && (linux || !e.needsLinux) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AddedMark(market.kind)
                    Spacer(Modifier.width(8.dp))
                    BracketAction(stringResource(R.string.store_open), Palette.accent, Modifier.takesPassedKeys(), onOpen)
                }
            // A face's page removed on home, or one its version added, comes back only from here.
            installed != null && market.missingPages(e) > 0 ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AddedMark(market.kind)
                    Spacer(Modifier.width(8.dp))
                    val n = market.missingPages(e)
                    BracketAction(pluralStringResource(R.plurals.store_add_missing_pages, n, n), Palette.accent, Modifier.passesKeys(), onAddPages)
                }
            installed != null -> AddedMark(market.kind)
            else ->
                BracketAction(
                    when (market.kind) {
                        OwlKind.Widget -> stringResource(R.string.store_add_to_page, page)
                        OwlKind.Face -> stringResource(R.string.store_add_as_face)
                        OwlKind.App, OwlKind.Panel, OwlKind.Keybar, OwlKind.Strip -> stringResource(R.string.store_install)
                    },
                    Palette.accent,
                    // Keys on it wait out the install, for the open an app ends with.
                    Modifier.passesKeys(),
                    onInstall,
                )
        }
        if (installed != null && busy == null) {
            // Asked first, as removing a page is.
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
    }
}

/** What shape [e] is, after its category: " · 4x2" for a widget, " · full screen" for a face, with " · 2 pages" when it has several. */
@Composable
private fun shapeText(
    market: Market,
    e: CatalogEntry,
) = e.size?.let { " · ${it.first}x${it.second}" } ?: ((if (market.kind == OwlKind.Face) " · " + stringResource(R.string.store_full_screen) else "") + pagesText(e))

/** " · 2 pages" for a face with several, else nothing. */
@Composable
private fun pagesText(e: CatalogEntry) = if (e.pages.isEmpty()) "" else " · " + pluralStringResource(R.plurals.store_pages, 1 + e.pages.size, 1 + e.pages.size)

/** [e]'s category, or other when the catalog gives it none. */
@Composable
private fun category(e: CatalogEntry) = e.category ?: stringResource(R.string.store_category_other)

/** Where an added widget, face, app or panel went. */
@Composable
internal fun AddedMark(kind: OwlKind) =
    BasicText(
        when (kind) {
            OwlKind.Widget -> stringResource(R.string.store_added_widget)
            OwlKind.Face -> stringResource(R.string.store_added_face)
            OwlKind.App -> stringResource(R.string.store_added_app)
            OwlKind.Panel -> stringResource(R.string.store_added_panel)
            // Shown only as keybar.owl or strip.owl, the file's name in the widgets folder.
            OwlKind.Keybar, OwlKind.Strip -> stringResource(R.string.store_added_keybar)
        },
        style = Mono.copy(color = Palette.green),
    )

/** Why one that runs commands in Arch doesn't work yet, and where it waits meanwhile. */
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

/**
 * What a widget or app installs and runs, shown before it's added: the store's
 * entries and shared links say it the same way. [notice] goes between the two.
 */
@Composable
internal fun InstallDisclosure(
    requires: Map<String, List<String>>,
    commands: List<String>,
    notice: @Composable () -> Unit = {},
) {
    val packages = requires.entries.joinToString("; ") { (m, l) -> "$m: ${l.joinToString(", ")}" }.ifEmpty { stringResource(R.string.store_packages_none) }
    // A stop for keys, at the end of a page that may have nothing else to scroll it there.
    Column(Modifier.keyScrolled(around = true), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(stringResource(R.string.store_installs_packages, packages), style = Mono.copy(fontSize = TextSize.Small))
        notice()
        BasicText(stringResource(if (commands.isEmpty()) R.string.store_runs_no_commands else R.string.store_runs_commands), style = Mono.copy(fontSize = TextSize.Small))
    }
    for (c in commands) CodeBlock(c.trimEnd())
}
