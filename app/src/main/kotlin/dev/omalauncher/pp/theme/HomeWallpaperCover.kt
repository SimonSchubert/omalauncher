package dev.omalauncher.pp.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object HomeWallpaperCover {
    var covered: Boolean by mutableStateOf(false)
        internal set
}
