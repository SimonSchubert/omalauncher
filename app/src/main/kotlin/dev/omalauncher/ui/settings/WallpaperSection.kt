package dev.omalauncher.ui.settings

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.theme.OmarchyTheme
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.WallpaperPick
import dev.omalauncher.theme.WallpaperPlace
import dev.omalauncher.theme.lockFollowsHome
import dev.omalauncher.theme.wallpaperOn
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.bleed
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.pick
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.editWidgetCommand
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.newOwlCommand
import dev.omalauncher.widgets.render.LiveWallpaper
import kotlinx.coroutines.launch
import java.io.File

private enum class WallpaperKind {
    LikeHome,
    System,
    Image,
    Animated,
}

@Composable
internal fun WallpaperSection(
    runtime: Runtime,
    theme: OmarchyTheme,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onStore: () -> Unit,
) {
    val store = runtime.themes
    val style = runtime.style.style
    val chooser = rememberWallpaperChooser(store)
    var place by rememberSaveable { mutableStateOf(WallpaperPlace.Home) }
    val animated = runtime.widgets.wallpapers()
    val pick = style.wallpaperOn(place)
    val shown = place in store.wallpaperShown

    fun askAndroid() = chooser.askAndroid(place)

    fun choose(next: WallpaperPick) = chooser.choose(place, next)

    Heading(R.string.style_wallpaper)
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
        for (p in WallpaperPlace.entries) {
            PlaceCard(runtime, p, animated, selected = p == place) { place = p }
        }
    }
    val kinds = listOfNotNull(WallpaperKind.LikeHome.takeIf { place == WallpaperPlace.Lock }, WallpaperKind.Image, WallpaperKind.Animated.takeIf { animated.isNotEmpty() }, WallpaperKind.System)
    val kind =
        when {
            place == WallpaperPlace.Lock && style.lockFollowsHome -> WallpaperKind.LikeHome
            pick is WallpaperPick.Animated -> WallpaperKind.Animated
            pick is WallpaperPick.System -> WallpaperKind.System
            else -> WallpaperKind.Image
        }
    val labels =
        kinds.map {
            stringResource(
                when (it) {
                    WallpaperKind.LikeHome -> R.string.style_wallpaper_like_home
                    WallpaperKind.System -> R.string.style_wallpaper_system
                    WallpaperKind.Image -> R.string.style_wallpaper_image
                    WallpaperKind.Animated -> R.string.style_wallpaper_animated
                },
            )
        }
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Segments(labels, kinds.indexOf(kind)) { i ->
            when (kinds[i]) {
                WallpaperKind.LikeHome -> {
                    store.lockLikeHome()
                    if (!shown) askAndroid()
                }
                WallpaperKind.System -> if (kind != WallpaperKind.System) choose(WallpaperPick.System)
                WallpaperKind.Image -> if (kind != WallpaperKind.Image) choose(WallpaperPick.Image())
                WallpaperKind.Animated ->
                    if (kind != WallpaperKind.Animated) choose(WallpaperPick.Animated((animated.firstOrNull { it.file.name == store.lastAnimated } ?: animated.first()).file.name))
            }
        }
    }
    when (kind) {
        WallpaperKind.LikeHome -> Unit
        WallpaperKind.System -> BracketAction(stringResource(R.string.style_wallpaper_system_use), Palette.accent, onClick = chooser::askSystem)
        WallpaperKind.Image -> ImageStrip(runtime, theme, place) { choose(WallpaperPick.Image(it.name)) }
        WallpaperKind.Animated -> AnimatedStrip(runtime, animated, (pick as WallpaperPick.Animated).file) { choose(WallpaperPick.Animated(it.file.name)) }
    }
    if (!shown && kind != WallpaperKind.System) {
        BracketAction(stringResource(if (place == WallpaperPlace.Home) R.string.style_wallpaper_use else R.string.style_wallpaper_lock_use), Palette.accent, onClick = ::askAndroid)
    }
    if (kind == WallpaperKind.Animated || animated.isEmpty()) {
        FlowRow {
            animated.firstOrNull { WallpaperPick.Animated(it.file.name) == pick }?.let { spec ->
                BracketAction(stringResource(R.string.style_keybar_edit), Palette.accent) { onAgent("Edit ${spec.name}") { bin -> editWidgetCommand(bin, spec) } }
            }
            BracketAction(stringResource(R.string.home_create_with_an_agent), Palette.accent) { onAgent("New wallpaper") { bin -> newOwlCommand(bin, OwlKind.Wallpaper) } }
            BracketAction(stringResource(R.string.style_wallpaper_store), Palette.accent, onClick = onStore)
        }
    }
}

@Composable
private fun PlaceCard(
    runtime: Runtime,
    place: WallpaperPlace,
    animated: List<WidgetSpec>,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val store = runtime.themes
    val style = runtime.style.style
    val spec = (style.wallpaperOn(place) as? WallpaperPick.Animated)?.let { pick -> animated.firstOrNull { it.file.name == pick.file } }
    val off = (place == WallpaperPlace.Lock || spec != null) && place !in store.wallpaperShown
    val metrics = LocalResources.current.displayMetrics
    val ratio = minOf(metrics.widthPixels, metrics.heightPixels).toFloat() / maxOf(metrics.widthPixels, metrics.heightPixels)
    Column(Modifier.width(112.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceAtLeast(0.45f)).frame(if (selected) 3.dp else 1.dp, if (selected) Palette.accent else Palette.border.copy(alpha = 0.4f), Palette.background, radius = 16.dp)) {
            Box(Modifier.fillMaxSize().alpha(if (off) 0.35f else 1f)) {
                if (spec != null) {
                    LiveWallpaper(runtime.widgets, spec.program.takeIf { selected }, Modifier.fillMaxSize()) { Still(runtime, spec, Modifier.fillMaxSize()) }
                } else {
                    store.imageOn(place)?.let { FileImage(it, Modifier.fillMaxSize()) }
                }
                if (place == WallpaperPlace.Home) HomeSketch() else LockSketch()
            }
        }
        BasicText(
            stringResource(if (place == WallpaperPlace.Home) R.string.style_home_screen else R.string.style_wallpaper_lock),
            Modifier.padding(top = 6.dp),
            style = Mono.copy(color = if (selected) Palette.accent else Palette.foreground, textAlign = TextAlign.Center),
        )
        BasicText(
            when {
                off -> stringResource(R.string.style_off)
                spec != null -> "▶ ${spec.name}"
                style.wallpaperOn(place) is WallpaperPick.System -> stringResource(R.string.style_wallpaper_system)
                else -> stringResource(R.string.style_wallpaper_image)
            },
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HomeSketch() {
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(2) { SketchTile(Modifier.weight(1f).height(28.dp)) }
        }
        SketchTile(Modifier.fillMaxWidth().height(44.dp))
        SketchTile(Modifier.fillMaxWidth().height(12.dp))
    }
}

@Composable
private fun SketchTile(modifier: Modifier) = Box(modifier.frame(1.dp, Palette.border, Palette.glass, radius = 4.dp))

@Composable
private fun LockSketch() {
    val context = LocalContext.current
    val time = remember { DateFormat.getTimeFormat(context).format(System.currentTimeMillis()) }
    BasicText(time, Modifier.fillMaxWidth().padding(top = 28.dp), style = Mono.copy(color = Palette.foreground, fontSize = 18.sp, textAlign = TextAlign.Center), maxLines = 1)
}

@Composable
private fun ImageStrip(
    runtime: Runtime,
    theme: OmarchyTheme,
    place: WallpaperPlace,
    onPick: (File) -> Unit,
) {
    val store = runtime.themes
    val scope = rememberCoroutineScope()
    var changed by remember { mutableIntStateOf(0) }
    val images = remember(theme, store.background, changed) { theme.backgrounds() }
    val picked = store.imageOn(place)
    var removing by remember { mutableStateOf<File?>(null) }
    val context = LocalContext.current
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                store.addBackground(uri)?.let(onPick)
                changed++
            }
        }
    }
    LazyRow(
        Modifier.bleed(PanelPadding),
        state = rememberLazyListState(images.indexOf(picked).coerceAtLeast(0)),
        contentPadding = PaddingValues(horizontal = PanelPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(images, key = { it.path }) { file ->
            Thumbnail(
                file,
                selected = file == picked,
                modifier = Modifier.width(120.dp).aspectRatio(16f / 10f),
                onClick = { onPick(file) },
                onLongClick = if (theme.isExtraBackground(file)) ({ removing = file }) else null,
            )
        }
        item(key = "add") {
            Box(
                Modifier
                    .width(120.dp)
                    .aspectRatio(16f / 10f)
                    .frame(2.dp, Palette.border, Palette.surface, radius = 12.dp)
                    .clickable { pickImage.pick(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("[ ${stringResource(R.string.style_add_image)} ]", style = Mono.copy(color = Palette.accent))
            }
        }
    }
    removing?.let { file ->
        ConfirmDialog(
            stringResource(R.string.style_remove_background_title),
            stringResource(R.string.style_remove_deleted),
            stringResource(R.string.style_remove),
            onDismiss = { removing = null },
        ) {
            removing = null
            scope.launch {
                store.removeBackground(file)
                changed++
            }
        }
    }
}

@Composable
private fun AnimatedStrip(
    runtime: Runtime,
    wallpapers: List<WidgetSpec>,
    picked: String,
    onPick: (WidgetSpec) -> Unit,
) {
    LazyRow(
        Modifier.bleed(PanelPadding),
        state = rememberLazyListState(wallpapers.indexOfFirst { it.file.name == picked }.coerceAtLeast(0)),
        contentPadding = PaddingValues(horizontal = PanelPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(wallpapers, key = { it.file.name }) { spec ->
            Box(
                Modifier
                    .width(120.dp)
                    .aspectRatio(16f / 10f)
                    .frame(2.dp, if (spec.file.name == picked) Palette.accent else Color.Transparent, Palette.surface, radius = 12.dp)
                    .clickable { onPick(spec) },
            ) {
                Still(runtime, spec, Modifier.fillMaxSize())
                BasicText(
                    "▶ ${spec.name}",
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Palette.overlay).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = Mono.copy(fontSize = TextSize.Small),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Still(
    runtime: Runtime,
    spec: WidgetSpec,
    modifier: Modifier,
) {
    val still by produceState<File?>(null, spec.file, spec.stamp, Palette.current) { value = runtime.widgets.wallpaperStill(spec) ?: value }
    still?.let { FileImage(it, modifier) }
}
