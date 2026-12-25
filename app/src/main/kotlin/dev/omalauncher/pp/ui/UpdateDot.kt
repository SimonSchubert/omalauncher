package dev.omalauncher.pp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.Palette

@Composable
internal fun UpdateDot(modifier: Modifier = Modifier) = Box(modifier.size(8.dp).background(Palette.red, CircleShape))
