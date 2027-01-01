package dev.omalauncher.ui.store

import dev.omalauncher.ui.LocalPanelScrollEnd
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.system.openUrl
import dev.omalauncher.theme.CatalogDetails
import dev.omalauncher.theme.CatalogTheme
import dev.omalauncher.theme.OmarchyTheme
import dev.omalauncher.theme.ThemeCatalog
import dev.omalauncher.theme.ThemeDirs
import dev.omalauncher.theme.ThemeInstall
import dev.omalauncher.theme.ThemeSort
import dev.omalauncher.theme.ThemeStore
import dev.omalauncher.theme.sortThemes
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.RefreshButton
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.ZoomableImage
import dev.omalauncher.graphics.decodeForScreen
import dev.omalauncher.graphics.Thumbnails
import dev.omalauncher.ui.frame
import dev.omalauncher.theme.hexColor
import dev.omalauncher.ui.home.SearchField
import dev.omalauncher.ui.settings.InstallStatus
import dev.omalauncher.ui.settings.RescanThemes
import dev.omalauncher.ui.settings.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class ThemeFilter {
    var query by mutableStateOf("")
    var sort by mutableStateOf(ThemeSort.LISTED)
    val grid = LazyGridState()
    var open by mutableStateOf<String?>(null)
}

@Composable
internal fun rememberInstalledFrom(store: ThemeStore): Map<String, String> {
    val installedFrom by produceState(emptyMap<String, String>(), store.themes) {
        value =
            withContext(Dispatchers.IO) {
                store.themes.mapNotNull { t -> ThemeDirs.sourceOf(t)?.let { it.label.lowercase() to t.name } }.toMap()
            }
    }
    return installedFrom
}

@Composable
internal fun ThemeShelf(
    store: ThemeStore,
    filter: ThemeFilter,
    scope: CoroutineScope,
    switch: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onAuthor: (String) -> Unit,
) {
    val catalog = store.catalog
    RescanThemes(store)
    val installedFrom = rememberInstalledFrom(store)
    val q = filter.query.trim().lowercase()
    val matched = catalog.entries.filter { q.isEmpty() || q in it.title.lowercase() || q in it.repo.label.lowercase() }
    val shown = sortThemes(matched, filter.sort)
    val detail = filter.open?.let { key -> catalog.entries.firstOrNull { it.key == key } }
    val back = { filter.open = null }
    BoxWithConstraints {
        val wide = maxWidth - (PanelGap + PanelPadding) * 2 >= WideStore
        val alone = detail != null && !wide
        OverlayPanel(
            stringResource(R.string.store_theme_title),
            onDismiss,
            onBack = if (alone) back else LocalPanelBack.current,
            scrollsUnderBars = !alone,
            actions = {
                if (!alone) RefreshButton(catalog.loading) { scope.launch { catalog.refresh() } }
            },
        ) {
            BoxWithConstraints {
                val paneWidth = storePaneWidth(maxWidth)
                val picked = if (wide) detail ?: shown.firstOrNull() else detail
                val preview = @Composable { theme: CatalogTheme, modifier: Modifier ->
                    ThemePane(store, theme, installedFrom[theme.key], scope, modifier, onPick = { filter.open = theme.key }, onAuthor)
                }
                val list = @Composable { modifier: Modifier ->
                    Column(modifier) {
                        switch()
                        ThemeList(store, filter, shown, installedFrom, selected = if (wide) picked?.key else null) { filter.open = it.key }
                    }
                }
                when {
                    wide ->
                        Row {
                            list(Modifier.weight(1f))
                            Box(Modifier.padding(horizontal = 12.dp).width(1.dp).fillMaxHeight().background(Palette.border))
                            val pane = Modifier.width(paneWidth).fillMaxHeight().padding(LocalPanelScrollEnd.current)
                            if (picked != null) preview(picked, pane) else Box(pane)
                        }
                    detail != null -> {
                        BackHandler(onBack = back)
                        preview(detail, Modifier)
                    }
                    else -> list(Modifier)
                }
            }
        }
    }
}

internal val CatalogTheme.key get() = repo.label.lowercase()

@Composable
internal fun ThemePane(
    store: ThemeStore,
    theme: CatalogTheme,
    installedAs: String?,
    scope: CoroutineScope,
    modifier: Modifier,
    onPick: () -> Unit,
    onAuthor: (String) -> Unit,
) {
    Column(modifier) {
        ThemePreview(
            store,
            theme,
            catalogStatus(store, theme, installedAs),
            installed = installedAs?.let { n -> store.themes.firstOrNull { it.name == n } },
            onInstall = {
                onPick()
                store.clearInstallError()
                scope.launch { store.install(theme.repo.url) }
            },
            onAuthor = { onAuthor(theme.repo.owner.lowercase()) },
        )
    }
}

@Composable
private fun ThemeList(
    store: ThemeStore,
    filter: ThemeFilter,
    shown: List<CatalogTheme>,
    installedFrom: Map<String, String>,
    selected: String?,
    onOpen: (CatalogTheme) -> Unit,
) {
    val catalog = store.catalog
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val total = catalog.entries.size
    SearchField(filter.query, { filter.query = it }, onGo = { keyboard?.hide() }, placeholder = pluralStringResource(R.plurals.store_theme_search, total, total))
    Spacer(Modifier.height(8.dp))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        state = filter.grid,
        contentPadding = LocalPanelScrollEnd.current,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                BasicText(
                    stringResource(R.string.store_theme_header),
                    Modifier.clickable { context.openUrl(ThemeCatalog.PAGE) },
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                )
                BasicText(stringResource(R.string.store_theme_sort), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ThemeSort.entries.toList(), key = { it.name }) { option ->
                        SortChip(option.label(), option == filter.sort) { filter.sort = option }
                    }
                }
                InstallStatus(store)
                when {
                    catalog.loading && catalog.entries.isEmpty() -> BasicText(stringResource(R.string.store_loading), style = Mono.copy(color = Palette.muted))
                    catalog.error != null && catalog.entries.isEmpty() -> BasicText(catalog.error?.let { stringResource(R.string.store_theme_catalog_failed, it.text()) }.orEmpty(), style = Mono.copy(color = Palette.red))
                    catalog.entries.isNotEmpty() && shown.isEmpty() -> BasicText(stringResource(R.string.store_no_match, filter.query.trim()), style = Mono.copy(color = Palette.muted))
                }
            }
        }
        items(shown, key = { it.key }) { theme ->
            CatalogCard(store, theme, catalogStatus(store, theme, installedFrom[theme.key]), selected = theme.key == selected) { onOpen(theme) }
        }
    }
}

@Composable
private fun ThemeSort.label() =
    stringResource(
        when (this) {
            ThemeSort.LISTED -> R.string.store_theme_sort_listed
            ThemeSort.NEWEST -> R.string.store_theme_sort_newest
            ThemeSort.RATING -> R.string.store_theme_sort_rating
        },
    )

@Composable
private fun SortChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    BasicText(
        label,
        Modifier
            .frame(1.dp, if (selected) Palette.accent else Palette.border, if (selected) Palette.accent.copy(alpha = 0.15f) else Color.Transparent, radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = Mono.copy(color = if (selected) Palette.accent else Palette.muted, fontSize = TextSize.Small),
    )
}

@Composable
internal fun catalogStatus(
    store: ThemeStore,
    theme: CatalogTheme,
    installedAs: String?,
): Pair<String, Color> =
    when {
        (store.installing as? ThemeInstall.Running)?.name == theme.repo.themeName -> stringResource(R.string.store_installing) to Palette.accent
        installedAs != null && installedAs == store.current?.name -> stringResource(R.string.store_theme_in_use) to Palette.green
        installedAs != null -> stringResource(R.string.store_installed) to Palette.green
        else -> theme.repo.path to Palette.muted
    }

@Composable
private fun ColumnScope.ThemePreview(
    store: ThemeStore,
    theme: CatalogTheme,
    status: Pair<String, Color>,
    installed: OmarchyTheme?,
    onInstall: () -> Unit,
    onAuthor: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val details by produceState<CatalogDetails?>(null, theme) { value = store.catalog.details(theme) }
    var picked by remember(theme) { mutableStateOf<String?>(null) }
    val image by produceState<ImageBitmap?>(null, theme, picked) {
        value = null
        val file = (picked?.let { store.catalog.wallpaper(theme, it) } ?: if (picked == null) store.catalog.preview(theme) else null) ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { decodeForScreen(file, context)?.asImageBitmap() }.getOrNull() }
    }
    BasicText(theme.title, style = Mono.copy(fontSize = TextSize.Title), maxLines = 1, overflow = TextOverflow.Ellipsis)
    val about =
        buildAnnotatedString {
            if (status.first != theme.repo.path) {
                withStyle(SpanStyle(color = status.second)) { append(status.first) }
                append(" · ")
            }
            withLink(LinkAnnotation.Clickable("author", TextLinkStyles(SpanStyle(color = Palette.accent))) { onAuthor() }) { append(theme.repo.owner) }
            append("/${theme.repo.repo}")
        }
    BasicText(about, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
    InstallStatus(store)
    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(image?.let { it.width.toFloat() / it.height } ?: (16f / 9f))
                .clip(LauncherStyle.shape(12.dp))
                .background(Palette.surface),
        ) {
            image?.let { ZoomableImage(it, theme.title, Modifier.fillMaxSize()) }
        }
    }
    PictureRow(store, theme, details?.wallpapers.orEmpty(), picked) { picked = it }
    ThemeDetails(details)
    if (installed == null) {
        val existing = store.themes.firstOrNull { it.name == theme.repo.themeName }
        val note =
            when {
                existing == null -> stringResource(R.string.store_theme_install_message, theme.repo.label)
                existing.own != null -> stringResource(R.string.store_theme_install_message_replaces, theme.repo.label, existing.title)
                else -> stringResource(R.string.store_theme_install_message_over, theme.repo.label, existing.title)
            }
        BasicText(note, Modifier.padding(bottom = 8.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        BracketAction(stringResource(R.string.store_theme_github), Palette.muted) { context.openUrl("https://${theme.repo.label}") }
        when {
            store.installing is ThemeInstall.Running || (installed != null && installed.name == store.current?.name) -> {}
            installed != null -> BracketAction(stringResource(R.string.store_theme_use), Palette.accent) { scope.launch { store.apply(installed) } }
            else -> BracketAction(stringResource(R.string.store_install), Palette.accent, onClick = onInstall)
        }
    }
}

@Composable
private fun PictureRow(
    store: ThemeStore,
    theme: CatalogTheme,
    wallpapers: List<String>,
    picked: String?,
    onPick: (String?) -> Unit,
) {
    LazyRow(Modifier.fillMaxWidth().height(THUMB_HEIGHT), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "screenshot") { Thumb(picked == null, theme.thumb, { store.catalog.thumb(theme) }) { onPick(null) } }
        items(wallpapers, key = { it }) { path -> Thumb(picked == path, "${theme.repo.label}/$path", { store.catalog.wallpaper(theme, path) }) { onPick(path) } }
    }
}

private val THUMB_HEIGHT = 56.dp

@Composable
private fun Thumb(
    selected: Boolean,
    name: String,
    file: suspend () -> File?,
    onClick: () -> Unit,
) {
    val image by produceState(Thumbnails.cached(name, 200)) {
        val f = file() ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { Thumbnails.load(name, f, 200) }.getOrNull() }
    }
    Box(
        Modifier
            .height(THUMB_HEIGHT)
            .aspectRatio(16f / 9f)
            .frame(if (selected) 2.dp else 1.dp, if (selected) Palette.accent else Palette.border, fill = Palette.surface, radius = 8.dp)
            .clip(LauncherStyle.shape(8.dp))
            .clickable(onClick = onClick),
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun ThemeDetails(details: CatalogDetails?) {
    val context = LocalContext.current
    val colors = details?.colors
    val background = hexColor(colors?.get("background"))
    // color0 is usually the background itself, which the strip already shows around them.
    val terminal = colors?.let { c -> (0..15).mapNotNull { hexColor(c["color$it"]) } }?.takeIf { it.size == 16 }?.let { if (it[0] == background) it.drop(1) else it }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .then(if (terminal != null || details == null) Modifier.frame(1.dp, Palette.border, fill = background ?: Palette.surface, radius = 8.dp) else Modifier)
            .padding(6.dp)
            .height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        (terminal ?: if (details == null) List(15) { Palette.border } else emptyList())
            .forEach { Box(Modifier.weight(1f).fillMaxHeight().clip(LauncherStyle.shape(3.dp)).background(it)) }
    }
    val words =
        listOfNotNull(
            colors?.let { stringResource(if (details.isLight) R.string.store_theme_light else R.string.store_theme_dark) },
            details?.wallpapers?.size?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.store_theme_wallpapers, it, it) },
            details?.bytes?.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
        )
    BasicText(words.joinToString(" · ").ifEmpty { " " }, Modifier.padding(top = 4.dp, bottom = 8.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun CatalogCard(
    store: ThemeStore,
    theme: CatalogTheme,
    status: Pair<String, Color>,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val image by produceState(Thumbnails.cached(theme.thumb, 400), theme.thumb) {
        val file = store.catalog.thumb(theme) ?: return@produceState
        value = withContext(Dispatchers.IO) { Thumbnails.load(theme.thumb, file, 400) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .frame(1.dp, if (selected) Palette.accent else Palette.border, radius = 12.dp)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(LauncherStyle.shape(8.dp))
                .background(Palette.surface),
            contentAlignment = Alignment.Center,
        ) {
            image?.let { Image(it, theme.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        BasicText(theme.title, style = Mono.copy(fontSize = TextSize.Body), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(status.first, style = Mono.copy(color = status.second, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
