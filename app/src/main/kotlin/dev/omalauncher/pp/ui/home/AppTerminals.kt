package dev.omalauncher.pp.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.ui.ExtraKeys
import dev.omalauncher.pp.ui.KeyboardSink
import dev.omalauncher.pp.ui.extraKeysWanted
import dev.omalauncher.pp.widgets.WidgetSpec
import dev.omalauncher.pp.widgets.runtime.WidgetInstance

@Composable
internal fun OwlAppWithTerminals(
    runtime: Runtime,
    spec: WidgetSpec,
    instance: WidgetInstance,
) {
    val terminals = runtime.terminals
    var sink by remember { mutableStateOf<KeyboardSink?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LifecycleResumeEffect(sink, instance) {
        if (!terminals.typingIn(instance)) terminals.deactivate()
        terminals.keyboard = sink
        onPauseOrDispose {
            sink?.hide()
            if (terminals.typingIn(instance)) terminals.deactivate()
        }
    }
    Box(
        Modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .pointerInput(terminals) {
                awaitEachGesture { terminals.pressAt(origin + awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position) }
            },
    ) {
        AndroidView(
            factory = { KeyboardSink(it, runtime.keyboard).also { view -> sink = view } },
            onRelease = { if (terminals.keyboard === it) terminals.keyboard = null },
            modifier = Modifier.size(1.dp),
        )
        OwlAppWindow(spec, instance) {
            if (terminals.active != null && extraKeysWanted()) {
                ExtraKeys(runtime, Modifier.onGloballyPositioned { terminals.extraKeys = it.boundsInWindow() })
            }
        }
    }
}
