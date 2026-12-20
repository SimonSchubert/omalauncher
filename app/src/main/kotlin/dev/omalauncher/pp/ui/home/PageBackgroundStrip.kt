package dev.omalauncher.pp.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.ConfirmDialog
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.frame
import dev.omalauncher.pp.ui.settings.FileImage
import dev.omalauncher.pp.ui.settings.Still
import dev.omalauncher.pp.ui.settings.Thumbnail
import dev.omalauncher.pp.widgets.Screen
import kotlinx.coroutines.launch
import java.io.File

private val TileWidth = 104.dp
private const val TILE_RATIO = 16f / 10f

@Composable
internal fun HomeMenuPageBackground(
    runtime: Runtime,
    screen: Screen,
    page: Int,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        BasicText(stringResource(R.string.page_background_title), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = Mono.copy(fontSize = TextSize.Item))
        PageBackgroundStrip(runtime, screen, page)
    }
}

@Composable
internal fun PageBackgroundStrip(
    runtime: Runtime,
    screen: Screen,
    page: Int,
) {
    val store = runtime.themes
    val theme = store.current ?: return
    val home = runtime.widgets.home
    val scope = rememberCoroutineScope()
    var changed by remember { mutableIntStateOf(0) }
    val images = remember(theme, store.background, changed) { theme.backgrounds() }
    val name = home.background(screen, page)
    val picked = remember(images, name) { name?.let(theme::backgroundNamed) }
    val wallpapers = runtime.widgets.wallpapers()
    var removing by remember { mutableStateOf<File?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                store.addBackground(uri)?.let { home.setBackground(screen, page, it.name) }
                changed++
            }
        }
    }
    LazyRow(
        Modifier.fillMaxWidth(),
        state = rememberLazyListState(
            when {
                picked != null -> images.indexOf(picked) + 1
                name != null -> wallpapers.indexOfFirst { it.file.name == name }.let { if (it < 0) 0 else images.size + 1 + it }
                else -> 0
            },
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "common") {
            LikeAllPages(store.background, selected = picked == null && wallpapers.none { it.file.name == name }) { home.setBackground(screen, page, null) }
        }
        items(images, key = { it.path }) { file ->
            Thumbnail(
                file,
                selected = file == picked,
                modifier = Modifier.width(TileWidth).aspectRatio(TILE_RATIO),
                onClick = { home.setBackground(screen, page, file.name) },
                onLongClick = if (theme.isExtraBackground(file)) ({ removing = file }) else null,
            )
        }
        items(wallpapers, key = { it.file.name }) { spec ->
            Box(
                Modifier
                    .width(TileWidth)
                    .aspectRatio(TILE_RATIO)
                    .frame(2.dp, if (spec.file.name == name) Palette.accent else Color.Transparent, Palette.surface, radius = 12.dp)
                    .clickable { home.setBackground(screen, page, spec.file.name) },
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
        item(key = "add") {
            Box(
                Modifier
                    .width(TileWidth)
                    .aspectRatio(TILE_RATIO)
                    .frame(2.dp, Palette.border, Palette.surface, radius = 12.dp)
                    .clickable { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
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
private fun LikeAllPages(
    common: File?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .width(TileWidth)
            .aspectRatio(TILE_RATIO)
            .frame(2.dp, if (selected) Palette.accent else Color.Transparent, Palette.surface, radius = 12.dp)
            .clickable(onClick = onClick),
    ) {
        common?.let { FileImage(it, Modifier.fillMaxSize()) }
        BasicText(
            stringResource(R.string.page_background_like_all),
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Palette.overlay).padding(horizontal = 8.dp, vertical = 4.dp),
            style = Mono.copy(fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
