package dev.omalauncher.ui.home

import android.appwidget.AppWidgetProviderInfo
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import dev.omalauncher.R
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AndroidWidgetPicker(
    providers: List<AppWidgetProviderInfo>,
    onSelect: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val packageManager = context.packageManager
    val labeledProviders = remember(providers, packageManager) {
        providers.map { info ->
            val label = info.loadLabel(packageManager).toString()
            val appName = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(info.provider.packageName, 0)).toString()
            }.getOrDefault("")
            Triple(info, label, appName)
        }
    }
    val needle = query.trim()
    val filtered = labeledProviders.filter { (_, label, appName) ->
        needle.isEmpty() || label.contains(needle, ignoreCase = true) ||
            appName.contains(needle, ignoreCase = true)
    }.sortedBy { (_, label, _) -> label.lowercase() }

    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.home_add_android_widget), style = Mono.copy(fontSize = TextSize.Title))
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item),
            cursorBrush = SolidColor(Palette.accent),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Palette.background).padding(horizontal = 12.dp, vertical = 10.dp),
            decorationBox = { innerTextField ->
                Box {
                    if (query.isEmpty()) BasicText(stringResource(R.string.files_search), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Item))
                    innerTextField()
                }
            },
        )
        if (filtered.isEmpty()) {
            BasicText(stringResource(R.string.files_no_matches), style = Mono.copy(color = Palette.muted))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { (info, _, _) -> info.provider.flattenToString() }) { (info, title, appName) ->
                    WidgetProviderRow(info, title, appName) { onSelect(info) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.store_cancel), Palette.muted, onClick = onDismiss)
        }
    }
}

@Composable
private fun WidgetProviderRow(info: AppWidgetProviderInfo, title: String, appName: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            val density = context.resources.displayMetrics.densityDpi
            val drawable = runCatching { info.loadPreviewImage(context, density) }.getOrNull()
                ?: runCatching { info.loadIcon(context, density) }.getOrNull()
            runCatching { drawable?.toBitmap()?.asImageBitmap() }.getOrNull()
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Palette.background).clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (bitmap != null) Image(bitmap!!, title, Modifier.size(64.dp))
        else Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Palette.surface),
            contentAlignment = Alignment.Center) {
            BasicText(title.take(1).uppercase(), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title))
        }
        Column {
            BasicText(title, style = Mono.copy(fontSize = TextSize.Item), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(appName, style = Mono.copy(color = Palette.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
