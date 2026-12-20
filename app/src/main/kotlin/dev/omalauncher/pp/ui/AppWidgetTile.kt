package dev.omalauncher.pp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.content.Context
import dev.omalauncher.pp.AddWidgetActivity
import dev.omalauncher.pp.AppWidgetCatalog
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.sizeWidget
import dev.omalauncher.pp.widgets.AndroidWidget
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette

/**
 * One of the phone's apps' widgets on home, drawn by its app. Taps reach it; a long press lifts it like any tile,
 * and the touch it had is cancelled. Once its app is gone, its name says so, until it's removed. One restored from
 * a backup isn't bound on this phone yet: a tap adds it again with [onRestore], in its cell.
 */
@Composable
internal fun AppWidgetTile(
    widget: AndroidWidget,
    catalog: AppWidgetCatalog,
    focused: Boolean,
    modifier: Modifier,
    onRestore: () -> Unit,
) {
    // Asked again when the apps' widgets change: an update may bring new layouts, and an app removed takes its widget.
    val info = remember(widget.id, catalog.providers) { catalog.info(widget.id) }
    val outline =
        Modifier.drawWithContent {
            drawContent()
            if (focused) {
                val w = LauncherStyle.focusWidth.toPx()
                drawRect(LauncherStyle.focusBorder, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
            }
        }
    if (info == null) {
        val restorable = remember(widget.provider, catalog.providers) { catalog.provider(widget.provider) != null }
        val tap = if (restorable) Modifier.pointerInput(widget.key) { detectTapGestures(onTap = { onRestore() }) } else Modifier
        Box(modifier.tile(focused).then(tap).padding(8.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(widget.label, style = Mono.copy(textAlign = TextAlign.Center))
                BasicText(
                    stringResource(if (restorable) R.string.fork_app_widget_restore else R.string.fork_app_widget_gone),
                    style = Mono.copy(color = if (restorable) Palette.accent else Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center),
                )
            }
        }
        return
    }
    key(info) {
        AndroidView(
            factory = { context ->
                catalog.createView(context, widget.id, info).apply {
                    // Its size in dp as last told, so it's told again only when the tile's size changes.
                    var told = 0f to 0f
                    addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
                        val d = v.resources.displayMetrics.density
                        val size = (r - l) / d to (b - t) / d
                        if (size.first > 0f && size.second > 0f && size != told) {
                            told = size
                            sizeWidget(this, size.first, size.second)
                        }
                    }
                }
            },
            modifier = modifier.then(outline),
        )
    }
}

/** Adds [widget] again, in its cell, when it isn't bound on this phone (it came from a backup) and its app offers it. */
internal fun restoreAndroidWidget(
    context: Context,
    runtime: Runtime,
    widget: AndroidWidget,
) {
    val catalog = runtime.appWidgets
    if (catalog.info(widget.id) != null || catalog.provider(widget.provider) == null) return
    AddWidgetActivity.start(context, widget.provider, widget.page, replacing = widget.key)
}
