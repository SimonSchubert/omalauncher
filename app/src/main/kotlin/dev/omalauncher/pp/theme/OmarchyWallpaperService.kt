package dev.omalauncher.pp.theme

import android.app.KeyguardManager
import android.app.Presentation
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Parcel
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import dev.omalauncher.pp.App
import dev.omalauncher.pp.graphics.decodeForScreen
import dev.omalauncher.pp.graphics.drawWallpaper
import dev.omalauncher.pp.graphics.placeWallpaper
import dev.omalauncher.pp.system.onMainThread
import dev.omalauncher.pp.widgets.render.OffscreenOwner
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.render.offscreenWindow
import dev.omalauncher.pp.widgets.render.LocalHomeCovered
import dev.omalauncher.pp.widgets.render.WallpaperContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android 12+ derives the system color scheme (quick settings, notifications,
 * Settings, keyboard, dynamic-color apps) from the colors the wallpaper reports.
 */
class OmarchyWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = OmarchyEngine()

    private class Picture(
        val source: WallpaperSource,
        val image: Bitmap?,
        val animated: WidgetEngine.Wallpaper?,
    )

    private inner class OmarchyEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val keyguard = getSystemService(KeyguardManager::class.java)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val changes = Channel<Unit>(Channel.CONFLATED)

        private var colors: Map<String, String> = emptyMap()
        private var pictures by mutableStateOf(emptyMap<WallpaperPlace, Picture>())
        private var place by mutableStateOf(WallpaperPlace.Home)
        private var shown by mutableStateOf(false)
        private var offset by mutableFloatStateOf(0.5f)

        private var size: Pair<Int, Int>? = null
        private var imageSurface: Surface? = null
        private var window: AnimatedWindow? = null
        private var following: Job? = null

        private val onThemeChanged: () -> Unit = { changes.trySend(Unit) }

        private var stopWatchingLock: (() -> Unit)? = null

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            onMainThread(::start)
        }

        override fun onDestroy() {
            onMainThread(::stop)
            super.onDestroy()
        }

        private fun start() {
            place = currentPlace()
            reportPlaces()
            ThemeStore.changeListeners.add(onThemeChanged)
            stopWatchingLock = watchLock()
            scope.launch { snapshotFlow { LauncherStyle.style.let { it[Style.WALLPAPER] to it[Style.LOCK_WALLPAPER] } }.collect { changes.trySend(Unit) } }
            scope.launch { for (change in changes) load() }
        }

        private fun stop() {
            engines.update { it - this }
            ThemeStore.changeListeners.remove(onThemeChanged)
            stopWatchingLock?.invoke()
            scope.cancel()
            pictures.values.forEach { it.animated?.instance?.stop()?.invoke() }
            imageSurface?.release()
            window?.close()
        }

        private fun watchLock(): () -> Unit {
            val onLock =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) = turnTo(currentPlace())
                }
            val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
            filter.addAction(Intent.ACTION_SCREEN_OFF)
            filter.addAction(Intent.ACTION_SCREEN_ON)
            ContextCompat.registerReceiver(applicationContext, onLock, filter, ContextCompat.RECEIVER_EXPORTED)
            return { applicationContext.unregisterReceiver(onLock) }
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            onMainThread {
                size = drawableSize(width, height)
                dropSurface()
                show()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            onMainThread {
                size = null
                dropSurface()
            }
            super.onSurfaceDestroyed(holder)
        }

        private fun dropSurface() {
            imageSurface?.release()
            imageSurface = null
            window?.detach()
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) = onMainThread {
            if (xOffset != offset) {
                offset = xOffset
                if (isVisible && window == null) show()
            }
        }

        override fun onVisibilityChanged(visible: Boolean) =
            onMainThread {
                shown = visible
                turnTo(currentPlace())
                window?.run(visible)
                if (visible) show()
            }

        override fun onWallpaperFlagsChanged(which: Int) {
            super.onWallpaperFlagsChanged(which)
            onMainThread {
                reportPlaces()
                turnTo(currentPlace())
                changes.trySend(Unit)
            }
        }

        private fun reportPlaces() {
            if (!isPreview && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) engines.update { it + (this to places()) }
        }

        private fun places(): Set<WallpaperPlace> =
            when {
                isPreview -> setOf(previewed)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    when (wallpaperFlags) {
                        WallpaperManager.FLAG_SYSTEM -> setOf(WallpaperPlace.Home)
                        WallpaperManager.FLAG_LOCK -> setOf(WallpaperPlace.Lock)
                        else -> WallpaperPlace.entries.toSet()
                    }
                WallpaperPlace.lockMayShareHome(WallpaperManager.getInstance(this@OmarchyWallpaperService)) -> WallpaperPlace.entries.toSet()
                else -> setOf(WallpaperPlace.Home)
            }

        private fun currentPlace() = places().let { it.singleOrNull() ?: if (keyguard.isKeyguardLocked) WallpaperPlace.Lock else WallpaperPlace.Home }

        private fun turnTo(next: WallpaperPlace) {
            if (next == place) return
            place = next
            show()
        }

        private suspend fun load() {
            val places = places()
            val saved = withContext(Dispatchers.IO) { ThemeStore.savedWallpaper(this@OmarchyWallpaperService, places) }
            val old = pictures.values.toSet()
            val made = HashMap<WallpaperSource, Picture>()
            val next = saved.sources.mapValues { (_, source) -> made[source] ?: pictureOf(source, old).also { made[source] = it } }
            val recolored = saved.colors != colors
            colors = saved.colors
            pictures = next
            (old.mapNotNull { it.animated } - next.values.mapNotNull { it.animated }.toSet()).forEach { it.instance.stop().invoke() }
            show()
            if (recolored) notifyColorsChanged()
        }

        private suspend fun pictureOf(
            source: WallpaperSource,
            old: Set<Picture>,
        ): Picture {
            if (source.animated != null) {
                val widgets = (application as App).runtime.widgets
                if (following == null) following = scope.launch { widgets.wallpaperEdits().collect { changes.trySend(Unit) } }
                val current = old.firstNotNullOfOrNull { picture -> picture.animated?.takeIf { it.file == source.animated } }
                val animated = widgets.newWallpaper(source.animated, current) { shown && pictures[place]?.animated?.file == source.animated && !(place == WallpaperPlace.Home && HomeWallpaperCover.covered) } ?: current
                if (animated != null) return Picture(source, null, animated)
            }
            val same = old.firstOrNull { it.animated == null && it.source.image == source.image }
            val image = if (same != null) same.image else source.image?.let { withContext(Dispatchers.IO) { decodeForScreen(it, this@OmarchyWallpaperService) } }
            return Picture(source, image, null)
        }

        private fun show() {
            val (width, height) = size ?: return
            if (pictures.isEmpty()) return
            if (window == null && pictures.values.none { it.animated != null }) return drawImage()
            imageSurface?.release()
            imageSurface = null
            val shownOn = window ?: AnimatedWindow(this@OmarchyWallpaperService, scope) { Showing() }.also { window = it }
            shownOn.attach(surfaceHolder.surface, width, height)
            shownOn.run(shown)
        }

        @Composable
        private fun Showing() {
            val picture = pictures[place]
            val covered = remember { { place == WallpaperPlace.Home && HomeWallpaperCover.covered } }
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(themeColor(colors, "background", Color.BLACK)))) {
                picture?.animated?.let { key(it) { CompositionLocalProvider(LocalHomeCovered provides covered) { WallpaperContent(it.instance) } } }
                picture?.image?.let { bmp ->
                    val image = bmp.asImageBitmap()
                    Canvas(Modifier.fillMaxSize()) { drawWallpaper(image, offset) }
                }
            }
        }

        private fun drawImage() {
            val surface = imageSurface ?: releasableCopyOf(surfaceHolder.surface).also { imageSurface = it }
            val canvas = runCatching { surface.lockHardwareCanvas() }.getOrNull() ?: return
            try {
                canvas.drawColor(themeColor(colors, "background", Color.BLACK))
                pictures[place]?.image?.let { bmp ->
                    val at = placeWallpaper(bmp.width, bmp.height, canvas.width, canvas.height, offset)
                    canvas.drawBitmap(bmp, null, RectF(at.x, at.y, at.x + bmp.width * at.scale, at.y + bmp.height * at.scale), paint)
                }
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
        }

        override fun onComputeColors(): WallpaperColors? = themeWallpaperColors(colors)
    }

    companion object {
        var previewed = WallpaperPlace.Home

        private val engines = MutableStateFlow(emptyMap<Engine, Set<WallpaperPlace>>())

        val drawnOn: StateFlow<Set<WallpaperPlace>> =
            engines
                .map { it.values.flatten().toSet() }
                .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SharingStarted.Eagerly, emptySet())
    }
}

internal fun drawableSize(
    width: Int,
    height: Int,
): Pair<Int, Int>? = if (width > 0 && height > 0) width to height else null

private fun releasableCopyOf(surface: Surface): Surface {
    val parcel = Parcel.obtain()
    try {
        surface.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        return Surface.CREATOR.createFromParcel(parcel)
    } finally {
        parcel.recycle()
    }
}

private class AnimatedWindow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val content: @Composable () -> Unit,
) {
    private val owner = OffscreenOwner()
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var stopping: Job? = null
    private var attached: Triple<Surface, Int, Int>? = null

    fun attach(
        surface: Surface,
        width: Int,
        height: Int,
    ) {
        val next = Triple(surface, width, height)
        if (next == attached) return
        attached = next
        val dpi = context.resources.displayMetrics.densityDpi
        display?.let {
            it.resize(width, height, dpi)
            it.surface = surface
            return
        }
        val created = context.getSystemService(DisplayManager::class.java).createVirtualDisplay("omalauncher-wallpaper", width, height, dpi, surface, 0)
        display = created
        presentation = offscreenWindow(context, created.display, owner, content)
    }

    fun detach() {
        attached = null
        display?.surface = null
    }

    fun run(visible: Boolean) {
        stopping?.cancel()
        owner.shown(true)
        if (!visible) {
            stopping =
                scope.launch {
                    delay(LAST_FRAMES_MS)
                    owner.shown(false)
                }
        }
    }

    fun close() {
        runCatching { presentation?.dismiss() }.onFailure { Log.w("wallpaper", "cannot dismiss the wallpaper's window", it) }
        owner.destroy()
        display?.release()
    }

    private companion object {
        const val LAST_FRAMES_MS = 200L
    }
}

private fun themeColor(
    colors: Map<String, String>,
    key: String,
    fallback: Int,
): Int = colors[key]?.let { runCatching { it.toColorInt() }.getOrNull() } ?: fallback

/** The theme palette, accent first: Android seeds its system colors from the most prominent one. */
internal fun themeWallpaperColors(colors: Map<String, String>): WallpaperColors? {
    if (colors.isEmpty()) return null
    val accent = themeColor(colors, "accent", Color.BLUE)
    val primary = Color.valueOf(accent)
    val secondary = Color.valueOf(themeColor(colors, "magenta", accent))
    val tertiary = Color.valueOf(themeColor(colors, "background", Color.BLACK))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return WallpaperColors(primary, secondary, tertiary)
    val hints = if (colors["mode"] == "light") WallpaperColors.HINT_SUPPORTS_DARK_TEXT else WallpaperColors.HINT_SUPPORTS_DARK_THEME
    return WallpaperColors(primary, secondary, tertiary, hints)
}
