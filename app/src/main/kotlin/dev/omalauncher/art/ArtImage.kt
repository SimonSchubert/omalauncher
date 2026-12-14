package dev.omalauncher.art

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.omalauncher.widgets.render.LocalHomeCovered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val LocalArtKept = compositionLocalOf { false }

@Composable
fun ArtImage(
    id: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { ArtStore(context.applicationContext) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var shown by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var art by remember(id) { mutableStateOf<DecodedArt?>(null) }
    var frame by remember { mutableIntStateOf(0) }
    val kept = LocalArtKept.current
    val homeCovered = LocalHomeCovered.current
    val covered by remember(homeCovered) { derivedStateOf { homeCovered() } }

    LifecycleStartEffect(Unit) {
        started = true
        onStopOrDispose { started = false }
    }

    var decodedFor by remember(id) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(id, size, shown || kept) {
        if (!shown && !kept) {
            if (art != null) {
                delay(RELEASE_MS)
                (art?.drawable as? AnimatedImageDrawable)?.stop()
                art = null
                decodedFor = IntSize.Zero
            }
            return@LaunchedEffect
        }
        if (size.width <= 0 || size.height <= 0 || (art != null && decodedFor == size)) return@LaunchedEffect
        val file = withContext(Dispatchers.IO) { store.file(id) } ?: return@LaunchedEffect
        withContext(Dispatchers.IO) { decodeArt(file, size) }?.let {
            art = it
            decodedFor = size
        }
    }

    val callback =
        remember {
            val handler = Handler(Looper.getMainLooper())
            object : Drawable.Callback {
                override fun invalidateDrawable(who: Drawable) {
                    frame++
                }

                override fun scheduleDrawable(
                    who: Drawable,
                    what: Runnable,
                    `when`: Long,
                ) {
                    handler.postAtTime(what, who, `when`)
                }

                override fun unscheduleDrawable(
                    who: Drawable,
                    what: Runnable,
                ) {
                    handler.removeCallbacks(what, who)
                }
            }
        }
    DisposableEffect(art) {
        val drawable = art?.drawable
        drawable?.callback = callback
        onDispose {
            (drawable as? AnimatedImageDrawable)?.stop()
            drawable?.callback = null
        }
    }
    val playing = shown && started && !covered
    LaunchedEffect(art, playing) {
        val animated = art?.drawable as? AnimatedImageDrawable ?: return@LaunchedEffect
        if (playing) animated.start() else animated.stop()
    }

    Spacer(
        modifier
            .clipToBounds()
            .onSizeChanged { size = it }
            .onGloballyPositioned { shown = it.boundsInWindow().let { b -> b.width > 0f && b.height > 0f } }
            .drawBehind {
                val decoded = art ?: return@drawBehind
                frame
                val box = this.size
                val scale = max(box.width / decoded.width, box.height / decoded.height)
                val w = decoded.width * scale
                val h = decoded.height * scale
                val left = ((box.width - w) / 2f).roundToInt()
                val top = ((box.height - h) / 2f).roundToInt()
                decoded.drawable.setBounds(left, top, left + w.roundToInt(), top + h.roundToInt())
                clipRect {
                    drawIntoCanvas { decoded.drawable.draw(it.nativeCanvas) }
                }
            },
    )
}

private class DecodedArt(
    val drawable: Drawable,
    val width: Float,
    val height: Float,
)

private fun decodeArt(
    file: File,
    box: IntSize,
): DecodedArt? =
    try {
        var w = 0
        var h = 0
        val drawable =
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val (tw, th) = ArtSizing.coverSize(info.size.width, info.size.height, box.width, box.height)
                w = tw
                h = th
                decoder.setTargetSize(tw, th)
            }
        (drawable as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        DecodedArt(drawable, w.toFloat(), h.toFloat())
    } catch (_: Throwable) {
        null
    }

object ArtSizing {
    fun coverSize(
        width: Int,
        height: Int,
        boxW: Int,
        boxH: Int,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        val scale = min(1f, max(boxW.toFloat() / width, boxH.toFloat() / height))
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }
}

private const val RELEASE_MS = 4_000L
