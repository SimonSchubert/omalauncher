package dev.omalauncher.pp.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.PanelGap
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.widgets.AndroidWidget
import dev.omalauncher.pp.widgets.Folder
import dev.omalauncher.pp.widgets.Shortcut
import dev.omalauncher.pp.widgets.WidgetItem
import kotlinx.coroutines.delay

private const val UNDO_MS = 6_000L

@Composable
internal fun RemovedBar(
    runtime: Runtime,
    state: LauncherState,
    modifier: Modifier = Modifier,
) {
    val engine = runtime.widgets
    val removed = engine.removed ?: return
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(removed) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(UNDO_MS, containsText = true, containsControls = true) ?: UNDO_MS)
        engine.forgetRemoved()
    }
    val name =
        when (val item = removed.item) {
            is WidgetItem -> item.spec.name
            is Shortcut -> runtime.looks.label(item)
            is Folder -> item.name ?: stringResource(R.string.home_folder)
            is AndroidWidget -> item.label
        }
    Row(modifier.widthIn(max = ReadingWidth).padding(PanelGap), verticalAlignment = Alignment.CenterVertically) {
        EditBar {
            BasicText(
                stringResource(R.string.home_removed, name),
                Modifier.weight(1f, fill = false).padding(horizontal = 12.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = Mono.copy(fontSize = TextSize.Body),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            EditAction(stringResource(R.string.editor_key_undo), Palette.accent) {
                engine.undoRemoval()
                state.onRemovalUndone(removed.item.page)
            }
        }
    }
}
