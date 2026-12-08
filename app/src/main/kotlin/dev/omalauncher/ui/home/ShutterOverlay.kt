package dev.omalauncher.ui.home

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.omalauncher.AddWidgetActivity
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.holdsKeys
import dev.omalauncher.widgets.Shortcut

private const val BLOCKED_AUTO_SHUTTER_PKG = "com.google.android.apps.maps"

internal fun triggerShutter(
    context: Context,
    runtime: Runtime,
    state: LauncherState,
    shortcut: Shortcut,
    forcePick: Boolean = false,
) {
    val shutters = runtime.widgets.shutters
    val catalog = runtime.appWidgets
    val binding = shutters.get(shortcut.key)
    if (!forcePick && binding != null && binding.widgetId >= 0 && catalog.info(binding.widgetId) != null) {
        state.openShutter = shortcut.key
        return
    }
    fun bindAndOpen(provider: android.content.ComponentName) {
        AddWidgetActivity.bind(context, provider) { bound ->
            if (bound != null) {
                shutters.bind(shortcut.key, bound.first, bound.second.provider, catalog.label(bound.second))
                state.openShutter = shortcut.key
            }
        }
    }
    if (!forcePick && binding?.provider != null && catalog.provider(binding.provider) != null) {
        bindAndOpen(binding.provider)
        return
    }
    val pkg = shortcut.component?.packageName
    val candidates = if (pkg != null && pkg != BLOCKED_AUTO_SHUTTER_PKG) catalog.providersFor(pkg) else emptyList()
    if (!forcePick && candidates.size == 1) {
        bindAndOpen(candidates[0].provider)
        return
    }
    state.pickingWidget =
        WidgetPick(
            packageName = if (candidates.isNotEmpty()) pkg else null,
            onPick = { info -> bindAndOpen(info.provider) },
        )
}

@Composable
internal fun ShutterOverlay(
    runtime: Runtime,
    state: LauncherState,
    shortcutKey: String,
    onDismiss: () -> Unit,
) {
    val shutters = runtime.widgets.shutters
    val binding = shutters.get(shortcutKey)
    val shortcut = runtime.widgets.shortcuts.items.firstOrNull { it.key == shortcutKey }
    if (binding == null || binding.widgetId < 0 || binding.provider == null) {
        onDismiss()
        return
    }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val info = remember(binding.widgetId, runtime.appWidgets.providers) { runtime.appWidgets.info(binding.widgetId) }
    val heightDp =
        remember(info) {
            val minDp = info?.minHeight?.let { it / context.resources.displayMetrics.density } ?: 220f
            minDp.coerceIn(180f, 380f).dp
        }
    val title = binding.label.ifEmpty { shortcut?.let(runtime::shortcutLabel).orEmpty() }

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(5f)
            .background(Palette.overlay)
            .focusProperties { canFocus = false }
            .clickable(onClick = onDismiss)
            .safeDrawingPadding()
            .padding(PanelGap),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .frame(2.dp, Palette.accent, Palette.background, radius = 20.dp)
                .pointerInput(Unit) { detectTapGestures {} }
                .holdsKeys()
                .padding(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    title,
                    style = Mono.copy(color = Palette.accent, fontSize = TextSize.Item),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (shortcut != null) {
                    BracketAction(stringResource(R.string.home_change_widget), Palette.foreground) {
                        onDismiss()
                        triggerShutter(context, runtime, state, shortcut, forcePick = true)
                    }
                }
                if (activity != null && info != null && runtime.appWidgets.reconfigurable(info)) {
                    BracketAction(stringResource(R.string.home_widget_settings), Palette.foreground) {
                        runtime.appWidgets.configure(activity, binding.widgetId, requestCode = 0)
                    }
                }
                BracketAction("×", Palette.muted) { onDismiss() }
            }
            Spacer(Modifier.height(8.dp))
            EmbeddedAppWidget(
                id = binding.widgetId,
                provider = binding.provider,
                label = title,
                catalog = runtime.appWidgets,
                focused = false,
                modifier = Modifier.fillMaxWidth().height(heightDp),
            )
        }
    }
}
