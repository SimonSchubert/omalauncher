package dev.omalauncher.widgets.runtime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import com.caverock.androidsvg.SVG
import kotlin.math.ceil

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
