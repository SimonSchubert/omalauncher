package dev.omalauncher.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.apps.AppHit
import dev.omalauncher.apps.allApps
import dev.omalauncher.apps.icons
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.PanelSearchField
import java.text.Collator

@Composable
internal fun AppPickDialog(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onPick: (AppHit) -> Unit,
) = DialogFrame(onDismiss) {
    var query by remember { mutableStateOf("") }
    val apps = allApps(runtime)
    val sorted = remember(apps) { apps.distinctBy { it.key }.sortedWith(compareBy(Collator.getInstance()) { it.label }) }
    val found = remember(sorted, query) { sorted.filter { (it.alias ?: it.label).contains(query.trim(), ignoreCase = true) } }
    PanelSearchField(query, { query = it }, stringResource(R.string.files_search), onSearch = { found.firstOrNull()?.let(onPick) }, autoCorrect = false)
    LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
        items(found, key = { it.key }) { app ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(app) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val mono = LauncherStyle.monochromeIcons
                val icon = app.icons(runtime).let { (color, mask) -> if (mono) mask else color }
                Box(Modifier.padding(end = 12.dp).size(28.dp)) {
                    icon?.let { Image(it, null, Modifier.size(28.dp), colorFilter = if (mono) ColorFilter.tint(Palette.accent) else null) }
                }
                BasicText(app.spoken, style = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
