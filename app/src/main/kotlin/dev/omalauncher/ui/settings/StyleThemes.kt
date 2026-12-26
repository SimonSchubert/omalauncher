package dev.omalauncher.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.graphics.Thumbnails
import dev.omalauncher.theme.OmarchyTheme
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.ThemeDirs
import dev.omalauncher.theme.ThemeDownload
import dev.omalauncher.theme.ThemeError
import dev.omalauncher.theme.ThemeInstall
import dev.omalauncher.theme.ThemeStore
import dev.omalauncher.theme.hexColor
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.bleed
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.menuLongPresses
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ThemeSection(
    store: ThemeStore,
    onBrowse: () -> Unit,
    onInstall: () -> Unit,
    onRemove: (OmarchyTheme) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = store.current
    Heading(R.string.style_theme) {
        BracketAction(stringResource(R.string.style_browse), Palette.accent, onClick = onBrowse)
        BracketAction(stringResource(R.string.style_install), Palette.accent, onClick = onInstall)
    }
    InstallStatus(store)
    if (!store.complete) {
        DownloadPrompt(store.download, partial = store.themes.isNotEmpty()) { scope.launch { store.ensureRelease() } }
        Spacer(Modifier.height(8.dp))
    }
    if (store.themes.isNotEmpty()) {
        val start = store.themes.indexOfFirst { it.name == current?.name }.coerceAtLeast(0)
        LazyRow(
            Modifier.bleed(PanelPadding),
            state = rememberLazyListState(start),
            contentPadding = PaddingValues(horizontal = PanelPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(store.themes, key = { it.name }) { theme ->
                ThemeCard(theme, selected = theme.name == current?.name, Modifier.width(160.dp)) { scope.launch { store.apply(theme) } }
            }
        }
    }
    if (current?.own != null) {
        val source = remember(current) { ThemeDirs.sourceOf(current) }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                source?.label ?: stringResource(R.string.style_own_theme),
                Modifier.weight(1f),
                style = Mono.copy(color = Palette.muted),
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (source != null) BracketAction(stringResource(R.string.style_update), Palette.accent) { scope.launch { store.update(current) } }
            BracketAction(stringResource(R.string.style_remove), Palette.red) { onRemove(current) }
        }
    }
}

@Composable
private fun DownloadPrompt(
    state: ThemeDownload,
    partial: Boolean,
    onDownload: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            stringResource(if (partial) R.string.style_themes_downloading else R.string.style_themes_not_installed),
            style = Mono,
        )
        when (state) {
            is ThemeDownload.Running -> BasicText(stringResource(R.string.style_downloading, state.megabytes), style = Mono.copy(color = Palette.accent))
            is ThemeDownload.Failed -> {
                BasicText(stringResource(R.string.style_failed, state.message), style = Mono.copy(color = Palette.red))
                BracketAction(stringResource(R.string.style_retry), Palette.accent, onClick = onDownload)
            }
            ThemeDownload.Idle -> BracketAction(stringResource(R.string.style_download_themes), Palette.accent, onClick = onDownload)
        }
    }
}

@Composable
private fun ThemeCard(
    theme: OmarchyTheme,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val bg = theme.colors["background"].toColor()
    Column(
        modifier
            .frame(2.dp, if (selected) Palette.accent else Palette.border, bg, radius = 12.dp)
            .clickable(onClick = onClick),
    ) {
        Thumbnail(theme.preview, selected = false, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f), onClick = null)
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(theme.title, Modifier.weight(1f), style = Mono.copy(color = theme.colors["foreground"].toColor(), fontSize = TextSize.Small), maxLines = 1)
            for (key in listOf("accent", "red", "green", "yellow")) {
                Box(Modifier.padding(start = 2.dp).size(8.dp).background(theme.colors[key].toColor()))
            }
        }
    }
}

@Composable
internal fun Thumbnail(
    file: File,
    selected: Boolean,
    modifier: Modifier,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier
            .frame(2.dp, if (selected) Palette.accent else Color.Transparent, Palette.surface, radius = 12.dp)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.then(onLongClick?.let { Modifier.menuLongPresses(it) } ?: Modifier).combinedClickable(
                        onClick = onClick,
                        onLongClick =
                            onLongClick?.let {
                                {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    it()
                                }
                            },
                    )
                },
            ),
    ) {
        FileImage(file, Modifier.fillMaxSize())
    }
}

@Composable
internal fun FileImage(
    file: File,
    modifier: Modifier,
) {
    val image by produceState(Thumbnails.cached(file.path, 480), file) {
        value = withContext(Dispatchers.IO) { Thumbnails.load(file.path, file, 480) }
    }
    image?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) }
}

@Composable
internal fun InstallStatus(store: ThemeStore) {
    when (val state = store.installing) {
        is ThemeInstall.Running -> BasicText(stringResource(R.string.store_theme_installing, state.name, state.megabytes), style = Mono.copy(color = Palette.accent))
        is ThemeInstall.Failed -> BasicText(stringResource(R.string.store_install_failed, state.error.text()), Modifier.clickable { store.clearInstallError() }, style = Mono.copy(color = Palette.red))
        ThemeInstall.Idle -> {}
    }
}

@Composable
internal fun ThemeError.text() = reason?.let { if (detail.isEmpty()) stringResource(it) else stringResource(it, detail) } ?: detail

@Composable
internal fun RescanThemes(store: ThemeStore) {
    LaunchedEffect(store) { if (store.loaded) store.rescan() }
}

private fun String?.toColor(): Color = hexColor(this) ?: Color.Gray
