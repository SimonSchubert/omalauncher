package dev.omalauncher.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.widgets.render.frost

val LocalTileOpacity = compositionLocalOf<Double?> { null }

@Composable
fun Modifier.tile(
    focused: Boolean = false,
    radius: Dp? = null,
): Modifier {
    val frostDp = if (LauncherStyle.style[Style.TILE_FROST]) Style.TILE_FROST_DP else 0.0
    val width = if (focused) LauncherStyle.focusWidth else LauncherStyle.borderWidth
    val color = if (focused) LauncherStyle.focusBorder else LauncherStyle.tileBorder
    val fill = LocalTileOpacity.current?.let { Palette.background.copy(alpha = it.toFloat()) } ?: Palette.glass
    return if (radius == null) {
        frost(frostDp) { 16f * LauncherStyle.cornerScale }.frame(width, color, fill)
    } else {
        frost(frostDp) { radius.value }.frame(width, color, fill, radius, scaled = false)
    }
}
