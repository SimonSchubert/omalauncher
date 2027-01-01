package dev.omalauncher.ui.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.omalauncher.ui.LauncherDirection
import dev.omalauncher.ui.home.LocalOffscreen
import dev.omalauncher.widgets.StoreDrawings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

private const val FRAMES_TO_DRAW = 2

private const val OWN_PICTURES_MS = 1_500L

private const val OFF_SCREEN_PX = 1 shl 14

@Composable
internal fun StoreDrawer(
    drawings: StoreDrawings,
    moving: () -> Boolean,
) {
    var now by remember { mutableStateOf<StoreDrawings.Loaded?>(null) }
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current.density
    Box(Modifier.layout { measurable, constraints -> measurable.measure(constraints).let { layout(0, 0) { it.place(-OFF_SCREEN_PX, -OFF_SCREEN_PX) } } }.size(0.dp)) {
        now?.let { w ->
            CompositionLocalProvider(LocalDensity provides Density(density, 1f), LocalOffscreen provides true) {
                key(w) {
                    Box(
                        Modifier
                            .requiredSize(w.widthDp.dp, w.heightDp.dp)
                            .clearAndSetSemantics {}
                            .focusProperties { canFocus = false }
                            .drawWithContent { layer.record { this@drawWithContent.drawContent() } },
                    ) {
                        LauncherDirection { StoreShot(w.spec, w.instance, w.wholeScreen) }
                    }
                }
            }
        }
    }
    LaunchedEffect(drawings) {
        while (true) {
            val request = snapshotFlow { drawings.waiting.firstOrNull() }.filterNotNull().first()
            if (moving()) snapshotFlow(moving).first { !it }
            if (request !in drawings.waiting || drawings.drawnMeanwhile(request)) continue
            val loaded = withContext(Dispatchers.Default) { drawings.load(request.entry, request.shot) }
            val ownPictures = CoroutineScope(coroutineContext + Job(coroutineContext.job))
            val picture =
                loaded?.let {
                    it.instance.start(ownPictures) { true }
                    now = it
                    withFrameNanos {}
                    withTimeoutOrNull(OWN_PICTURES_MS) { snapshotFlow { it.instance.imagesDecoded() }.first { decoded -> decoded } }
                    repeat(FRAMES_TO_DRAW) { withFrameNanos {} }
                    runCatching { layer.toImageBitmap() }.getOrNull()
                }
            now = null
            ownPictures.cancel()
            drawings.finish(request, picture)
        }
    }
}
