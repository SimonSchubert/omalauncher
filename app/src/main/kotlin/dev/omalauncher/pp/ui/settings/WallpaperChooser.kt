package dev.omalauncher.pp.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.pp.theme.OmarchyWallpaperService
import dev.omalauncher.pp.theme.ThemeStore
import dev.omalauncher.pp.theme.WallpaperPick
import dev.omalauncher.pp.theme.WallpaperPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class WallpaperChooser(
    private val context: Context,
    private val store: ThemeStore,
    private val scope: CoroutineScope,
) {
    fun askAndroid(place: WallpaperPlace) {
        try {
            context.startActivity(store.liveWallpaperIntent(place))
        } catch (e: ActivityNotFoundException) {
            Log.w("wallpaper", "this phone has no live wallpaper picker", e)
        }
    }

    fun choose(
        place: WallpaperPlace,
        next: WallpaperPick,
    ) {
        val shown = place in store.wallpaperShown
        scope.launch {
            store.setWallpaper(place, next)
            if (!shown && (place == WallpaperPlace.Lock || next is WallpaperPick.Animated)) askAndroid(place)
        }
    }
}

@Composable
internal fun rememberWallpaperChooser(store: ThemeStore): WallpaperChooser {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(store) {
        scope.launch { store.refreshLiveWallpaper() }
        onPauseOrDispose { }
    }
    LaunchedEffect(store) { OmarchyWallpaperService.drawnOn.collect { store.refreshLiveWallpaper() } }
    return remember(context, store, scope) { WallpaperChooser(context, store, scope) }
}
