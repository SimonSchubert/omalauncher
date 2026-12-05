package dev.omalauncher.ui.home

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.PanelSearchField
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.widgets.AndroidWidgetOption
import dev.omalauncher.widgets.AndroidWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen overlay listing all installed native Android AppWidgets, grouped by app and filterable by name.
 * Picking a widget closes the panel and starts the system bind/configure flow for [onPick].
 */
@Composable
internal fun AndroidWidgetPicker(
    androidWidgets: AndroidWidgets,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf<List<Pair<String, List<AndroidWidgetOption>>>?>(null) }

    LaunchedEffect(androidWidgets) {
        groups = withContext(Dispatchers.IO) { androidWidgets.availableWidgets() }
    }

    val filtered =
        remember(groups, query) {
            val all = groups ?: return@remember null
            val q = query.trim()
            if (q.isEmpty()) {
                all
            } else {
                all.mapNotNull { (appName, opts) ->
                    val matching =
                        if (appName.contains(q, ignoreCase = true)) {
                            opts
                        } else {
                            opts.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
                        }
                    matching.takeIf { it.isNotEmpty() }?.let { appName to it }
                }
            }
        }

    OverlayPanel(
        title = stringResource(R.string.home_android_widgets),
        onDismiss = onDismiss,
        contentWidth = ReadingWidth,
    ) {
        PanelSearchField(
            value = query,
            onValueChange = { query = it },
            hint = stringResource(R.string.home_android_widgets_search),
        )
        Spacer(Modifier.height(10.dp))
        when {
            filtered == null ->
                BasicText(
                    stringResource(R.string.home_android_widgets_loading),
                    style = Mono.copy(color = Palette.muted),
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            filtered.isEmpty() ->
                BasicText(
                    stringResource(R.string.home_android_widgets_empty),
                    style = Mono.copy(color = Palette.muted),
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            else ->
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((appName, opts) in filtered) {
                        val pkg = opts.first().packageName
                        item(key = "app:$pkg:$appName") {
                            AppGroupHeader(appName, pkg, androidWidgets)
                        }
                        items(opts, key = { "opt:${it.info.provider.flattenToString()}" }) { option ->
                            WidgetOptionRow(option, androidWidgets) { onPick(option.info) }
                        }
                    }
                }
        }
    }
}

@Composable
private fun AppGroupHeader(
    appName: String,
    packageName: String,
    androidWidgets: AndroidWidgets,
) {
    val icon by produceState<ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) { androidWidgets.loadAppIcon(packageName)?.asImageBitmap() }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                contentScale = ContentScale.Fit,
            )
        }
        BasicText(
            appName,
            style = Mono.copy(color = Palette.accent, fontSize = TextSize.Item),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WidgetOptionRow(
    option: AndroidWidgetOption,
    androidWidgets: AndroidWidgets,
    onClick: () -> Unit,
) {
    val preview by produceState<ImageBitmap?>(null, option.info.provider) {
        value = withContext(Dispatchers.IO) { androidWidgets.loadPreview(option.info)?.asImageBitmap() }
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .frame(1.dp, Palette.border, Palette.background)
                .clickable(onClick = onClick)
                .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        preview?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.widthIn(max = 96.dp).height(56.dp),
                contentScale = ContentScale.Fit,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                option.label,
                style = Mono.copy(fontSize = TextSize.Body),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                "${option.cells.first}×${option.cells.second}",
                style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            )
        }
    }
}
