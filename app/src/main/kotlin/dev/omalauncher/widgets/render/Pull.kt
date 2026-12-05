package dev.omalauncher.widgets.render

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.Palette
import dev.omalauncher.widgets.lang.Action
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.runtime.WidgetInstance
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PULL_DP = 72f

private const val START_MS = 400L

private const val MIN_MS = 600L
private const val MAX_MS = 30_000L

@Composable
internal fun pullToRefresh(
    action: Action,
    env: Env,
    inst: WidgetInstance,
): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val threshold = PULL_DP * density
    val run by rememberUpdatedState { action.run(env, emptyList()) }
    val painter = rememberVectorPainter(Icons.Refresh)
    val state = remember { PullState() }
    val connection =
        remember(threshold, inst) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y >= 0f || state.distance <= 0f || state.refreshing) return Offset.Zero
                    state.settling?.cancel()
                    val before = state.distance
                    state.distance = (before + available.y).coerceAtLeast(0f)
                    return Offset(0f, state.distance - before)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    // Android reports a mouse wheel as user input too, but no fling follows it to let go.
                    if (source != NestedScrollSource.UserInput || available.y <= 0f || state.refreshing || !state.pressed) return Offset.Zero
                    state.settling?.cancel()
                    state.distance = (state.distance + available.y / 2).coerceAtMost(threshold * 1.5f)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (state.distance <= 0f || state.refreshing) return Velocity.Zero
                    if (state.distance < threshold) {
                        state.settling = scope.launch { state.settle(0f) }
                        return available
                    }
                    state.refreshing = true
                    val started = SystemClock.uptimeMillis()
                    run()
                    scope.launch {
                        val spinning =
                            launch {
                                state.spin.snapTo(0f)
                                state.spin.animateTo(360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
                            }
                        try {
                            state.settle(threshold * 0.75f)
                            if (withTimeoutOrNull(START_MS) { snapshotFlow { inst.fetching() }.first { it } } != null) {
                                withTimeoutOrNull(MAX_MS) { snapshotFlow { inst.fetching() }.first { !it } }
                            }
                            delay(MIN_MS - (SystemClock.uptimeMillis() - started))
                            state.settle(0f)
                        } finally {
                            // Runs cancelled too, when the node goes: nothing here may suspend.
                            state.refreshing = false
                            spinning.cancel()
                        }
                    }
                    return available
                }
            }
        }
    val touches =
        Modifier.pointerInput(state) {
            awaitPointerEventScope {
                while (true) state.pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
            }
        }
    return touches.nestedScroll(connection).graphicsLayer().drawWithContent {
        drawContent()
        val d = state.distance
        if (d <= 0f) return@drawWithContent
        val disc = 36.dp.toPx()
        val icon = 20.dp.toPx()
        val progress = (d / threshold).coerceAtMost(1f)
        val angle = if (state.refreshing) state.spin.value else progress * 270f
        val ready = state.refreshing || d >= threshold
        clipRect {
            translate(size.width / 2 - disc / 2, d - disc) {
                drawCircle(Palette.surface, disc / 2, Offset(disc / 2, disc / 2), alpha = progress)
                rotate(angle, Offset(disc / 2, disc / 2)) {
                    translate((disc - icon) / 2, (disc - icon) / 2) {
                        with(painter) { draw(Size(icon, icon), progress, ColorFilter.tint(if (ready) Palette.accent else Palette.muted)) }
                    }
                }
            }
        }
    }.graphicsLayer()
}

private class PullState {
    var distance by mutableFloatStateOf(0f)
    var refreshing by mutableStateOf(false)

    val spin = Animatable(0f)

    var settling: Job? = null

    var pressed = false

    suspend fun settle(to: Float) = animate(distance, to) { v, _ -> distance = v }
}
