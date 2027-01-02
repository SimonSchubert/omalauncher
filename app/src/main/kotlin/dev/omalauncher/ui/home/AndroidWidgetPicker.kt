package dev.omalauncher.ui.home

import android.appwidget.AppWidgetProviderInfo
import android.content.pm.LauncherApps
import android.annotation.SuppressLint
import android.os.Build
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.widgets.WidgetGridGeometry
import dev.omalauncher.widgets.AndroidWidgets
import dev.omalauncher.widgets.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class WidgetPickerEntry(
    val packageName: String,
    val info: AppWidgetProviderInfo,
    val title: String,
    val appName: String,
    val description: String?,
    val size: Pair<Int, Int>,
    val profileKey: String? = null,
) {
    val groupKey: String get() = profileKey?.let { "$packageName@$it" } ?: packageName
}

internal fun groupWidgetPickerEntries(entries: List<WidgetPickerEntry>): List<Pair<String, List<WidgetPickerEntry>>> {
    return entries.groupBy { it.groupKey }.entries
        .sortedWith(compareBy<Map.Entry<String, List<WidgetPickerEntry>>>(
            { it.value.first().appName.trim().lowercase() },
            { it.key.lowercase() },
            { it.key },
        ))
        .map { it.key to it.value }
}

@SuppressLint("NewApi")
internal fun pickerDescription(info: AppWidgetProviderInfo, api: Int, context: android.content.Context): CharSequence? =
    if (api >= Build.VERSION_CODES.S) runCatching { info.loadDescription(context) }.getOrNull()?.takeIf { it.isNotBlank() } else null

internal fun pickerSizeLabel(size: Pair<Int, Int>): String = "${size.first}×${size.second}"

@Composable
@SuppressLint("NewApi")
internal fun AndroidWidgetPicker(
    providers: List<AppWidgetProviderInfo>,
    androidWidgets: AndroidWidgets,
    screen: Screen,
    geometry: WidgetGridGeometry?,
    onSelect: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val entries by produceState<List<WidgetPickerEntry>>(emptyList(), providers, screen, geometry) {
        value = withContext(Dispatchers.IO) {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            providers.map { info ->
                val packageName = info.provider.packageName
                val profile = info.profile
                val appName = runCatching {
                    val pm = context.packageManager
                    val name = launcherApps.getApplicationInfo(packageName, 0, profile).loadLabel(pm)
                    pm.getUserBadgedLabel(name, profile).toString()
                }.getOrDefault(packageName)
                val title = runCatching { info.loadLabel(context.packageManager).toString() }.getOrDefault(appName)
                WidgetPickerEntry(
                    packageName, info, title, appName,
                    pickerDescription(info, Build.VERSION.SDK_INT, context)?.toString(),
                    androidWidgets.providerSize(info, screen, geometry).target,
                    profile.toString(),
                )
            }
        }
    }
    val needle = query.trim()
    val filtered = entries.filter {
        needle.isEmpty() || it.title.contains(needle, true) || it.appName.contains(needle, true) ||
            it.description.orEmpty().contains(needle, true)
    }
    val groups = groupWidgetPickerEntries(filtered)
    val searchDescription = stringResource(R.string.files_search)

    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.home_add_android_widget), style = Mono.copy(fontSize = TextSize.Title))
        BasicTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            textStyle = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item),
            cursorBrush = SolidColor(Palette.accent),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Palette.background).padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics { contentDescription = searchDescription },
            decorationBox = { inner -> Box {
                if (query.isEmpty()) BasicText(stringResource(R.string.files_search), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Item))
                inner()
            } },
        )
        if (groups.isEmpty()) BasicText(stringResource(R.string.files_no_matches), style = Mono.copy(color = Palette.muted))
        else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.forEach { (groupKey, appEntries) ->
                val appName = appEntries.first().appName
                item(key = "app:$groupKey") {
                    AppGroupHeader(appName, appEntries.first().info)
                }
                items(appEntries, key = { "widget:${it.groupKey}:${it.info.provider.flattenToString()}" }) { entry ->
                    WidgetProviderRow(entry) { onSelect(entry.info) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.store_cancel), Palette.muted, onClick = onDismiss)
        }
    }
}

@Composable
private fun AppGroupHeader(appName: String, info: AppWidgetProviderInfo) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, info.provider.packageName, info.profile) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val icon = context.getSystemService(LauncherApps::class.java)
                    .getApplicationInfo(info.provider.packageName, 0, info.profile)
                    .loadUnbadgedIcon(pm)
                pm.getUserBadgedIcon(icon, info.profile).toBitmap().asImageBitmap()
            }.getOrNull()
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)
        .semantics { contentDescription = appName }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        bitmap?.let { Image(it, appName, Modifier.size(28.dp)) }
        BasicText(appName, style = Mono.copy(color = Palette.accent, fontSize = TextSize.Item))
    }
}

@Composable
private fun WidgetProviderRow(entry: WidgetPickerEntry, onClick: () -> Unit) {
    val context = LocalContext.current
    val info = entry.info
    val bitmap by produceState<ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            val density = context.resources.displayMetrics.densityDpi
            val drawable = runCatching { info.loadPreviewImage(context, density) }.getOrNull()
                ?: runCatching { info.loadIcon(context, density) }.getOrNull()
            runCatching { drawable?.toBitmap()?.asImageBitmap() }.getOrNull()
        }
    }
    val size = pickerSizeLabel(entry.size)
    val a11y = listOfNotNull(entry.title, entry.appName, size, entry.description)
        .joinToString(", ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.background)
            .clickable(onClick = onClick).semantics { contentDescription = a11y }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (bitmap != null) Image(bitmap!!, a11y, Modifier.size(64.dp))
        else Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Palette.surface), contentAlignment = Alignment.Center) {
            BasicText(entry.title.take(1).uppercase(), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title))
        }
        Column {
            BasicText(entry.title, style = Mono.copy(fontSize = TextSize.Item), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(size, style = Mono.copy(color = Palette.muted))
            entry.description?.let { BasicText(it, style = Mono.copy(color = Palette.muted), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}
