package dev.omalauncher.pp.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.graphics.drawWallpaper
import dev.omalauncher.pp.theme.ForkStyle
import dev.omalauncher.pp.theme.HomeWallpaperCover
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.OmarchyTheme
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.theme.ThemeStore
import dev.omalauncher.pp.theme.WallpaperPick
import dev.omalauncher.pp.theme.WallpaperPlace
import dev.omalauncher.pp.theme.wallpaperOn
import dev.omalauncher.pp.widgets.Screen
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.render.Backdrop
import dev.omalauncher.pp.widgets.render.LocalHomeCovered
import dev.omalauncher.pp.widgets.render.WallpaperContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
            val home = runtime.style.style.wallpaperOn(WallpaperPlace.Home)
            PageBackgroundInputs(
                shownSlots,
                shownSlots.flatten().associateWith { runtime.widgets.home.background(shownScreen, it) },
                runtime.themes.current,
                runtime.widgets.wallpapers().mapTo(HashSet()) { it.file.name },
                (home as? WallpaperPick.Animated)?.file,
                runtime.themes.liveWallpaperActive,
            )
        }.collectLatest { inputs ->
            state.slotBackgrounds =
                if (inputs.names.values.all { it == null }) {
                    inputs.slots.map { null }
                } else {
                    withContext(Dispatchers.IO) {
                        inputs.slots.map { pages ->
                            slotBackground(pages) { page ->
                                resolvePageBackground(inputs.names[page], inputs.wallpapers, runtime.themes::pageImage, inputs.commonAnimated, inputs.live)
                            }
                        }
                    }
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

private data class PageBackgroundInputs(
    val slots: List<List<Int>>,
    val names: Map<Int, String?>,
    val theme: OmarchyTheme?,
    val wallpapers: Set<String>,
    val commonAnimated: String?,
    val live: Boolean,
)

internal fun showsPageBackdrop(state: LauncherState): Boolean = state.slotBackgrounds.any { it != null }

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
                { pageBackdropFile(state.slotBackgrounds, slot, runtime.themes.backdrop, showsPageBackdrop(state)) },
                { state.wallpaperOffset },
                {
                    if (slide) {
                        pageBackdropShift(state.slotBackgrounds, slot, state.slotPosition, true, !runtime.themes.liveWallpaperActive, showsPageBackdrop(state)) *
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
    val engine = runtime.widgets
    val images = remember(context) { PageBackgroundImages(context) }
    val slide by rememberUpdatedState(pageBackgroundsSlide())
    val onScreen =
        remember(state) {
            derivedStateOf {
                backdropLayers(state.slotBackgrounds, state.slotPosition, slide) { true }
                    .mapNotNullTo(HashSet()) { (it.background as? PageBackground.Animated)?.file }
            }
        }
    val wallpapers =
        remember(engine, state, onScreen) {
            PageWallpapers<WidgetEngine.Wallpaper>(
                start = { file, current -> engine.newWallpaper(file, current) { engine.visible && !(state.homeCovered || engine.openScreen != null) && file in onScreen.value } },
                stop = { it.instance.stop()() },
            )
        }
    val covered = remember(engine, state) { { state.homeCovered || engine.openScreen != null } }
    DisposableEffect(wallpapers) { onDispose { wallpapers.stopAll() } }
    LaunchedEffect(images, state) {
        snapshotFlow { state.nearBackgrounds().mapNotNullTo(HashSet()) { (it as? PageBackground.Image)?.file } }
            .collectLatest { images.keep(it) }
    }
    LaunchedEffect(wallpapers, state) {
        combine(
            snapshotFlow { state.nearBackgrounds().mapNotNullTo(HashSet()) { (it as? PageBackground.Animated)?.file } },
            engine.wallpaperEdits(),
        ) { files, _ -> files }
            .collectLatest { wallpapers.keep(it) }
    }
    val all =
        remember(state, images, wallpapers) {
            derivedStateOf {
                backdropLayers(state.slotBackgrounds, state.slotPosition, slide) {
                    when (it) {
                        is PageBackground.Image -> images.has(it.file)
                        is PageBackground.Animated -> wallpapers.has(it.file)
                    }
                }
            }
        }
    val layers =
        remember(runtime, all) {
            derivedStateOf { if (runtime.themes.commonImage() == null) withoutCommon(all.value) else all.value }
        }
    LaunchedEffect(engine, runtime, all) {
        snapshotFlow { engine.visible && runtime.themes.liveWallpaperActive && commonCovered(all.value) }
            .distinctUntilChanged()
            .collect { HomeWallpaperCover.covered = it }
    }
    DisposableEffect(Unit) { onDispose { HomeWallpaperCover.covered = false } }
    val stack by remember(layers) { derivedStateOf { layers.value.map { it.background } } }
    Box(Modifier.fillMaxSize()) {
        for (background in stack) {
            key(background) {
                fun layer() = layers.value.firstOrNull { it.background == background }
                val wallpaper = (background as? PageBackground.Animated)?.let { wallpapers.get(it.file) }
                if (wallpaper != null) {
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            val shown = layer()
                            alpha = shown?.alpha ?: 0f
                            translationX = (shown?.shift ?: 0f) * state.slideWidth(size.width)
                        }.background(Palette.background),
                    ) {
                        key(wallpaper) { CompositionLocalProvider(LocalHomeCovered provides covered) { WallpaperContent(wallpaper.instance) } }
                    }
                } else {
                    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                        val shown = layer() ?: return@Canvas
                        val image = (background as? PageBackground.Image)?.let { images.get(it.file) } ?: runtime.themes.commonImage() ?: return@Canvas
                        translate(left = shown.shift * state.slideWidth(size.width)) { drawWallpaper(image, state.wallpaperOffset, shown.alpha) }
                    }
                }
            }
        }
    }
}

private fun LauncherState.nearBackgrounds(): List<PageBackground> {
    val at = slotPosition.roundToInt()
    return (at - 1..at + 1).mapNotNull { slotBackgrounds.getOrNull(it) }
}

private fun ThemeStore.commonImage(): ImageBitmap? = if (liveWallpaperActive) null else wallpaper
