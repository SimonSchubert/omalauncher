package dev.omalauncher.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.widgets.render.frost

val LocalTileOpacity = compositionLocalOf<Double?> { null }

@Composable
fun Modifier.tile(focused: Boolean = false): Modifier =
    frost(if (LauncherStyle.style[Style.TILE_FROST]) Style.TILE_FROST_DP else 0.0) { 16f * LauncherStyle.cornerScale }.frame(
        if (focused) LauncherStyle.focusWidth else LauncherStyle.borderWidth,
        if (focused) LauncherStyle.focusBorder else LauncherStyle.tileBorder,
        LocalTileOpacity.current?.let { Palette.background.copy(alpha = it.toFloat()) } ?: Palette.glass,
    )
