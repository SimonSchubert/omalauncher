package dev.omalauncher.pp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.widgets.render.WidgetKeybar
import dev.omalauncher.pp.widgets.runtime.WidgetInstance
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette

internal val KeyRowHeight = 40.dp
internal val KeyGap = 3.dp

val ExtraKeysHeight: Dp
    get() =
        KeyRowHeight * 2 + (LauncherStyle.style[Style.KEYBAR_BORDER_WIDTH].toFloat().dp + KeyGap) * 2 +
            LauncherStyle.style[Style.KEYBAR_GAPS_OUT].toFloat().dp

/** With a hardware keyboard, Gboard shows just a floating toolbar that counts as visible but takes no height. */
@Composable
fun extraKeysWanted(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    // The keyboard's slide-in animation changes the insets every frame.
    val docked by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return docked
}

/** Their nodes never take focus, so the soft keyboard stays up. */
@Composable
fun ExtraKeys(
    runtime: Runtime,
    modifier: Modifier = Modifier,
) {
    val widgets = runtime.widgets
    DisposableEffect(widgets) {
        widgets.keybarShown(true)
        onDispose { widgets.keybarShown(false) }
    }
    val inst = widgets.keybarInstance() ?: return
    WidgetKeybar(inst, modifier.fillMaxWidth())
}

@Composable
internal fun KeybarPreview(inst: WidgetInstance) {
    Box(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        WidgetKeybar(inst, Modifier.fillMaxWidth())
    }
}
