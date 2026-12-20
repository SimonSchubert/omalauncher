package dev.omalauncher.pp.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.graphics.drawWallpaper
import dev.omalauncher.pp.theme.ForkStyle
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.WallpaperPick
import dev.omalauncher.pp.theme.WallpaperPlace
import dev.omalauncher.pp.theme.wallpaperOn
import dev.omalauncher.pp.widgets.Screen
import dev.omalauncher.pp.widgets.render.Backdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun PublishPageBackgrounds(
    runtime: Runtime,
    state: LauncherState,
    screen: Screen,
    slots: List<List<Int>>,
    pager: PagerState,
) {
    val shownSlots by rememberUpdatedState(slots)
    val shownScreen by rememberUpdatedState(screen)
    LaunchedEffect(runtime, state) {
        snapshotFlow {
            val names = shownSlots.flatten().associateWith { runtime.widgets.home.background(shownScreen, it) }
            Triple(shownSlots, names, runtime.themes.current)
        }.collectLatest { (slots, names, _) ->
            state.slotBackgrounds =
                if (names.values.all { it == null }) {
                    slots.map { null }
                } else {
                    withContext(Dispatchers.IO) { slots.map { slotBackground(it) { page -> runtime.themes.pageImage(names[page])?.let(PageBackground::Image) } } }
                }
        }
    }
    LaunchedEffect(state, pager) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { state.slotPosition = it }
    }
    LaunchedEffect(state, pager) {
        snapshotFlow { pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing }.collect { state.slotWidth = it }
    }
}

private fun LauncherState.slideWidth(window: Float): Float = slotWidth.takeIf { it > 0 }?.toFloat() ?: window

internal fun showsPageBackdrop(
    runtime: Runtime,
    state: LauncherState,
): Boolean = state.slotBackgrounds.any { it != null } && runtime.style.style.wallpaperOn(WallpaperPlace.Home) !is WallpaperPick.Animated

@Composable
private fun pageBackgroundsSlide(): Boolean =
    LauncherStyle.style[ForkStyle.PAGE_BACKGROUNDS] == ForkStyle.SLIDE && !pagesCurl(LauncherStyle.pageTurn, reducedMotion())

@Composable
internal fun rememberPageBackdrops(
    runtime: Runtime,
    state: LauncherState,
): (Int) -> Backdrop {
    val slide by rememberUpdatedState(pageBackgroundsSlide())
    val width by rememberUpdatedState(LocalWindowInfo.current.containerSize.width)
    return remember(runtime, state) {
        { slot ->
            Backdrop(
                { pageBackdropFile(state.slotBackgrounds, slot, runtime.themes.backdrop, showsPageBackdrop(runtime, state)) },
                { state.wallpaperOffset },
                {
                    if (slide) {
                        pageBackdropShift(state.slotBackgrounds, slot, state.slotPosition, true, !runtime.themes.liveWallpaperActive, showsPageBackdrop(runtime, state)) *
                            state.slideWidth(width.toFloat())
                    } else {
                        0f
                    }
                },
            )
        }
    }
}

@Composable
internal fun PageBackdrop(
    runtime: Runtime,
    state: LauncherState,
) {
    val context = LocalContext.current
    val images = remember(context) { PageBackgroundImages(context) }
    LaunchedEffect(images, state) {
        snapshotFlow {
            val slots = state.slotBackgrounds
            val at = state.slotPosition.roundToInt()
            (at - 1..at + 1).mapNotNullTo(HashSet()) { (slots.getOrNull(it) as? PageBackground.Image)?.file }
        }.collectLatest { images.keep(it) }
    }
    val slide = pageBackgroundsSlide()
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val common = if (runtime.themes.liveWallpaperActive) null else runtime.themes.wallpaper
        val layers = backdropLayers(state.slotBackgrounds, state.slotPosition, slide) { it is PageBackground.Image && images.has(it.file) }
        for (layer in if (common == null) withoutCommon(layers) else layers) {
            val image = (layer.background as? PageBackground.Image)?.let { images.get(it.file) } ?: common ?: continue
            translate(left = layer.shift * state.slideWidth(size.width)) { drawWallpaper(image, state.wallpaperOffset, layer.alpha) }
        }
    }
}
