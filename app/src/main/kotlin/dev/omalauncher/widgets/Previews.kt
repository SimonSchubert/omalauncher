package dev.omalauncher.widgets

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.omalauncher.ui.LauncherDirection
import dev.omalauncher.ui.KeybarPreview
import dev.omalauncher.ui.home.StripPreview
import dev.omalauncher.ui.home.LocalOffscreen
import dev.omalauncher.ui.home.OwlAppWindow
import dev.omalauncher.ui.home.PanelPreview
import dev.omalauncher.ui.home.WidgetScreenPanel
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.ui.home.WidgetTile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Renders widgets to PNGs off screen, for agents editing them in the guest:
 * they can't see the phone, so `.preview/<file>.png` shows them what the
 * tile looks like. The tile is drawn exactly as on the home screen, on a
 * private virtual display the size of the tile, so it works while the home
 * screen is hidden behind the agent's terminal.
 */
internal class Previews(
    private val context: Context,
) {
    /**
     * Draws [spec] at [cells] ([widthPx] x [heightPx]) once [ready] returns
     * (or after a while if it doesn't) and writes the PNG to [out].
     */
    @MainThread
    suspend fun render(
        spec: WidgetSpec,
        instance: dev.omalauncher.widgets.runtime.WidgetInstance,
        cells: Pair<Int, Int>,
        widthPx: Int,
        heightPx: Int,
        out: File,
        ready: suspend () -> Unit,
    ): Boolean =
        draw(spec, widthPx, heightPx, out, ready) {
            WidgetTile(
                spec = spec,
                instance = instance,
                cells = cells,
                focused = false,
                modifier = Modifier.fillMaxSize(),
                onTap = {},
                needs = emptyList(),
                install = null,
                onInstall = {},
                onFix = {},
            )
        }

    /** Draws [spec]'s screen { } as it opens over home (an app's window, for an app; a panel fully open), at [widthPx] x [heightPx], like [render]. */
    suspend fun renderScreen(
        spec: WidgetSpec,
        instance: dev.omalauncher.widgets.runtime.WidgetInstance,
        widthPx: Int,
        heightPx: Int,
        out: File,
        ready: suspend () -> Unit,
    ): Boolean =
        draw(spec, widthPx, heightPx, out, ready) {
            when (instance.program.kind) {
                OwlKind.App -> OwlAppWindow(spec, instance)
                OwlKind.Panel -> PanelPreview(instance)
                OwlKind.Keybar -> KeybarPreview(instance)
                OwlKind.Strip -> StripPreview(instance)
                else -> WidgetScreenPanel(spec, instance, onDismiss = {})
            }
        }

    private suspend fun draw(
        spec: WidgetSpec,
        widthPx: Int,
        heightPx: Int,
        out: File,
        ready: suspend () -> Unit,
        content: @Composable () -> Unit,
    ): Boolean {
        // A widget can declare a size of thousands of rows; that's no tile to draw, and its bitmap would run out of memory.
        if (widthPx !in 1..MAX_SIDE || heightPx !in 1..MAX_SIDE) return false
        // One at a time: they share the display.
        return oneAtATime.withLock { drawNow(spec, widthPx, heightPx, out, ready, content) }
    }

    private val oneAtATime = Mutex()

    private suspend fun drawNow(
        spec: WidgetSpec,
        widthPx: Int,
        heightPx: Int,
        out: File,
        ready: suspend () -> Unit,
        content: @Composable () -> Unit,
    ): Boolean {
        val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 3)
        val handler = Handler(Looper.getMainLooper())
        var latest: Image? = null
        reader.setOnImageAvailableListener({ r ->
            // Keep only the newest frame, so the display never runs out of buffers.
            r.acquireLatestImage()?.let { image ->
                latest?.close()
                latest = image
            }
        }, handler)
        val owner = Owner()
        var presentation: Presentation? = null
        var display: VirtualDisplay? = null
        try {
            display = displayOf(widthPx, heightPx, reader)
            presentation =
                Presentation(context, display.display).apply {
                    window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                    val view =
                        ComposeView(this.context).apply {
                            // A screen's frame runs the way the launcher does, as it will where it really shows.
                            setContent { CompositionLocalProvider(LocalOffscreen provides true) { LauncherDirection { content() } } }
                        }
                    setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    window?.decorView?.let {
                        it.setViewTreeLifecycleOwner(owner)
                        it.setViewTreeSavedStateRegistryOwner(owner)
                    }
                    show()
                }
            withTimeoutOrNull(READY_TIMEOUT_MS) { ready() }
            // Time to lay out what just loaded, decode images and draw it.
            delay(SETTLE_MS)
            val image = latest ?: return false
            val bitmap = image.toBitmap(widthPx, heightPx)
            // Encoding a screen's worth of PNG took the main thread for a frame or more.
            return withContext(Dispatchers.IO) {
                out.parentFile?.mkdirs()
                val tmp = File(out.path + ".tmp")
                tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                tmp.renameTo(out)
            }
        } catch (e: Exception) {
            Log.w("widgets", "preview of ${spec.file.name} failed", e)
            return false
        } finally {
            // The window manager can refuse the removal (IllegalStateException from system_server on a Pixel 9 Pro,
            // Android 17); thrown from here it crashed the launcher and skipped what follows.
            runCatching { presentation?.dismiss() }.onFailure { Log.w("widgets", "cannot dismiss the preview", it) }
            owner.destroy()
            // Kept for the next preview, drawing nowhere meanwhile.
            runCatching { display?.surface = null }
            latest?.close()
            reader.close()
        }
    }

    /**
     * The one display every preview is drawn on; main thread only. A display per preview, released after it, left
     * about six layers behind in SurfaceFlinger on Android 17, and after some 700 previews the system server ran out
     * of them and restarted the phone's UI.
     */
    private var shared: VirtualDisplay? = null

    /** [shared] at [widthPx] x [heightPx], drawing into [reader]. */
    private suspend fun displayOf(
        widthPx: Int,
        heightPx: Int,
        reader: ImageReader,
    ): VirtualDisplay {
        val dpi = context.resources.displayMetrics.densityDpi
        val display =
            shared?.also {
                it.resize(widthPx, heightPx, dpi)
                it.surface = reader.surface
            }
                // Private (no flags): only this app draws on it, and it needs no permission.
                ?: context.getSystemService(DisplayManager::class.java).createVirtualDisplay("omalauncher-preview", widthPx, heightPx, dpi, reader.surface, 0).also { shared = it }
        // The new size reaches the display a moment after resize() returns, and a window made before that has the old one.
        val size = Point()
        withTimeoutOrNull(RESIZE_TIMEOUT_MS) {
            while (true) {
                @Suppress("DEPRECATION")
                display.display.getRealSize(size)
                if (size.x == widthPx && size.y == heightPx) break
                delay(16)
            }
        }
        return display
    }

    private fun Image.toBitmap(
        w: Int,
        h: Int,
    ): Bitmap {
        val plane = planes[0]
        // Rows may be padded beyond the width: copy at the padded width, then crop.
        val full = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(plane.buffer)
        if (full.width == w) return full
        return Bitmap.createBitmap(full, 0, 0, w, h).also { full.recycle() }
    }

    /** What Compose needs from the window it's in; a Presentation, unlike an activity, provides none. */
    private class Owner :
        LifecycleOwner,
        SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        /** How long sources get to load before the preview is taken anyway. */
        const val READY_TIMEOUT_MS = 8_000L
        const val SETTLE_MS = 600L

        /** How long the display gets to take a new size. */
        const val RESIZE_TIMEOUT_MS = 1_000L

        /** The largest preview side in pixels; a phone screen fits. */
        const val MAX_SIDE = 8192
    }
}
