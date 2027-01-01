package dev.omalauncher.widgets.render

import dev.omalauncher.widgets.WidgetSpec
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.ViewGroup
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.drawable.toDrawable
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
import dev.omalauncher.ui.store.StoreShot
import dev.omalauncher.ui.home.LocalOffscreen
import dev.omalauncher.ui.home.OwlAppWindow
import dev.omalauncher.ui.home.PanelPreview
import dev.omalauncher.ui.home.WidgetScreenPanel
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.render.WallpaperContent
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

internal class Previews(
    private val context: Context,
) {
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
        draw(spec, widthPx, heightPx, listOf(Shot(out)), ready) {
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

    suspend fun renderScreen(
        spec: WidgetSpec,
        instance: dev.omalauncher.widgets.runtime.WidgetInstance,
        widthPx: Int,
        heightPx: Int,
        out: File,
        ready: suspend () -> Unit,
    ): Boolean = renderScreen(spec, instance, widthPx, heightPx, listOf(Shot(out)), ready)

    suspend fun renderStoreShot(
        spec: WidgetSpec,
        instance: dev.omalauncher.widgets.runtime.WidgetInstance,
        wholeScreen: Boolean,
        widthPx: Int,
        heightPx: Int,
        out: File,
    ): Boolean = draw(spec, widthPx, heightPx, listOf(Shot(out)), {}) { StoreShot(spec, instance, wholeScreen) }

    suspend fun renderScreen(
        spec: WidgetSpec,
        instance: dev.omalauncher.widgets.runtime.WidgetInstance,
        widthPx: Int,
        heightPx: Int,
        shots: List<Shot>,
        ready: suspend () -> Unit,
    ): Boolean =
        draw(spec, widthPx, heightPx, shots, ready) {
            when (instance.program.kind) {
                OwlKind.App -> OwlAppWindow(spec, instance)
                OwlKind.Panel -> PanelPreview(instance)
                OwlKind.Keybar -> KeybarPreview(instance)
                OwlKind.Strip -> StripPreview(instance)
                OwlKind.Wallpaper -> WallpaperContent(instance)
                else -> WidgetScreenPanel(spec, instance, onDismiss = {})
            }
        }

    private suspend fun draw(
        spec: WidgetSpec,
        widthPx: Int,
        heightPx: Int,
        shots: List<Shot>,
        ready: suspend () -> Unit,
        content: @Composable () -> Unit,
    ): Boolean {
        if (widthPx !in 1..MAX_SIDE || heightPx !in 1..MAX_SIDE) return false
        return oneAtATime.withLock { drawNow(spec, widthPx, heightPx, shots, ready, content) }
    }

    private val oneAtATime = Mutex()

    private suspend fun drawNow(
        spec: WidgetSpec,
        widthPx: Int,
        heightPx: Int,
        shots: List<Shot>,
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
        val owner = OffscreenOwner()
        var presentation: Presentation? = null
        var display: VirtualDisplay? = null
        try {
            display = displayOf(widthPx, heightPx, reader)
            presentation = offscreenWindow(context, display.display, owner, content)
            withTimeoutOrNull(READY_TIMEOUT_MS) { ready() }
            return shots.all { shot ->
                delay(shot.waitMs)
                val image = latest ?: return@all false
                latest = null
                val bitmap =
                    try {
                        withContext(Dispatchers.Default) { image.toBitmap(widthPx, heightPx).shrunk(shot.shrink) }
                    } catch (e: Throwable) {
                        image.close()
                        throw e
                    }
                if (latest == null) latest = image else image.close()
                save(bitmap, shot.out)
            }
        } catch (e: Exception) {
            Log.w("widgets", "preview of ${spec.file.name} failed", e)
            return false
        } finally {
            // The window manager can refuse the removal: IllegalStateException from system_server on a Pixel 9 Pro, Android 17.
            runCatching { presentation?.dismiss() }.onFailure { Log.w("widgets", "cannot dismiss the preview", it) }
            owner.destroy()
            runCatching { display?.surface = null }
            latest?.close()
            reader.close()
        }
    }

    private suspend fun save(
        bitmap: Bitmap,
        out: File,
    ) = withContext(Dispatchers.IO) {
        out.parentFile?.mkdirs()
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        tmp.renameTo(out)
    }

    /**
     * Android 17 left about six layers behind in SurfaceFlinger for each VirtualDisplay released, and after some 700
     * the system server ran out of them and restarted the phone's UI.
     */
    private var shared: VirtualDisplay? = null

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
        val full = createBitmap(plane.rowStride / plane.pixelStride, h)
        full.copyPixelsFromBuffer(plane.buffer.duplicate())
        if (full.width == w) return full
        return Bitmap.createBitmap(full, 0, 0, w, h).also { full.recycle() }
    }

    private fun Bitmap.shrunk(by: Int): Bitmap = if (by == 1) this else scale(width / by, height / by).also { recycle() }

    class Shot(
        val out: File,
        val waitMs: Long = SETTLE_MS,
        val shrink: Int = 1,
    )

    private companion object {
        const val READY_TIMEOUT_MS = 8_000L
        const val SETTLE_MS = 600L

        const val RESIZE_TIMEOUT_MS = 1_000L

        const val MAX_SIDE = 8192
    }
}

/** What Compose needs from the window it's in; a Presentation, unlike an activity, provides none. */
internal class OffscreenOwner :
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

    fun shown(on: Boolean) {
        registry.currentState = if (on) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

@MainThread
internal fun offscreenWindow(
    context: Context,
    display: Display,
    owner: OffscreenOwner,
    content: @Composable () -> Unit,
): Presentation =
    Presentation(context, display).apply {
        window?.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
        val view =
            ComposeView(this.context).apply {
                setContent { CompositionLocalProvider(LocalOffscreen provides true) { LauncherDirection { content() } } }
            }
        setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(owner)
            it.setViewTreeSavedStateRegistryOwner(owner)
        }
        show()
    }
