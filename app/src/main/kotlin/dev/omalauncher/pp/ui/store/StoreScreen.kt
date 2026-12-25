package dev.omalauncher.pp.ui.store

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.linux.Agent
import dev.omalauncher.pp.widgets.StoreMessage
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.lang.OwlKind
import kotlinx.coroutines.launch
import dev.omalauncher.pp.ui.ImageViewer
import dev.omalauncher.pp.ui.LocalPanelBack
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.OverlayPanel
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.theme.ThemeStore
import dev.omalauncher.pp.ui.PanelGap
import dev.omalauncher.pp.ui.PanelPadding
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.RefreshButton
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.bleed
import dev.omalauncher.pp.ui.home.Gestures
import dev.omalauncher.pp.ui.settings.rememberWallpaperChooser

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
