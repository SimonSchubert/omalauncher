package dev.omalauncher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import dev.omalauncher.system.AppLanguage

/**
 * Android lays out left to right without supportsRtl, which the manifest leaves off: a phone in a right-to-left
 * language the launcher has no text for shows English, left to right.
 */
@Composable
fun LauncherDirection(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides if (AppLanguage.rightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr, content = content)
}

@Composable
fun LeftToRight(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
