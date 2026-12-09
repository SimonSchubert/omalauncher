package dev.omalauncher.ui.home

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.AppWidgetCatalog
import dev.omalauncher.R
import dev.omalauncher.sizeWidget
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.tile
import dev.omalauncher.widgets.AndroidWidget

private class WidgetHostHolder {
    var container: FrameLayout? = null

    fun clearFocus() {
        container?.let { if (it.hasFocus()) it.clearFocus() }
    }
}

// Compose detaches a node's modifiers before its children; clearing focus here prevents AndroidView removal from crashing focus traversal.
private class WidgetLeavingElement(
    private val holder: WidgetHostHolder,
) : ModifierNodeElement<WidgetLeavingNode>() {
    override fun create() = WidgetLeavingNode(holder)

    override fun update(node: WidgetLeavingNode) {
        node.holder = holder
    }

    override fun equals(other: Any?) = other is WidgetLeavingElement && other.holder === holder

    override fun hashCode() = System.identityHashCode(holder)
}

private class WidgetLeavingNode(
    var holder: WidgetHostHolder,
) : Modifier.Node() {
    override fun onDetach() {
        holder.clearFocus()
    }
}

@Composable
internal fun AppWidgetTile(
    widget: AndroidWidget,
    catalog: AppWidgetCatalog,
    focused: Boolean,
    modifier: Modifier,
) {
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
        Box(modifier.tile(focused).padding(8.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(widget.label, style = Mono.copy(textAlign = TextAlign.Center))
                BasicText(
                    stringResource(R.string.home_widget_app_gone),
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center),
                )
            }
        }
        return
    }
    val holder = remember(widget.id, info) { WidgetHostHolder() }
    Box(modifier.then(WidgetLeavingElement(holder)).then(outline)) {
        key(widget.id, info) {
            AndroidView(
                factory = { context ->
                    val frame = FrameLayout(context)
                    holder.container = frame
                    val view =
                        catalog.createView(context, widget.id, info).apply {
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
                    frame.addView(
                        view,
                        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                    )
                    frame
                },
                onRelease = { frame ->
                    if (holder.container === frame) holder.container = null
                    frame.removeAllViews()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
