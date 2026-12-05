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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.R
import dev.omalauncher.ui.LauncherDirection
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.tile
import dev.omalauncher.widgets.AndroidWidgetItem
import dev.omalauncher.widgets.AndroidWidgets

/**
 * Renders a native Android AppWidget inside a home grid tile.
 *
 * Reuses the cached [dev.omalauncher.widgets.TileAppWidgetHostView] from [androidWidgets] across page swipes,
 * forwards tile dimensions so responsive widgets adapt on resize, and blocks widget touch handling while
 * [selected] (edit mode) is active so drag and resize handles work cleanly.
 */
@Composable
internal fun AndroidWidgetTile(
    item: AndroidWidgetItem,
    androidWidgets: AndroidWidgets,
    focused: Boolean,
    selected: Boolean,
    modifier: Modifier,
) {
    val hostView = remember(item.appWidgetId) { androidWidgets.viewFor(item.appWidgetId) }
    val density = LocalDensity.current
    Box(modifier.tile(focused)) {
        if (hostView == null) {
            LauncherDirection {
                Column(
                    Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BasicText(
                        item.label.ifBlank { item.provider.shortClassName },
                        style = Mono.copy(color = Palette.muted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        stringResource(R.string.home_android_widget_unavailable),
                        style = Mono.copy(color = Palette.red, fontSize = TextSize.Small),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            val containerHolder = remember(item.appWidgetId) { arrayOfNulls<FrameLayout>(1) }
            DisposableEffect(hostView) {
                onDispose {
                    val container = containerHolder[0]
                    if (container != null && hostView.parent === container) {
                        container.removeView(hostView)
                    }
                }
            }
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).also { container ->
                        containerHolder[0] = container
                        (hostView.parent as? ViewGroup)?.removeView(hostView)
                        container.addView(
                            hostView,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                update = { container ->
                    hostView.editing = selected
                    if (hostView.parent !== container) {
                        (hostView.parent as? ViewGroup)?.removeView(hostView)
                        container.addView(
                            hostView,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { size ->
                            val wDp = with(density) { size.width.toDp().value.toInt() }
                            val hDp = with(density) { size.height.toDp().value.toInt() }
                            hostView.updateSizeDp(wDp, hDp)
                        },
            )
        }
    }
}
