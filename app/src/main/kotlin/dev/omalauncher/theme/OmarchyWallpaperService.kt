package dev.omalauncher.theme

import android.animation.ValueAnimator
import android.app.WallpaperColors
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.toColorInt
import dev.omalauncher.ui.BACKGROUND_FADE_MILLIS
import dev.omalauncher.ui.decodeForScreen
import dev.omalauncher.ui.wallpaperCrop
import java.util.concurrent.Executors

/**
 * Android 12+ derives the system color scheme (quick settings, notifications,
 * Settings, keyboard, dynamic-color apps) from the colors the wallpaper reports.
 */
class OmarchyWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = OmarchyEngine()

    private class Layer(
        val bitmap: Bitmap,
    ) {
        var alpha = 1f
        var fade: ValueAnimator? = null
    }

    private inner class OmarchyEngine : Engine() {
        private val main = Handler(Looper.getMainLooper())
        private val decoder = Executors.newSingleThreadExecutor()
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        private var colors: Map<String, String> = emptyMap()
        private val layers = mutableListOf<Layer>()
        private var loadedPath: String? = null

        private var xOffset = 0.5f

        private val onThemeChanged: () -> Unit = { main.post { reload() } }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            ThemeStore.changeListeners.add(onThemeChanged)
            reload()
        }

        override fun onDestroy() {
            ThemeStore.changeListeners.remove(onThemeChanged)
            decoder.shutdownNow()
            clearLayers()
            super.onDestroy()
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            draw()
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) {
            if (xOffset == this.xOffset) return
            this.xOffset = xOffset
            if (isVisible) draw()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) draw()
        }

        private fun reload() {
            if (decoder.isShutdown) return
            decoder.execute {
                val (themeColors, file) = ThemeStore.savedSelection(this@OmarchyWallpaperService) ?: (emptyMap<String, String>() to null)
                val changed = file?.path != loadedPath
                val decoded = if (changed) file?.let { decodeForScreen(it, this@OmarchyWallpaperService) } else null
                val fade = changed && StyleStore.read(this@OmarchyWallpaperService)[Style.BACKGROUND_FADE]
                main.post {
                    if (decoder.isShutdown) {
                        decoded?.recycle()
                        return@post
                    }
                    val colorsChanged = themeColors != colors
                    colors = themeColors
                    if (file?.path != loadedPath) {
                        loadedPath = file?.path
                        show(decoded, fade)
                    }
                    draw()
                    if (colorsChanged) notifyColorsChanged()
                }
            }
        }

        private fun show(
            decoded: Bitmap?,
            fade: Boolean,
        ) {
            if (decoded == null || !fade || layers.isEmpty()) {
                clearLayers()
                decoded?.let { layers += Layer(it) }
                return
            }
            val layer = Layer(decoded).apply { alpha = 0f }
            layers += layer
            layer.fade =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = BACKGROUND_FADE_MILLIS.toLong()
                    interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
                    addUpdateListener {
                        layer.alpha = it.animatedValue as Float
                        if (isVisible) draw()
                    }
                    doOnEnd { settle(layer) }
                    start()
                }
        }

        private fun settle(layer: Layer) {
            val covered = layers.indexOf(layer)
            if (covered < 0) return
            layer.alpha = 1f
            layer.fade = null
            repeat(covered) { layers.removeAt(0).bitmap.recycle() }
            if (isVisible) draw()
        }

        private fun clearLayers() {
            val gone = layers.toList()
            layers.clear()
            gone.forEach {
                it.fade?.cancel()
                it.bitmap.recycle()
            }
        }

        private fun draw() {
            val holder = surfaceHolder
            val canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: return
            try {
                canvas.drawColor(color("background", Color.BLACK))
                layers.forEach { layer ->
                    val bmp = layer.bitmap
                    val src = wallpaperCrop(bmp.width, bmp.height, canvas.width, canvas.height, xOffset)
                    paint.alpha = (layer.alpha * 255).toInt()
                    canvas.drawBitmap(bmp, src, Rect(0, 0, canvas.width, canvas.height), paint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun color(
            key: String,
            fallback: Int,
        ): Int = colors[key]?.let { runCatching { it.toColorInt() }.getOrNull() } ?: fallback

        /** The theme palette, accent first: Android seeds its system colors from the most prominent one. */
        override fun onComputeColors(): WallpaperColors? {
            if (colors.isEmpty()) return null
            val primary = Color.valueOf(color("accent", Color.BLUE))
            val secondary = Color.valueOf(color("magenta", color("accent", Color.BLUE)))
            val tertiary = Color.valueOf(color("background", Color.BLACK))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return WallpaperColors(primary, secondary, tertiary)
            val hints =
                if (colors["mode"] == "light") WallpaperColors.HINT_SUPPORTS_DARK_TEXT else WallpaperColors.HINT_SUPPORTS_DARK_THEME
            return WallpaperColors(primary, secondary, tertiary, hints)
        }
    }
}
