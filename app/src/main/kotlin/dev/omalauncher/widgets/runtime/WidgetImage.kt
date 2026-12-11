package dev.omalauncher.widgets.runtime

import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.RenderNode
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import com.caverock.androidsvg.SVG
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

sealed interface WidgetImage {
    data class Raster(val bitmap: ImageBitmap) : WidgetImage

    class Vector(val picture: Picture) : WidgetImage {
        private val recorded by lazy { RenderNode("svg").apply { setPosition(0, 0, picture.width, picture.height) } }

        val node: RenderNode
            get() =
                recorded.apply {
                    if (!hasDisplayList()) {
                        try {
                            beginRecording(picture.width, picture.height).drawPicture(picture)
                        } finally {
                            endRecording()
                        }
                    }
                }
    }

    class Animated(
        val drawable: AnimatedImageDrawable,
        val width: Int,
        val height: Int,
    ) : WidgetImage {
        private val listeners = LinkedHashSet<() -> Unit>()
        private var playing = 0
        private val callback by lazy {
            val handler = Handler(Looper.getMainLooper())
            object : Drawable.Callback {
                override fun invalidateDrawable(who: Drawable) {
                    for (listener in listeners.toList()) listener()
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

        fun attach(onFrame: () -> Unit): () -> Unit {
            if (listeners.isEmpty()) drawable.callback = callback
            listeners += onFrame
            return {
                listeners -= onFrame
                if (listeners.isEmpty()) {
                    drawable.stop()
                    drawable.callback = null
                }
            }
        }

        fun setPlaying(active: Boolean) {
            if (active) {
                playing++
                if (playing == 1) drawable.start()
            } else if (playing > 0) {
                playing--
                if (playing == 0) drawable.stop()
            }
        }

        fun stopAll() {
            playing = 0
            drawable.stop()
        }
    }
}

fun isMaybeAnimated(bytes: ByteArray): Boolean {
    if (bytes.size >= 6) {
        val isGif =
            bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == '8'.code.toByte() &&
                (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
                bytes[5] == 'a'.code.toByte()
        if (isGif) return true
    }
    if (bytes.size >= 12) {
        val isWebp =
            bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
        if (isWebp) return true
    }
    return false
}

fun scaledTargetSize(
    width: Int,
    height: Int,
    maxSide: Int,
    maxBytes: Long,
): Pair<Int, Int>? {
    if (width <= 0 || height <= 0 || maxSide <= 0 || maxBytes < 4L) return null
    val longest = max(width, height).toDouble()
    var scale = min(1.0, maxSide.toDouble() / longest)
    val maxPixels = maxBytes / 4L
    val scaledPixels = width * scale * height * scale
    if (scaledPixels > maxPixels) {
        scale *= sqrt(maxPixels.toDouble() / scaledPixels)
    }
    val w = max(1, (width * scale).roundToInt())
    val h = max(1, (height * scale).roundToInt())
    if (w.toLong() * h * 4L > maxBytes) return null
    return w to h
}

fun decodeAnimated(
    file: File,
    maxSide: Int,
    maxBytes: Long,
): WidgetImage.Animated? = decodeAnimated(ImageDecoder.createSource(file), maxSide, maxBytes)

fun decodeAnimated(
    bytes: ByteArray,
    maxSide: Int,
    maxBytes: Long,
): WidgetImage.Animated? = decodeAnimated(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), maxSide, maxBytes)

private fun decodeAnimated(
    source: ImageDecoder.Source,
    maxSide: Int,
    maxBytes: Long,
): WidgetImage.Animated? =
    try {
        var animated = false
        var tw = 0
        var th = 0
        val drawable =
            ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                animated = info.isAnimated
                val target = scaledTargetSize(info.size.width, info.size.height, maxSide, maxBytes)
                if (target != null) {
                    tw = target.first
                    th = target.second
                    decoder.setTargetSize(tw, th)
                } else {
                    tw = info.size.width
                    th = info.size.height
                }
            }
        val anim = drawable as? AnimatedImageDrawable
        if (!animated || anim == null || tw <= 0 || th <= 0) {
            null
        } else {
            anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            WidgetImage.Animated(anim, tw, th)
        }
    } catch (_: Throwable) {
        null
    }

fun drawAnimated(
    canvas: Canvas,
    image: WidgetImage.Animated,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    filter: android.graphics.ColorFilter? = null,
    alpha: Float = 1f,
) {
    if (image.width <= 0 || image.height <= 0 || w <= 0f || h <= 0f) return
    val save = canvas.save()
    canvas.translate(x, y)
    image.drawable.setBounds(0, 0, max(1, w.roundToInt()), max(1, h.roundToInt()))
    image.drawable.colorFilter = filter
    image.drawable.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
    image.drawable.draw(canvas)
    image.drawable.colorFilter = null
    image.drawable.alpha = 255
    canvas.restoreToCount(save)
}

/** XML starts with '<' (after a BOM or blank space), which no PNG, JPEG or WebP does. */
fun isSvg(bytes: ByteArray): Boolean {
    var i = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
    while (i < bytes.size && bytes[i].toInt().toChar().isWhitespace()) i++
    return i < bytes.size && bytes[i] == '<'.code.toByte()
}

fun decodeSvg(bytes: ByteArray): Picture? =
    runCatching {
        val svg = SVG.getFromInputStream(bytes.inputStream())
        if (svg.documentViewBox == null && svg.documentWidth > 0 && svg.documentHeight > 0) {
            svg.setDocumentViewBox(0f, 0f, svg.documentWidth, svg.documentHeight)
        }
        val box = svg.documentViewBox?.takeIf { it.width() > 0 && it.height() > 0 } ?: return null
        val scale = SVG_SIDE / maxOf(box.width(), box.height())
        svg.setDocumentWidth("100%")
        svg.setDocumentHeight("100%")
        svg.renderToPicture(ceil(box.width() * scale).toInt(), ceil(box.height() * scale).toInt())
    }.getOrNull()

fun drawPicture(
    canvas: Canvas,
    image: WidgetImage.Vector,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    filter: android.graphics.ColorFilter? = null,
    alpha: Float = 1f,
) {
    val picture = image.picture
    if (picture.width <= 0 || picture.height <= 0 || w <= 0 || h <= 0) return
    val save =
        if (filter != null || alpha < 1f) {
            canvas.saveLayer(x, y, x + w, y + h, Paint().apply { colorFilter = filter; this.alpha = (alpha * 255).toInt() })
        } else {
            canvas.save()
        }
    canvas.translate(x, y)
    canvas.scale(w / picture.width, h / picture.height)
    if (canvas.isHardwareAccelerated) canvas.drawRenderNode(image.node) else canvas.drawPicture(picture)
    canvas.restoreToCount(save)
}

class PicturePainter(private val image: WidgetImage.Vector) : Painter() {
    private val picture = image.picture

    private var filter: ColorFilter? = null
    private var alpha = 1f

    override val intrinsicSize = Size(picture.width.toFloat(), picture.height.toFloat())

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        filter = colorFilter
        return true
    }

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun DrawScope.onDraw() {
        drawIntoCanvas { drawPicture(it.nativeCanvas, image, 0f, 0f, size.width, size.height, filter?.asAndroidColorFilter(), alpha) }
    }
}

private const val SVG_SIDE = 1000f
