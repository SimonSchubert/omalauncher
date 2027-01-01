package dev.omalauncher.ui.store

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.CodeBlock
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.LocalPanelScrollEnd
import dev.omalauncher.ui.Mark
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.keyScrolled
import dev.omalauncher.ui.passesKeys
import dev.omalauncher.ui.takesPassedKeys
import dev.omalauncher.widgets.Market
import dev.omalauncher.widgets.StoreMessage
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.market.CatalogEntry
import dev.omalauncher.widgets.market.EntryRef
import dev.omalauncher.widgets.market.StoreLink
import dev.omalauncher.widgets.render.LiveWallpaper
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import dev.omalauncher.widgets.StoreSource

private val DetailIconSize = 48.dp

private val AppDetailIconSize = 72.dp

private val ScreenHeight = 320.dp

private const val PHONE_RATIO = 0.45f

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

internal class Viewed(
    val image: ImageBitmap,
    val whole: (suspend () -> ImageBitmap?)?,
)

@Composable
private fun Screens(
    market: Market,
    e: CatalogEntry,
    look: String?,
    preview: ImageBitmap?,
    screens: List<Any>,
    onView: (ImageBitmap, (suspend () -> ImageBitmap?)?) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val most = maxWidth * 0.8f
    val shotHeight = with(LocalDensity.current) { ScreenHeight.roundToPx() }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val placeholder = preview?.let { it.width.toFloat() / it.height } ?: PHONE_RATIO
        item(key = "preview") { Shot(preview, most, placeholder) { onView(it, null) } }
        items(screens.size, key = { it }) { n ->
            val path = screens[n]
            val img by produceState((path as? String)?.let { market.decodedImage(it, shotHeight) }, path, shotHeight, look) {
                if (value == null || path !is String) value = if (path is String) market.image(path, shotHeight) else market.drawnScreen(e, n + 1, look.orEmpty(), shotHeight)
            }
            Shot(img, most, placeholder) { onView(it) { if (path is String) market.image(path) else market.drawnScreen(e, n + 1, look.orEmpty()) } }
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
internal fun Detail(
    engine: WidgetEngine,
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    page: Int,
    message: StoreMessage?,
    ratings: Map<String, Double>,
    modifier: Modifier,
    viewing: Boolean,
    onAuthor: () -> Unit,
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
        val look = market.drawnLook(e, tileLook())
        val drawnScreens = market.drawnScreens(e)
        val screens: List<Any> = if (look != null && drawnScreens > 0) List(drawnScreens) { it } else e.screensFor(theme)
        val shots = @Composable {
            if (screens.isNotEmpty()) {
                Screens(market, e, look, preview, screens, onView)
            } else {
                preview?.let {
                    val ratio = it.width.toFloat() / it.height
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val tap = if (market.kind == OwlKind.Widget) Modifier else Modifier.clickable { onView(it, null) }
                        val shape = Modifier.widthIn(max = ScreenHeight * ratio).fillMaxWidth().aspectRatio(ratio).then(tap)
                        if (market.kind == OwlKind.Wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val program by produceState<Program?>(null, e.sha256) { value = market.wallpaperToPlay(e) }
                            LiveWallpaper(engine, program, shape, covered = viewing) { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                        } else {
                            Image(it, null, shape, contentScale = ContentScale.Fit)
                        }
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
                val about =
                    buildAnnotatedString {
                        append("${category(e)} · ")
                        withLink(LinkAnnotation.Clickable("author", TextLinkStyles(SpanStyle(color = Palette.accent))) { onAuthor() }) { append(e.author) }
                        append(" · v${e.version} · ${e.license}${shapeText(market, e)}")
                    }
                BasicText(about, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                AiRating(ratings)
            }
            ShareButton(e.name, StoreLink.Entry(EntryRef(market.kind, e.id)))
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
        SourceDisclosure(market, e)
        for (c in along) {
            Spacer(Modifier.height(4.dp))
            BasicText("${c.e.name} · ${category(c.e)}", style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small))
            InstallDisclosure(c.e.requires, c.e.commands)
        }
    }
}

@Composable
private fun SourceDisclosure(
    market: Market,
    e: CatalogEntry,
) {
    var shown by remember { mutableStateOf(false) }
    var source by remember(e) { mutableStateOf<StoreSource?>(null) }
    val scroll = remember { BringIntoViewRequester() }
    LaunchedEffect(e, shown) {
        if (shown && source !is StoreSource.Loaded) {
            source = null
            source = market.source(e)
        }
    }
    LaunchedEffect(shown, source) {
        if (shown) {
            withFrameNanos {}
            scroll.bringIntoView()
        }
    }
    Column(Modifier.bringIntoViewRequester(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BracketAction(stringResource(if (shown) R.string.store_hide_source else R.string.store_show_source), Palette.accent) { shown = !shown }
        if (shown) SourceFiles(source)
    }
}

@Composable
private fun SourceFiles(source: StoreSource?) =
    when (source) {
        null -> Caption(stringResource(R.string.store_loading))
        is StoreSource.Failed -> BasicText(source.message.resolve(), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
        is StoreSource.Loaded ->
            for (file in source.files) {
                if (source.files.size > 1) Caption(file.name)
                CodeBlock(file.text)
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
internal fun shapeText(
    market: Market,
    e: CatalogEntry,
) = e.size?.let { " · ${it.first}x${it.second}" } ?: ((if (market.kind == OwlKind.Face) " · " + stringResource(R.string.store_full_screen) else "") + pagesText(e))

@Composable
internal fun pagesText(e: CatalogEntry) = if (e.pages.isEmpty()) "" else " · " + pluralStringResource(R.plurals.store_pages, 1 + e.pages.size, 1 + e.pages.size)

@Composable
internal fun category(e: CatalogEntry) = e.category ?: stringResource(R.string.store_category_other)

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
