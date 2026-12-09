package dev.omalauncher.ui.home

import android.content.ComponentName
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.AdapterViewAnimator
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.AddWidgetActivity
import dev.omalauncher.AppWidgetCatalog
import dev.omalauncher.R
import dev.omalauncher.sizeWidget
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.tile
import dev.omalauncher.widgets.AndroidWidget

internal class WidgetHostHolder {
    var container: FrameLayout? = null

    fun clearFocus() {
        container?.let { if (it.hasFocus()) it.clearFocus() }
    }
}

// Compose detaches a node's modifiers before its children; clearing focus here prevents AndroidView removal from crashing focus traversal.
internal class WidgetLeavingElement(
    private val holder: WidgetHostHolder,
) : ModifierNodeElement<WidgetLeavingNode>() {
    override fun create() = WidgetLeavingNode(holder)

    override fun update(node: WidgetLeavingNode) {
        node.holder = holder
    }

    override fun equals(other: Any?) = other is WidgetLeavingElement && other.holder === holder

    override fun hashCode() = System.identityHashCode(holder)
}

internal class WidgetLeavingNode(
    var holder: WidgetHostHolder,
) : Modifier.Node() {
    override fun onDetach() {
        holder.clearFocus()
    }
}

internal fun containsScrollableWidgetView(view: View): Boolean {
    if (view is AbsListView || view is AdapterViewAnimator) return true
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            if (containsScrollableWidgetView(view.getChildAt(i))) return true
        }
    }
    return false
}

@Composable
internal fun EmbeddedAppWidget(
    id: Int,
    provider: ComponentName,
    label: String,
    catalog: AppWidgetCatalog,
    focused: Boolean,
    modifier: Modifier,
    onBind: ((Int, String) -> Unit)? = null,
    onScrollableChanged: ((Boolean) -> Unit)? = null,
    onHostView: ((View?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val info = remember(id, catalog.providers) { if (id >= 0) catalog.info(id) else null }
    val pendingProvider = remember(provider, catalog.providers) { if (id < 0) catalog.provider(provider) else null }
    val outline =
        Modifier.drawWithContent {
            drawContent()
            if (focused) {
                val w = LauncherStyle.focusWidth.toPx()
                drawRect(LauncherStyle.focusBorder, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
            }
        }
    if (id < 0 && pendingProvider != null && onBind != null) {
        Box(
            modifier
                .tile(focused)
                .clickable {
                    AddWidgetActivity.bind(context, pendingProvider.provider) { bound ->
                        if (bound != null) onBind(bound.first, catalog.label(bound.second))
                    }
                }
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(label, style = Mono.copy(textAlign = TextAlign.Center))
                BasicText(
                    stringResource(R.string.home_widget_tap_to_bind),
                    style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small, textAlign = TextAlign.Center),
                )
            }
        }
        return
    }
    if (info == null) {
        Box(modifier.tile(focused).padding(8.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(label, style = Mono.copy(textAlign = TextAlign.Center))
                BasicText(
                    stringResource(R.string.home_widget_app_gone),
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center),
                )
            }
        }
        return
    }
    val holder = remember(id, info) { WidgetHostHolder() }
    Box(modifier.then(WidgetLeavingElement(holder)).then(outline)) {
        key(id, info) {
            AndroidView(
                factory = { ctx ->
                    val frame = FrameLayout(ctx)
                    holder.container = frame
                    val view =
                        catalog.createView(ctx, id, info).apply {
                            var told = 0f to 0f
                            addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
                                val d = v.resources.displayMetrics.density
                                val size = (r - l) / d to (b - t) / d
                                if (size.first > 0f && size.second > 0f && size != told) {
                                    told = size
                                    sizeWidget(this, size.first, size.second)
                                }
                                onScrollableChanged?.invoke(containsScrollableWidgetView(v))
                            }
                        }
                    frame.addView(
                        view,
                        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                    )
                    onHostView?.invoke(view)
                    frame
                },
                onRelease = { frame ->
                    if (holder.container === frame) holder.container = null
                    onHostView?.invoke(null)
                    frame.removeAllViews()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun AppWidgetTile(
    widget: AndroidWidget,
    catalog: AppWidgetCatalog,
    focused: Boolean,
    modifier: Modifier,
    onBind: (Int, String) -> Unit = { _, _ -> },
) = EmbeddedAppWidget(
    id = widget.id,
    provider = widget.provider,
    label = widget.label,
    catalog = catalog,
    focused = focused,
    modifier = modifier,
    onBind = onBind,
)
