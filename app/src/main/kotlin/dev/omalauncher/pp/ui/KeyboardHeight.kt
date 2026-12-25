package dev.omalauncher.pp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.KeyboardSink
import dev.omalauncher.pp.ui.Mark

/** Android gives a window opened over a shown keyboard that keyboard's insets until it has hidden it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ownKeyboardHeight(sink: KeyboardSink?): Int {
    val density = LocalDensity.current
    val height = WindowInsets.imeAnimationTarget.getBottom(density) - WindowInsets.navigationBars.getBottom(density)
    return if (sink?.wanted == true) height.coerceAtLeast(0) else 0
}

/** Android gives a focused button the key that comes before the window has the keyboard, like the Enter that opened it. */
@Composable
internal fun KeyboardButton(
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .padding(12.dp)
            .size(40.dp)
            .background(Palette.overlay, CircleShape)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Mark("⌨", "keyboard", Palette.foreground)
    }
}
