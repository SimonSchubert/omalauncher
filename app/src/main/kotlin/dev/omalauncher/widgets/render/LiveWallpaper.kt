package dev.omalauncher.widgets.render

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.LocalScreenShape
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.runtime.WidgetInstance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val SETTLED_MS = 250L

private const val FIRST_DRAWS_MS = 100L

private const val IMAGES_TIMEOUT_MS = 3_000L

@Composable
internal fun LiveWallpaper(
    engine: WidgetEngine,
    program: Program?,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    still: @Composable () -> Unit,
) {
    val saving by produceState(true, engine) { engine.batterySaver.collect { value = it } }
    val bounds = remember { MutableStateFlow(Rect.Zero) }
    var settled by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    val hidden by rememberUpdatedState(covered)
    val playing = remember { { settled && started && !hidden } }
    LifecycleStartEffect(Unit) {
        started = true
        onStopOrDispose { started = false }
    }
    LaunchedEffect(bounds) {
        bounds.collectLatest {
            settled = false
            if (it.isEmpty) return@collectLatest
            delay(SETTLED_MS)
            settled = true
        }
    }
    val instance by produceState<WidgetInstance?>(null, engine, program, saving) {
        value = null
        if (program == null || saving) return@produceState
        snapshotFlow(playing).first { it }
        val playingNow = engine.playWallpaper(program, playing)
        value = playingNow
        awaitDispose { playingNow.stop().invoke() }
    }
    Box(modifier.onGloballyPositioned { bounds.value = it.boundsInWindow() }) {
        still()
        instance?.takeUnless { it.stopped }?.let { Playing(it, playing, Modifier.matchParentSize()) }
    }
}

@Composable
private fun Playing(
    instance: WidgetInstance,
    playing: () -> Boolean,
    modifier: Modifier,
) {
    val drawn by produceState(false, instance) {
        snapshotFlow { instance.loaded() }.first { it }
        withTimeoutOrNull(IMAGES_TIMEOUT_MS) {
            delay(FIRST_DRAWS_MS)
            while (!instance.imagesDecoded()) delay(FIRST_DRAWS_MS)
        }
        value = true
    }
    val opacity = animateFloatAsState(if (drawn) 1f else 0f)
    BoxWithConstraints(
        modifier
            .clearAndSetSemantics {}
            .graphicsLayer {
                alpha = opacity.value
                clip = true
                compositingStrategy = CompositingStrategy.Offscreen
            }.background(Palette.background),
    ) {
        val metrics = LocalResources.current.displayMetrics
        val shrink = constraints.maxWidth.toFloat() / minOf(metrics.widthPixels, metrics.heightPixels)
        CompositionLocalProvider(
            LocalDensity provides Density(metrics.density * shrink, LocalDensity.current.fontScale),
            LocalScreenShape provides LocalScreenShape.current.shrunk(shrink),
            LocalHomeCovered provides { !playing() },
        ) {
            WallpaperContent(instance)
        }
    }
}
