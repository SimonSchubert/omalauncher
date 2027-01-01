package dev.omalauncher.ui.store

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BackTitle
import dev.omalauncher.ui.PanelPadding
import dev.omalauncher.ui.home.WidgetTile
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.lang.text
import dev.omalauncher.widgets.render.WidgetScreen
import dev.omalauncher.widgets.runtime.WidgetInstance

@Composable
internal fun StoreShot(
    spec: WidgetSpec,
    instance: WidgetInstance,
    wholeScreen: Boolean,
) {
    if (!wholeScreen) {
        WidgetTile(spec, instance, spec.size, false, Modifier.fillMaxSize(), {}, emptyList(), null, {}, {})
        return
    }
    val title = instance.program.screenTitle?.let { instance.eval(it, instance.root, "title").text() } ?: spec.name
    Column(Modifier.fillMaxSize().background(Palette.background).padding(PanelPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotEmpty()) BackTitle(title, null)
        WidgetScreen(instance, Modifier.weight(1f).fillMaxWidth())
    }
}
