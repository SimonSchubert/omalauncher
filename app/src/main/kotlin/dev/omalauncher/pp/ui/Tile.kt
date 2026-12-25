package dev.omalauncher.pp.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.widgets.TileLook
import dev.omalauncher.pp.widgets.render.frost

val LocalTileOpacity = compositionLocalOf<Double?> { null }

@Composable
fun Modifier.tile(focused: Boolean = false, look: TileLook = TileLook.DEFAULT): Modifier =
    frost(if (LauncherStyle.style[Style.TILE_FROST]) Style.TILE_FROST_DP else 0.0) { 16f * LauncherStyle.cornerScale }.frame(
        when {
            focused -> LauncherStyle.focusWidth
            look.border -> LauncherStyle.borderWidth
            else -> 0.dp
        },
        if (focused) LauncherStyle.focusBorder else LauncherStyle.tileBorder,
        (look.opacity ?: LocalTileOpacity.current)?.let { Palette.background.copy(alpha = it.toFloat()) } ?: Palette.glass,
    )
